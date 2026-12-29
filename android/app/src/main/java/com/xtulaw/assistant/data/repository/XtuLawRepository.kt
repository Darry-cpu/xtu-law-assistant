package com.xtulaw.assistant.data.repository

import android.content.Context
import android.net.Uri
import com.xtulaw.assistant.BuildConfig
import com.xtulaw.assistant.data.export.BackupRestoreResult
import com.xtulaw.assistant.data.export.CheckinArchiveManager
import com.xtulaw.assistant.data.export.ExportResult
import com.xtulaw.assistant.data.local.AcademicYearGoalEntity
import com.xtulaw.assistant.data.local.AppDatabase
import com.xtulaw.assistant.data.local.AppSettings
import com.xtulaw.assistant.data.local.CachedCfpEntity
import com.xtulaw.assistant.data.local.CachedLectureEntity
import com.xtulaw.assistant.data.local.CfpUserStateEntity
import com.xtulaw.assistant.data.local.CfpWithState
import com.xtulaw.assistant.data.local.LectureCheckinEntity
import com.xtulaw.assistant.data.local.LectureUserStateEntity
import com.xtulaw.assistant.data.local.LectureWithState
import com.xtulaw.assistant.data.local.SecureSettingsStore
import com.xtulaw.assistant.data.local.TrackStatus
import com.xtulaw.assistant.data.remote.AppUpdateInfo
import com.xtulaw.assistant.data.remote.AppUpdateManager
import com.xtulaw.assistant.data.remote.DownloadProgress
import com.xtulaw.assistant.data.remote.JsonSyncClient
import com.xtulaw.assistant.data.remote.ParsedCfpDraft
import com.xtulaw.assistant.data.remote.PosterAiExtract
import com.xtulaw.assistant.data.remote.WechatCfpParser
import com.xtulaw.assistant.data.remote.YuanbaoSearchClient
import com.xtulaw.assistant.domain.AcademicYearRule
import com.xtulaw.assistant.domain.ExistingPhotoFingerprint
import com.xtulaw.assistant.domain.PhotoVerifier
import com.xtulaw.assistant.domain.ProcessedPhotoResult
import com.xtulaw.assistant.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.util.UUID

