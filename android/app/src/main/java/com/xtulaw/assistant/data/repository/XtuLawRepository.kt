package com.xtulaw.assistant.data.repository

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.xtulaw.assistant.BuildConfig
import com.xtulaw.assistant.data.export.BackupRestoreResult
import com.xtulaw.assistant.data.export.CheckinArchiveManager
import com.xtulaw.assistant.data.export.ExportResult
import com.xtulaw.assistant.data.local.AcademicYearGoalEntity
import com.xtulaw.assistant.data.local.AppDatabase
import com.xtulaw.assistant.data.local.AppSettings
import com.xtulaw.assistant.data.local.CachedCfpEntity
import com.xtulaw.assistant.data.local.CachedDailyPaperEntity
import com.xtulaw.assistant.data.local.CachedLectureEntity
import com.xtulaw.assistant.data.local.CachedNoticeEntity
import com.xtulaw.assistant.data.local.CachedRuleEntity
import com.xtulaw.assistant.data.local.CfpUserStateEntity
import com.xtulaw.assistant.data.local.CfpWithState
import com.xtulaw.assistant.data.local.DailyPaperWithState
import com.xtulaw.assistant.data.local.LectureCheckinEntity
import com.xtulaw.assistant.data.local.LectureUserStateEntity
import com.xtulaw.assistant.data.local.LectureWithState
import com.xtulaw.assistant.data.local.NoticeUserStateEntity
import com.xtulaw.assistant.data.local.NoticeWithState
import com.xtulaw.assistant.data.local.PaperUserStateEntity
import com.xtulaw.assistant.data.local.RuleUserStateEntity
import com.xtulaw.assistant.data.local.RuleWithState
import com.xtulaw.assistant.data.local.SecureSettingsStore
import com.xtulaw.assistant.data.local.TrackStatus
import com.xtulaw.assistant.data.remote.AppUpdateInfo
import com.xtulaw.assistant.data.remote.AppUpdateManager
import com.xtulaw.assistant.data.remote.DownloadProgress
import com.xtulaw.assistant.data.remote.JsonSyncClient
import com.xtulaw.assistant.data.remote.OnDeviceOcrEngine
import com.xtulaw.assistant.data.remote.ParsedCfpDraft
import com.xtulaw.assistant.data.remote.PkulawPapersClient
import com.xtulaw.assistant.data.remote.PosterAiExtract
import com.xtulaw.assistant.data.remote.WechatCfpParser
import com.xtulaw.assistant.data.remote.YuanbaoSearchClient
import com.xtulaw.assistant.domain.AcademicYearRule
import com.xtulaw.assistant.domain.CfpAudienceFilter
import com.xtulaw.assistant.domain.ExistingPhotoFingerprint
import com.xtulaw.assistant.domain.LawDisciplineClassifier
import com.xtulaw.assistant.domain.PhotoVerifier
import com.xtulaw.assistant.domain.ProcessedPhotoResult
import com.xtulaw.assistant.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
    private val noticeDao = db.noticeDao()
    private val ruleDao = db.ruleDao()
    private val dailyPaperDao = db.dailyPaperDao()

    val lecturesFlow: Flow<List<LectureWithState>> = lectureDao.observeAllWithState()
    val cfpsFlow: Flow<List<CfpWithState>> = cfpDao.observeAllWithState()
    val noticesFlow: Flow<List<NoticeWithState>> = noticeDao.observeAllWithState()
    val rulesFlow: Flow<List<RuleWithState>> = ruleDao.observeAllWithState()
    val dailyPapersFlow: Flow<List<DailyPaperWithState>> = dailyPaperDao.observeAllWithState()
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
        } else {
            // 升级后首次启动立即按最新地域/纯法学/受众硬规则清理历史旧缓存（绝不删除用户手动录入或已追踪的征文）
            runCatching { pruneIneligibleUntrackedRemoteCfps() }
        }
        if (noticeDao.count() == 0) {
            runCatching {
                val seeded = JsonSyncClient.loadBundledNotices(context)
                if (seeded.items.isNotEmpty()) noticeDao.upsertAll(seeded.items)
            }
        }
        if (ruleDao.count() == 0) {
            runCatching {
                val seeded = JsonSyncClient.loadBundledRules(context)
                if (seeded.items.isNotEmpty()) ruleDao.upsertAll(seeded.items)
            }
        }
        if (dailyPaperDao.count() == 0) {
            runCatching {
                val seeded = JsonSyncClient.loadBundledDailyPapers(context)
                if (seeded.items.isNotEmpty()) dailyPaperDao.upsertAll(seeded.items)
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
     * 刷新远端数据：
     * - 自动启动刷新（preferDirectWebsite=false）：优先并发拉取国内高速 GitHub 镜像（0.6~1.5s），失败时增量直连官网第 1 页；
     * - 下拉手动刷新（preferDirectWebsite=true）：优先增量直连湘大官网（跳过已缓存海报的旧讲座，1~3s 完成），官网不可达时自动回落云端高速镜像。
     * 同步过程只更新 cached_* 表，绝不覆写 lecture_user_state 和 cfp_user_state！
     */
    suspend fun syncData(preferDirectWebsite: Boolean = false): String = withContext(Dispatchers.IO) {
        val settings = settingsStore.currentSettings()
        var lectureCount = 0
        var cfpCount = 0
        var noticeCount = 0
        var ruleCount = 0
        var paperCount = 0
        val sources = mutableListOf<String>()

        suspend fun pullFromMirrors() = withTimeoutOrNull(12_000L) {
            if (settings.dataRepoSlug.isBlank()) return@withTimeoutOrNull
            coroutineScope {
                val lecDeferred = if (lectureCount == 0) {
                    async { runCatching { JsonSyncClient.fetchLecturesFromMirrors(settings.dataRepoSlug) }.getOrNull() }
                } else null
                val cfpDeferred = async {
                    runCatching { JsonSyncClient.fetchCfpsFromMirrors(settings.dataRepoSlug) }.getOrNull()
                }
                val noticeDeferred = if (noticeCount == 0) {
                    async { runCatching { JsonSyncClient.fetchNoticesFromMirrors(settings.dataRepoSlug) }.getOrNull() }
                } else null
                val ruleDeferred = if (ruleCount == 0) {
                    async { runCatching { JsonSyncClient.fetchRulesFromMirrors(settings.dataRepoSlug) }.getOrNull() }
                } else null
                val paperDeferred = async {
                    runCatching { JsonSyncClient.fetchDailyPapersFromMirrors(settings.dataRepoSlug) }.getOrNull()
                }
                lecDeferred?.await()?.let { res ->
                    mergeLecturesProtectingParsedSchedule(res.items)
                    lectureCount = res.items.size
                    if (res.sourceLabel.isNotBlank()) sources.add(res.sourceLabel)
                }
                cfpDeferred.await()?.let { res ->
                    db.withTransaction {
                        cfpDao.upsertAll(res.items)
                        pruneIneligibleUntrackedRemoteCfps()
                    }
                    cfpCount = res.items.size
                    if (res.sourceLabel.isNotBlank() && res.sourceLabel !in sources) sources.add(res.sourceLabel)
                }
                noticeDeferred?.await()?.let { res ->
                    mergeNoticesProtectingContent(res.items)
                    noticeCount = res.items.size
                    if (res.sourceLabel.isNotBlank() && res.sourceLabel !in sources) sources.add(res.sourceLabel)
                }
                ruleDeferred?.await()?.let { res ->
                    mergeRulesProtectingContent(res.items)
                    ruleCount = res.items.size
                    if (res.sourceLabel.isNotBlank() && res.sourceLabel !in sources) sources.add(res.sourceLabel)
                }
                paperDeferred.await()?.let { res ->
                    upsertDailyPapersSafely(res.items)
                    paperCount = res.items.size
                    if (res.sourceLabel.isNotBlank() && res.sourceLabel !in sources) sources.add(res.sourceLabel)
                }
            }
        }

        suspend fun pullFromDirectWebsite(maxPages: Int) = withTimeoutOrNull(18_000L) {
            coroutineScope {
                val lecDeferred = if (lectureCount == 0) {
                    async {
                        val cachedIds = lectureDao.getIdsWithPoster().toSet()
                        runCatching {
                            JsonSyncClient.crawlXtuLawDirectly(
                                maxPages = maxPages,
                                cachedIdsWithPoster = cachedIds
                            )
                        }.getOrNull()
                    }
                } else null
                // 通知公告与规章制度官网直连增量兜底（绝不覆盖 notice_user_state / rule_user_state）
                val noticeDeferred = if (noticeCount == 0) {
                    async {
                        val cachedNoticeIds = noticeDao.getIdsWithContent().toSet()
                        runCatching {
                            JsonSyncClient.crawlNoticesDirectly(maxPages = maxPages, cachedIdsWithContent = cachedNoticeIds)
                        }.getOrNull()
                    }
                } else null
                val ruleDeferred = if (ruleCount == 0) {
                    async {
                        val cachedRuleIds = ruleDao.getIdsWithContent().toSet()
                        runCatching {
                            JsonSyncClient.crawlRulesDirectly(maxPages = 1, cachedIdsWithContent = cachedRuleIds)
                        }.getOrNull()
                    }
                } else null

                lecDeferred?.await()?.takeIf { it.items.isNotEmpty() }?.let { direct ->
                    mergeLecturesProtectingParsedSchedule(direct.items)
                    lectureCount = direct.items.size
                    sources.add(direct.sourceLabel)
                }
                noticeDeferred?.await()?.takeIf { it.items.isNotEmpty() }?.let { directNotices ->
                    mergeNoticesProtectingContent(directNotices.items)
                    noticeCount = directNotices.items.size
                    sources.add(directNotices.sourceLabel)
                }
                ruleDeferred?.await()?.takeIf { it.items.isNotEmpty() }?.let { directRules ->
                    mergeRulesProtectingContent(directRules.items)
                    ruleCount = directRules.items.size
                    sources.add(directRules.sourceLabel)
                }
            }
        }

        if (preferDirectWebsite) {
            pullFromDirectWebsite(maxPages = 2)
            if (lectureCount == 0 || noticeCount == 0 || ruleCount == 0) {
                pullFromMirrors()
            }
        } else {
            pullFromMirrors()
            if ((lectureCount == 0 || noticeCount == 0 || ruleCount == 0) && settings.directCrawlFallback) {
                pullFromDirectWebsite(maxPages = 1)
            }
        }

        val summary = if (lectureCount > 0 || cfpCount > 0 || noticeCount > 0 || ruleCount > 0 || paperCount > 0) {
            val label = sources.firstOrNull() ?: "湘大官网直连"
            settingsStore.recordSyncResult(label)
            WidgetUpdater.requestRefreshAsync(context)
            buildString {
                append("同步成功 · 更新 $lectureCount 场讲座")
                if (cfpCount > 0) append("、$cfpCount 条征文")
                if (noticeCount > 0) append("、$noticeCount 条公告")
                if (ruleCount > 0) append("、$ruleCount 项制度")
                if (paperCount > 0) append("、$paperCount 篇论文")
            }
        } else {
            "当前网络受限或镜像未配置，继续展示本地离线数据"
        }
        summary
    }

    private suspend fun pruneIneligibleUntrackedRemoteCfps() {
        val all = cfpDao.getAllWithState()
        val staleCutoffIso = LocalDate.now().minusDays(14).toString()
        val surviving = mutableListOf<CfpWithState>()
        val sanitizedUpdates = mutableListOf<CachedCfpEntity>()

        for (item in all) {
            val hasCustomTags = !item.userState?.customDisciplineTags.isNullOrBlank()
            if (item.cfp.isManualWechat || item.trackStatus != TrackStatus.NONE) {
                // 绝不删除用户手工录入或已追踪条目；若用户未手动定制学科，仅自动纠正历史 AI 误标（如把行政法误标为民商法）
                if (!hasCustomTags) {
                    val repairedTags = LawDisciplineClassifier.classifyAsCsv(
                        title = item.cfp.title,
                        organizer = item.cfp.organizer,
                        requirements = item.cfp.requirements,
                        candidateTagsCsv = item.cfp.disciplineTags
                    )
                    if (repairedTags != item.cfp.disciplineTags) {
                        val updated = item.cfp.copy(disciplineTags = repairedTags)
                        sanitizedUpdates.add(updated)
                        surviving.add(item.copy(cfp = updated))
                        continue
                    }
                }
                surviving.add(item)
                continue
            }
            // 清理超过 14 天已过期的未追踪远端征文（近 14 天内过期的仍保留以便灰化标识回顾）
            val dl = item.cfp.deadline
            if (!dl.isNullOrBlank() && dl.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) && dl < staleCutoffIso) {
                cfpDao.deleteCfp(item.cfp.id)
                continue
            }
            val cleanTitle = CfpAudienceFilter.sanitizeDisplayText(item.cfp.title)
            val cleanOrg = CfpAudienceFilter.sanitizeDisplayText(item.cfp.organizer)
            val cleanReq = CfpAudienceFilter.sanitizeRequirements(item.cfp.requirements)
            val cleanEmail = CfpAudienceFilter.sanitizeEmail(item.cfp.email)
            val eval = CfpAudienceFilter.evaluate(
                title = cleanTitle,
                organizer = cleanOrg,
                requirements = cleanReq,
                sourceUrl = item.cfp.sourceUrl,
                deadline = dl,
                email = cleanEmail,
                llmAudience = item.cfp.targetAudience
            )
            if (!eval.eligible) {
                cfpDao.deleteCfp(item.cfp.id)
            } else {
                val repairedTags = LawDisciplineClassifier.classifyAsCsv(
                    title = cleanTitle,
                    organizer = cleanOrg,
                    requirements = cleanReq,
                    candidateTagsCsv = item.cfp.disciplineTags
                )
                val cleaned = item.cfp.copy(
                    title = cleanTitle,
                    organizer = cleanOrg,
                    requirements = cleanReq,
                    email = cleanEmail,
                    disciplineTags = repairedTags,
                    targetAudience = item.cfp.targetAudience.ifBlank { eval.targetAudience }
                )
                if (cleaned != item.cfp) {
                    sanitizedUpdates.add(cleaned)
                }
                surviving.add(item.copy(cfp = cleaned))
            }
        }
        if (sanitizedUpdates.isNotEmpty()) {
            cfpDao.upsertAll(sanitizedUpdates)
        }
        // 跨源语义去重：自动合并清理历史缓存中同一征文的多源重复副本（绝不删除用户手工录入或已追踪条目）
        val duplicateIds = CfpAudienceFilter.findDuplicateIdsToPrune(surviving)
        for (dupId in duplicateIds) {
            cfpDao.deleteCfp(dupId)
        }
    }

    private suspend fun mergeLecturesProtectingParsedSchedule(incoming: List<CachedLectureEntity>) {
        val merged = incoming.map { item ->
            val prev = lectureDao.getById(item.id)
            if (prev == null) {
                item
            } else {
                // 增量抓官网列表跳过详情页时，item.posterUrl 为空；此时保留原完整标题/系列/主讲人与回顾标记，防止被列表页省略号截断覆盖
                val skippedDetail = item.posterUrl.isBlank() && prev.posterUrl.isNotBlank()
                val keepPrevTitle = skippedDetail && prev.rawTitle.length >= item.rawTitle.length
                item.copy(
                    title = if (keepPrevTitle) prev.title else item.title.ifBlank { prev.title },
                    rawTitle = if (keepPrevTitle) prev.rawTitle else item.rawTitle.ifBlank { prev.rawTitle },
                    series = if (skippedDetail) prev.series.ifBlank { item.series } else item.series.ifBlank { prev.series },
                    speaker = if (skippedDetail) prev.speaker.ifBlank { item.speaker } else item.speaker.ifBlank { prev.speaker },
                    isReview = if (skippedDetail) prev.isReview || item.isReview else item.isReview,
                    eventTime = item.eventTime.ifBlank { prev.eventTime },
                    location = item.location.ifBlank { prev.location },
                    meetingId = item.meetingId.ifBlank { prev.meetingId },
                    timeSource = if (item.eventTime.isNotBlank()) item.timeSource else prev.timeSource,
                    parseConfidence = if (item.eventTime.isNotBlank()) item.parseConfidence else prev.parseConfidence,
                    posterUrl = item.posterUrl.ifBlank { prev.posterUrl },
                    posterUrlsJson = if (item.posterUrlsJson.length > 2) item.posterUrlsJson else prev.posterUrlsJson
                )
            }
        }
        lectureDao.upsertAll(merged)
    }

    private suspend fun mergeNoticesProtectingContent(incoming: List<CachedNoticeEntity>) {
        if (incoming.isEmpty()) return
        val merged = incoming.map { item ->
            val prev = noticeDao.getById(item.id)
            if (prev == null) item
            else item.copy(
                summary = item.summary.ifBlank { prev.summary },
                contentHtml = item.contentHtml.ifBlank { prev.contentHtml },
                attachmentsJson = if (item.attachmentsJson.length > 2) item.attachmentsJson else prev.attachmentsJson
            )
        }
        db.withTransaction {
            noticeDao.clearAllPinned()
            noticeDao.upsertAll(merged)
        }
    }

    private suspend fun mergeRulesProtectingContent(incoming: List<CachedRuleEntity>) {
        if (incoming.isEmpty()) return
        val merged = incoming.map { item ->
            val prev = ruleDao.getById(item.id)
            if (prev == null) item
            else item.copy(
                summary = item.summary.ifBlank { prev.summary },
                contentHtml = item.contentHtml.ifBlank { prev.contentHtml },
                attachmentsJson = if (item.attachmentsJson.length > 2) item.attachmentsJson else prev.attachmentsJson
            )
        }
        db.withTransaction {
            ruleDao.clearAllPinned()
            ruleDao.upsertAll(merged)
        }
    }

    suspend fun markNoticeRead(noticeId: String) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val cur = noticeDao.getUserState(noticeId) ?: NoticeUserStateEntity(noticeId = noticeId)
            if (!cur.isRead) {
                noticeDao.upsertUserState(cur.copy(isRead = true, updatedAt = System.currentTimeMillis()))
            }
        }
    }

    suspend fun toggleNoticeBookmarked(noticeId: String) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val cur = noticeDao.getUserState(noticeId) ?: NoticeUserStateEntity(noticeId = noticeId)
            noticeDao.upsertUserState(cur.copy(isBookmarked = !cur.isBookmarked, updatedAt = System.currentTimeMillis()))
        }
    }

    suspend fun toggleNoticePinned(noticeId: String): Boolean = withContext(Dispatchers.IO) {
        db.withTransaction {
            val cur = noticeDao.getUserState(noticeId) ?: NoticeUserStateEntity(noticeId = noticeId)
            val next = !cur.isUserPinned
            noticeDao.upsertUserState(cur.copy(isUserPinned = next, updatedAt = System.currentTimeMillis()))
            next
        }
    }

    suspend fun markAllNoticesRead(): Int = withContext(Dispatchers.IO) {
        val all = noticeDao.getAllWithState()
        val now = System.currentTimeMillis()
        val updates = all.filter { !it.isRead }.map { item ->
            val cur = item.userState ?: NoticeUserStateEntity(noticeId = item.notice.id)
            cur.copy(isRead = true, updatedAt = now)
        }
        if (updates.isNotEmpty()) {
            noticeDao.upsertUserStates(updates)
        }
        updates.size
    }

    suspend fun markRuleRead(ruleId: String) = withContext(Dispatchers.IO) {
        val cur = ruleDao.getUserState(ruleId) ?: RuleUserStateEntity(ruleId = ruleId)
        if (!cur.isRead) {
            ruleDao.upsertUserState(cur.copy(isRead = true, updatedAt = System.currentTimeMillis()))
        }
    }

    suspend fun toggleRuleBookmarked(ruleId: String) = withContext(Dispatchers.IO) {
        val cur = ruleDao.getUserState(ruleId) ?: RuleUserStateEntity(ruleId = ruleId)
        ruleDao.upsertUserState(cur.copy(isBookmarked = !cur.isBookmarked, updatedAt = System.currentTimeMillis()))
    }

    suspend fun toggleRulePinned(ruleId: String): Boolean = withContext(Dispatchers.IO) {
        val cur = ruleDao.getUserState(ruleId) ?: RuleUserStateEntity(ruleId = ruleId)
        val next = !cur.isUserPinned
        ruleDao.upsertUserState(cur.copy(isUserPinned = next, updatedAt = System.currentTimeMillis()))
        next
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

        val cleanKey = SecureSettingsStore.sanitizeApiKey(settings.byokApiKey)
        val hasVisionAi = cleanKey.isNotBlank() && settings.byokVisionModel.isNotBlank()

        var extracted: PosterAiExtract? = null
        var usedSource = "POSTER_OCR_OFFLINE"

        if (hasVisionAi) {
            extracted = runCatching {
                JsonSyncClient.parsePosterOnDeviceWithByok(
                    posterUrl = lecture.posterUrl,
                    publishDate = lecture.publishDate,
                    baseUrl = settings.byokBaseUrl,
                    apiKey = cleanKey,
                    visionModel = settings.byokVisionModel
                )
            }.getOrNull()
            if (extracted != null && (extracted.eventTime.isNotBlank() || extracted.location.isNotBlank() || extracted.meetingId.isNotBlank())) {
                usedSource = "POSTER_VISION"
            } else {
                extracted = null
            }
        }

        // 未配置 AI Key 或 AI 接口不可用时，自动启用端侧免费离线中文 OCR 识图（安全缩放防大图 OOM）！
        if (extracted == null) {
            val rawBytes = JsonSyncClient.httpGetBytes(lecture.posterUrl)
                ?: throw IllegalStateException("下载海报图片失败，请检查网络连接")
            val bmp = OnDeviceOcrEngine.decodeScaledBitmap(rawBytes, maxWidth = 2000)
                ?: throw IllegalStateException("海报图片解码失败")
            val ocrText = try {
                OnDeviceOcrEngine.recognizeBitmap(bmp)
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
            extracted = OnDeviceOcrEngine.extractLectureScheduleFromOcrText(
                ocrText = ocrText,
                publishDate = lecture.publishDate
            )
            usedSource = "POSTER_OCR_OFFLINE"
        }

        val finalExtract = extracted
        lectureDao.updateParsedSchedule(
            lectureId = lecture.id,
            eventTime = finalExtract.eventTime.ifBlank { lecture.eventTime },
            location = finalExtract.location.ifBlank { lecture.location },
            meetingId = finalExtract.meetingId.ifBlank { lecture.meetingId },
            timeSource = if (finalExtract.eventTime.isNotBlank()) usedSource else lecture.timeSource,
            confidence = if (finalExtract.eventTime.isNotBlank()) "high" else lecture.parseConfidence
        )
        WidgetUpdater.requestRefreshAsync(context)
        finalExtract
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

    suspend fun updateCfpDisciplineTags(cfpId: String, tags: List<String>) = withContext(Dispatchers.IO) {
        val cleanCsv = tags
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(3)
            .ifEmpty { listOf("法学综合") }
            .joinToString(",")
        val cur = cfpDao.getUserState(cfpId) ?: CfpUserStateEntity(cfpId = cfpId)
        cfpDao.upsertUserState(
            cur.copy(
                customDisciplineTags = cleanCsv,
                updatedAt = System.currentTimeMillis()
            )
        )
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
        WechatCfpParser.parseImageSmart(context, imageUri, settings)
    }

    suspend fun saveManualCfp(draft: ParsedCfpDraft, initialTrackStatus: String = TrackStatus.WATCHING): String =
        withContext(Dispatchers.IO) {
            val id = "manual_${UUID.randomUUID().toString().take(8)}"
            val now = System.currentTimeMillis()
            val chosenTags = LawDisciplineClassifier.parseTagList(draft.disciplineTags)
                .ifEmpty {
                    LawDisciplineClassifier.classify(
                        title = draft.title,
                        organizer = draft.organizer,
                        requirements = draft.requirements
                    )
                }
                .take(3)
                .joinToString(",")
            cfpDao.upsertOne(
                CachedCfpEntity(
                    id = id,
                    title = draft.title.trim(),
                    category = draft.category.ifBlank { "会议" },
                    organizer = draft.organizer.trim(),
                    disciplineTags = chosenTags,
                    deadline = draft.deadline.trim().takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) },
                    email = draft.email.trim(),
                    requirements = draft.requirements.trim(),
                    sourceUrl = draft.sourceUrl.trim(),
                    publishDate = LocalDate.now().toString(),
                    isManualWechat = true,
                    syncedAt = now,
                    targetAudience = draft.targetAudience.ifBlank {
                        CfpAudienceFilter.inferLabelForManual(
                            title = draft.title,
                            organizer = draft.organizer,
                            text = draft.requirements
                        )
                    }
                )
            )
            cfpDao.upsertUserState(
                CfpUserStateEntity(
                    cfpId = id,
                    trackStatus = initialTrackStatus,
                    customDisciplineTags = chosenTags,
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
                pruneIneligibleUntrackedRemoteCfps()
                settingsStore.recordSyncResult("元宝搜索直连")
                WidgetUpdater.requestRefreshAsync(context)
                return@withContext "已通过元宝搜索更新 ${items.size} 条最新法学征文"
            }
            return@withContext "元宝搜索已连接，近 30 天暂无新增有效法学征文"
        }
        if (settings.dataRepoSlug.isNotBlank()) {
            JsonSyncClient.fetchCfpsFromMirrors(settings.dataRepoSlug)?.let { res ->
                cfpDao.upsertAll(res.items)
                pruneIneligibleUntrackedRemoteCfps()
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

    suspend fun testPkulawConnectionDirect(apiKey: String): String = withContext(Dispatchers.IO) {
        PkulawPapersClient.testConnection(apiKey)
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

    private suspend fun upsertDailyPapersSafely(items: List<CachedDailyPaperEntity>) {
        if (items.isEmpty()) return
        val maxBatchDate = items.mapNotNull { runCatching { LocalDate.parse(it.pushDate) }.getOrNull() }.maxOrNull()
        val anchorDate = if (maxBatchDate != null && maxBatchDate.isBefore(LocalDate.now())) {
            maxBatchDate
        } else {
            LocalDate.now()
        }
        val cutoff = anchorDate.minusDays(30).toString()
        db.withTransaction {
            dailyPaperDao.upsertAll(items)
            dailyPaperDao.pruneExpiredUnbookmarked(cutoff)
        }
    }

    /**
     * 每日核心论文双轨刷新机制：
     * - API 即时版（已配置个人北大法宝 MCP Token）：直连北大法宝官方 MCP 网关按 74 本白名单即时精选 10 篇全新未读核心论文并入库；
     *   若 Token 鉴权失效则清晰提示，若临时网络波动则优雅回退云端定时镜像；
     * - 普通免配置版：拉取云端每日定时推送的多级国内高速镜像快照。
     */
    suspend fun syncDailyPapersNow(): String = withContext(Dispatchers.IO) {
        val settings = settingsStore.currentSettings()
        val slug = settings.dataRepoSlug.ifBlank { BuildConfig.DATA_REPO_SLUG }

        if (settings.pkulawApiKey.isNotBlank()) {
            try {
                val existing = dailyPaperDao.getAllWithState().map { it.paper }
                val freshItems = PkulawPapersClient.fetchRealtimePapers(
                    context = context,
                    apiKey = settings.pkulawApiKey,
                    existingPapers = existing,
                    targetCount = 10
                )
                if (freshItems.isNotEmpty()) {
                    upsertDailyPapersSafely(freshItems)
                    return@withContext "北大法宝实时推送 ${freshItems.size} 篇新核心论文"
                }
                // 若直连返回均已在本地缓存中，顺带补拉云端确保不错过
                val mirrorRes = JsonSyncClient.fetchDailyPapersFromMirrors(slug)
                if (mirrorRes != null) {
                    upsertDailyPapersSafely(mirrorRes.items)
                    return@withContext "已同步 ${mirrorRes.items.size} 篇核心论文"
                }
                return@withContext "北大法宝已连通，当前暂无更多未读新论文"
            } catch (e: Exception) {
                val msg = e.message.orEmpty()
                // 明确鉴权/额度错误直接抛出提醒用户检查 Token
                if (msg.contains("401") || msg.contains("403") || msg.contains("无效") || msg.contains("鉴权") || msg.contains("额度")) {
                    throw e
                }
                // 网络抖动时自动降级回退云端定时镜像
                val fallback = JsonSyncClient.fetchDailyPapersFromMirrors(slug)
                if (fallback != null) {
                    upsertDailyPapersSafely(fallback.items)
                    return@withContext "已同步 ${fallback.items.size} 篇云端定时论文"
                }
                throw e
            }
        }

        val res = JsonSyncClient.fetchDailyPapersFromMirrors(slug)
            ?: return@withContext "当前网络受限，继续展示本地核心论文缓存"
        upsertDailyPapersSafely(res.items)
        "已同步 ${res.items.size} 篇核心论文"
    }

    suspend fun markPaperRead(paperId: String) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val cur = dailyPaperDao.getUserState(paperId) ?: PaperUserStateEntity(paperId = paperId)
            if (!cur.isRead) {
                dailyPaperDao.upsertUserState(cur.copy(isRead = true, updatedAt = System.currentTimeMillis()))
            }
        }
    }

    suspend fun togglePaperBookmarked(paperId: String): Boolean = withContext(Dispatchers.IO) {
        db.withTransaction {
            val cur = dailyPaperDao.getUserState(paperId) ?: PaperUserStateEntity(paperId = paperId)
            val next = !cur.isBookmarked
            dailyPaperDao.upsertUserState(cur.copy(isBookmarked = next, updatedAt = System.currentTimeMillis()))
            next
        }
    }

    suspend fun updatePaperNote(paperId: String, note: String) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val cur = dailyPaperDao.getUserState(paperId) ?: PaperUserStateEntity(paperId = paperId)
            dailyPaperDao.upsertUserState(
                cur.copy(personalNote = note.trim(), updatedAt = System.currentTimeMillis())
            )
        }
    }
}