class XtuLawRepository(
    private val context: Context,
    private val db: AppDatabase,
    val settingsStore: SecureSettingsStore
) {
    private val lectureDao = db.lectureDao()
    private val cfpDao = db.cfpDao()
    private val checkinDao = db.checkinDao()

    val lecturesFlow: Flow<List<LectureWithState>> = lectureDao.observeAllWithState()
    val cfpsFlow: Flow<List<CfpWithState>> = cfpDao.observeAllWithState()
    val goalsFlow: Flow<List<AcademicYearGoalEntity>> = checkinDao.observeAllGoals()
    val allCheckinsFlow: Flow<List<LectureCheckinEntity>> = checkinDao.observeAll()
    val settingsFlow: Flow<AppSettings> = settingsStore.settingsFlow

    fun observeCheckinsByYear(yearCode: String): Flow<List<LectureCheckinEntity>> =
        checkinDao.observeByYear(yearCode)

    /**
     * 冷启动离线秒开：如果本地 Room 为空，立刻灌入打包在 APK assets/data/ 里的真实快照数据
     */
    suspend fun ensureSeeded() = withContext(Dispatchers.IO) {
        if (lectureDao.count() == 0) {
            runCatching {
                val seeded = JsonSyncClient.loadBundledLectures(context)
                if (seeded.items.isNotEmpty()) lectureDao.upsertAll(seeded.items)
            }
        }
        if (cfpDao.count() == 0) {
            runCatching {
                val seeded = JsonSyncClient.loadBundledCfps(context)
                if (seeded.items.isNotEmpty()) cfpDao.upsertAll(seeded.items)
            }
        }
        val currentYear = AcademicYearRule.defaultYearForDate()
        if (checkinDao.getGoal(currentYear.yearCode) == null) {
            val target = settingsStore.currentSettings().defaultTargetCount
            checkinDao.upsertGoal(
                AcademicYearGoalEntity(
                    yearCode = currentYear.yearCode,
                    startDate = currentYear.startIso,
                    endDate = currentYear.endIso,
                    targetCount = target
                )
            )
        }
    }

    /**
     * 刷新远端数据：优先走多级 CDN 镜像；若未配置仓库或镜像不可达，且开启了直连兜底，则直接礼貌抓取湘大官网前 2 页。
     * 同步过程只更新 cached_* 表，绝不覆写 lecture_user_state 和 cfp_user_state！
     */
    suspend fun syncData(preferDirectWebsite: Boolean = false): String = withContext(Dispatchers.IO) {
        val settings = settingsStore.currentSettings()
        var lectureCount = 0
        var cfpCount = 0
        val sources = mutableListOf<String>()

        if (!preferDirectWebsite && settings.dataRepoSlug.isNotBlank()) {
            JsonSyncClient.fetchLecturesFromMirrors(settings.dataRepoSlug)?.let { res ->
                mergeLecturesProtectingParsedSchedule(res.items)
                lectureCount = res.items.size
                sources.add(res.sourceLabel)
            }
            JsonSyncClient.fetchCfpsFromMirrors(settings.dataRepoSlug)?.let { res ->
                cfpDao.upsertAll(res.items)
                cfpCount = res.items.size
            }
        }

        if (lectureCount == 0 && (preferDirectWebsite || settings.directCrawlFallback)) {
            val direct = runCatching { JsonSyncClient.crawlXtuLawDirectly(maxPages = 2) }.getOrNull()
            if (direct != null && direct.items.isNotEmpty()) {
                mergeLecturesProtectingParsedSchedule(direct.items)
                lectureCount = direct.items.size
                sources.add(direct.sourceLabel)
            }
        }

        val summary = if (lectureCount > 0 || cfpCount > 0) {
            val label = sources.firstOrNull() ?: "湘大官网直连"
            settingsStore.recordSyncResult(label)
            WidgetUpdater.requestRefreshAsync(context)
            buildString {
                append("同步成功（$label）：更新 $lectureCount 场讲座")
                if (cfpCount > 0) append("、$cfpCount 条征文")
            }
        } else {
            "当前网络受限或镜像未配置，继续展示本地离线数据"
        }
        summary
    }

    private suspend fun mergeLecturesProtectingParsedSchedule(incoming: List<CachedLectureEntity>) {
        val merged = incoming.map { item ->
            val prev = lectureDao.getById(item.id)
            if (prev == null) {
                item
            } else {
                item.copy(
                    eventTime = item.eventTime.ifBlank { prev.eventTime },
                    location = item.location.ifBlank { prev.location },
                    meetingId = item.meetingId.ifBlank { prev.meetingId },
                    speaker = item.speaker.ifBlank { prev.speaker },
                    timeSource = if (item.eventTime.isNotBlank()) item.timeSource else prev.timeSource,
                    parseConfidence = if (item.eventTime.isNotBlank()) item.parseConfidence else prev.parseConfidence,
                    posterUrl = item.posterUrl.ifBlank { prev.posterUrl },
                    posterUrlsJson = if (item.posterUrlsJson.length > 2) item.posterUrlsJson else prev.posterUrlsJson
                )
            }
        }
        lectureDao.upsertAll(merged)
    }

    suspend fun toggleLectureInterested(lectureId: String) = withContext(Dispatchers.IO) {
        val cur = lectureDao.getUserState(lectureId) ?: LectureUserStateEntity(lectureId = lectureId)
        lectureDao.upsertUserState(
            cur.copy(isInterested = !cur.isInterested, updatedAt = System.currentTimeMillis())
        )
    }

    suspend fun markLectureCalendarAdded(lectureId: String) = withContext(Dispatchers.IO) {
        val cur = lectureDao.getUserState(lectureId) ?: LectureUserStateEntity(lectureId = lectureId)
        lectureDao.upsertUserState(
            cur.copy(calendarAdded = true, updatedAt = System.currentTimeMillis())
        )
    }

    suspend fun parseLecturePosterWithByok(lecture: CachedLectureEntity): PosterAiExtract = withContext(Dispatchers.IO) {
        val settings = settingsStore.currentSettings()
        require(lecture.posterUrl.isNotBlank()) { "该讲座暂无海报图片" }
        val extracted = JsonSyncClient.parsePosterOnDeviceWithByok(
            posterUrl = lecture.posterUrl,
            publishDate = lecture.publishDate,
            baseUrl = settings.byokBaseUrl,
            apiKey = settings.byokApiKey,
            visionModel = settings.byokVisionModel
        )
        lectureDao.updateParsedSchedule(
            lectureId = lecture.id,
            eventTime = extracted.eventTime.ifBlank { lecture.eventTime },
            location = extracted.location.ifBlank { lecture.location },
            meetingId = extracted.meetingId.ifBlank { lecture.meetingId },
            timeSource = if (extracted.eventTime.isNotBlank()) "POSTER_VISION" else lecture.timeSource,
            confidence = if (extracted.eventTime.isNotBlank()) "high" else lecture.parseConfidence
        )
        WidgetUpdater.requestRefreshAsync(context)
        extracted
    }

    suspend fun updateCfpTrackState(
        cfpId: String,
        trackStatus: String,
        personalNote: String
    ) = withContext(Dispatchers.IO) {
        val cur = cfpDao.getUserState(cfpId) ?: CfpUserStateEntity(cfpId = cfpId)
        cfpDao.upsertUserState(
            cur.copy(
                trackStatus = trackStatus,
                personalNote = personalNote.trim(),
                updatedAt = System.currentTimeMillis()
            )
        )
        WidgetUpdater.requestRefreshAsync(context)
    }

    suspend fun markCfpCalendarAdded(cfpId: String) = withContext(Dispatchers.IO) {
        val cur = cfpDao.getUserState(cfpId) ?: CfpUserStateEntity(cfpId = cfpId)
        cfpDao.upsertUserState(cur.copy(calendarAdded = true, updatedAt = System.currentTimeMillis()))
    }

    suspend fun parseCfpInput(rawTextOrUrl: String): ParsedCfpDraft = withContext(Dispatchers.IO) {
        val settings = settingsStore.currentSettings()
        WechatCfpParser.parseTextOrUrl(rawTextOrUrl, settings)
    }

    suspend fun parseCfpScreenshot(imageUri: Uri): ParsedCfpDraft = withContext(Dispatchers.IO) {
        val settings = settingsStore.currentSettings()
        WechatCfpParser.parseImageWithByok(context, imageUri, settings)
    }

    suspend fun saveManualCfp(draft: ParsedCfpDraft, initialTrackStatus: String = TrackStatus.WATCHING): String =
        withContext(Dispatchers.IO) {
            val id = "manual_${UUID.randomUUID().toString().take(8)}"
            val now = System.currentTimeMillis()
            cfpDao.upsertOne(
                CachedCfpEntity(
                    id = id,
                    title = draft.title.trim(),
                    category = draft.category.ifBlank { "会议" },
                    organizer = draft.organizer.trim(),
                    disciplineTags = draft.disciplineTags.trim().ifBlank { "法学综合" },
                    deadline = draft.deadline.trim().takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) },
                    email = draft.email.trim(),
                    requirements = draft.requirements.trim(),
                    sourceUrl = draft.sourceUrl.trim(),
                    publishDate = LocalDate.now().toString(),
                    isManualWechat = true,
                    syncedAt = now
                )
            )
            cfpDao.upsertUserState(
                CfpUserStateEntity(
                    cfpId = id,
                    trackStatus = initialTrackStatus,
                    updatedAt = now
                )
            )
            WidgetUpdater.requestRefreshAsync(context)
            id
        }

    suspend fun deleteManualCfp(cfpId: String) = withContext(Dispatchers.IO) {
        cfpDao.deleteCfp(cfpId)
        cfpDao.deleteUserState(cfpId)
        WidgetUpdater.requestRefreshAsync(context)
    }

    suspend fun ensureYearGoal(yearCode: String): AcademicYearGoalEntity = withContext(Dispatchers.IO) {
        checkinDao.getGoal(yearCode) ?: run {
            val info = AcademicYearRule.parseYearCode(yearCode)
            val target = settingsStore.currentSettings().defaultTargetCount
            AcademicYearGoalEntity(
                yearCode = info.yearCode,
                startDate = info.startIso,
                endDate = info.endIso,
                targetCount = target
            ).also { checkinDao.upsertGoal(it) }
        }
    }

    suspend fun updateYearGoalTarget(yearCode: String, newTarget: Int) = withContext(Dispatchers.IO) {
        val current = ensureYearGoal(yearCode)
        checkinDao.upsertGoal(current.copy(targetCount = newTarget.coerceIn(1, 30)))
        WidgetUpdater.requestRefreshAsync(context)
    }

    suspend fun prepareCheckinPhoto(
        sourceUri: Uri,
        yearCode: String,
        eventDateIso: String
    ): ProcessedPhotoResult = withContext(Dispatchers.IO) {
        val existing = checkinDao.getByYearAsc(yearCode).mapIndexed { index, entity ->
            ExistingPhotoFingerprint(
                indexInYear = index + 1,
                title = entity.title,
                ahashHex = entity.photoAhash
            )
        }
        PhotoVerifier.processAndSavePhoto(
            context = context,
            sourceUri = sourceUri,
            eventDateIso = eventDateIso,
            existingFingerprints = existing
        )
    }

    suspend fun commitCheckin(
        yearCode: String,
        lectureId: String?,
        title: String,
        speaker: String,
        eventDate: String,
        location: String,
        reflectionNote: String,
        processedPhoto: ProcessedPhotoResult
    ): Long = withContext(Dispatchers.IO) {
        ensureYearGoal(yearCode)
        val insertedId = checkinDao.insert(
            LectureCheckinEntity(
                yearCode = yearCode,
                lectureId = lectureId,
                title = title.trim(),
                speaker = speaker.trim(),
                eventDate = eventDate.trim(),
                location = location.trim(),
                photoPath = processedPhoto.savedFile.absolutePath,
                photoAhash = processedPhoto.ahashHex,
                exifTime = processedPhoto.exifTimeMs,
                verifyStatus = processedPhoto.verifyStatus,
                verifyNote = processedPhoto.verifyNote,
                reflectionNote = reflectionNote.trim(),
                createdAt = System.currentTimeMillis()
            )
        )
        WidgetUpdater.requestRefreshAsync(context)
        insertedId
    }

    suspend fun updateCheckinMetadata(
        id: Long,
        title: String,
        speaker: String,
        location: String,
        eventDate: String,
        note: String
    ) = withContext(Dispatchers.IO) {
        val cleanDate = eventDate.trim()
        val yearCode = AcademicYearRule.yearCodeForEventDate(cleanDate)
        ensureYearGoal(yearCode)
        checkinDao.updateMetadata(
            id = id,
            title = title.trim(),
            speaker = speaker.trim(),
            location = location.trim(),
            eventDate = cleanDate,
            yearCode = yearCode,
            note = note.trim()
        )
        WidgetUpdater.requestRefreshAsync(context)
    }

    suspend fun deleteCheckin(entity: LectureCheckinEntity) = withContext(Dispatchers.IO) {
        checkinDao.deleteById(entity.id)
        if (entity.photoPath.isNotBlank()) {
            runCatching { File(entity.photoPath).delete() }
        }
        WidgetUpdater.requestRefreshAsync(context)
    }

    suspend fun exportYearMaterialPackage(yearCode: String): ExportResult? = withContext(Dispatchers.IO) {
        val goal = ensureYearGoal(yearCode)
        val records = checkinDao.getByYearAsc(yearCode)
        if (records.isEmpty()) return@withContext null
        CheckinArchiveManager.exportAcademicYearZip(context, yearCode, goal, records)
    }

    suspend fun restoreFromBackupZip(zipUri: Uri): BackupRestoreResult = withContext(Dispatchers.IO) {
        val (goal, checkins) = CheckinArchiveManager.parseBackupZip(context, zipUri)
        var importedGoals = 0
        if (goal != null) {
            checkinDao.upsertGoal(goal)
            importedGoals = 1
        }
        val existingKeys = checkinDao.getAllAsc()
            .map { "${it.yearCode}|${it.eventDate}|${it.title}" }
            .toMutableSet()

        var imported = 0
        var photos = 0
        for (item in checkins) {
            val key = "${item.yearCode}|${item.eventDate}|${item.title}"
            if (existingKeys.add(key)) {
                ensureYearGoal(item.yearCode)
                checkinDao.insert(item)
                imported++
                if (item.photoPath.isNotBlank()) photos++
            } else if (item.photoPath.isNotBlank()) {
                // 重复导入跳过时，立刻删除已解出的临时图片，避免孤儿文件堆积
                runCatching { File(item.photoPath).delete() }
            }
        }
        WidgetUpdater.requestRefreshAsync(context)
        BackupRestoreResult(importedGoals, imported, photos)
    }

    suspend fun syncCfpsWithYuanbaoOrMirror(): String = withContext(Dispatchers.IO) {
        val settings = settingsStore.currentSettings()
        if (settings.yuanbaoApiKey.isNotBlank()) {
            val items = YuanbaoSearchClient.fetchLatestLawCfps(settings)
            if (items.isNotEmpty()) {
                cfpDao.upsertAll(items)
                settingsStore.recordSyncResult("元宝搜索直连")
                WidgetUpdater.requestRefreshAsync(context)
                return@withContext "已通过元宝搜索更新 ${items.size} 条最新法学征文"
            }
            return@withContext "元宝搜索已连接，近 30 天暂无新增有效法学征文"
        }
        if (settings.dataRepoSlug.isNotBlank()) {
            JsonSyncClient.fetchCfpsFromMirrors(settings.dataRepoSlug)?.let { res ->
                cfpDao.upsertAll(res.items)
                settingsStore.recordSyncResult(res.sourceLabel)
                WidgetUpdater.requestRefreshAsync(context)
                return@withContext "已从云端同步 ${res.items.size} 条法学征文"
            }
        }
        throw IllegalStateException("NEED_YUANBAO_KEY")
    }

    suspend fun testYuanbaoConnectionDirect(apiUrl: String, apiKey: String): String = withContext(Dispatchers.IO) {
        YuanbaoSearchClient.testConnection(apiUrl, apiKey)
    }

    suspend fun testByokConnectionDirect(
        baseUrl: String,
        apiKey: String,
        textModel: String,
        visionModel: String
    ): String = withContext(Dispatchers.IO) {
        val current = settingsStore.currentSettings().copy(
            byokBaseUrl = baseUrl.trim().ifBlank { "https://open.bigmodel.cn/api/paas/v4" },
            byokApiKey = SecureSettingsStore.sanitizeApiKey(apiKey),
            byokTextModel = textModel.trim().ifBlank { "glm-4-flash-250414" },
            byokVisionModel = visionModel.trim()
        )
        WechatCfpParser.testByokConnection(current)
    }

    suspend fun checkAppUpdate(): AppUpdateInfo? = withContext(Dispatchers.IO) {
        val settings = settingsStore.currentSettings()
        val slug = settings.dataRepoSlug.ifBlank { BuildConfig.DATA_REPO_SLUG }
        AppUpdateManager.checkForUpdate(slug, BuildConfig.VERSION_NAME)
    }

    suspend fun downloadUpdateApk(
        info: AppUpdateInfo,
        onProgress: (DownloadProgress) -> Unit
    ): File = withContext(Dispatchers.IO) {
        AppUpdateManager.downloadApk(context, info, onProgress)
    }
}
