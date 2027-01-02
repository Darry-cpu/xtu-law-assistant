package com.xtulaw.assistant.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xtulaw.assistant.BuildConfig
import com.xtulaw.assistant.XtuLawApp
import com.xtulaw.assistant.data.local.AcademicYearGoalEntity
import com.xtulaw.assistant.data.local.AppSettings
import com.xtulaw.assistant.data.local.CachedLectureEntity
import com.xtulaw.assistant.data.local.CfpWithState
import com.xtulaw.assistant.data.local.DailyPaperWithState
import com.xtulaw.assistant.data.local.LectureCheckinEntity
import com.xtulaw.assistant.data.local.LectureWithState
import com.xtulaw.assistant.data.local.NoticeWithState
import com.xtulaw.assistant.data.local.RuleWithState
import com.xtulaw.assistant.data.local.SharedApiConfig
import com.xtulaw.assistant.data.local.TrackStatus
import com.xtulaw.assistant.data.remote.AppUpdateInfo
import com.xtulaw.assistant.data.remote.DownloadProgress
import com.xtulaw.assistant.data.remote.ParsedCfpDraft
import com.xtulaw.assistant.data.remote.WechatCfpParser
import com.xtulaw.assistant.domain.AcademicYearRule
import com.xtulaw.assistant.domain.ProcessedPhotoResult
import com.xtulaw.assistant.ui.common.FloatingToastData
import com.xtulaw.assistant.ui.common.SystemIntents
import com.xtulaw.assistant.ui.common.ToastTone
import com.xtulaw.assistant.widget.WidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

enum class MainTab(val title: String) {
    LECTURES("讲座"),
    AFFAIRS("院务"),
    CFPS("征文")
}

data class PendingCheckinPrefill(
    val lectureId: String? = null,
    val title: String = "",
    val speaker: String = "",
    val eventDate: String = "",
    val location: String = ""
)

data class ExportShareEvent(
    val zipFile: File,
    val yearCode: String,
    val count: Int
)

sealed interface AppUpdateDialogState {
    data object Hidden : AppUpdateDialogState
    data class Available(val info: AppUpdateInfo) : AppUpdateDialogState
    data class Downloading(val info: AppUpdateInfo, val progress: DownloadProgress) : AppUpdateDialogState
    data class ReadyToInstall(val info: AppUpdateInfo, val apkFile: File, val needsPermission: Boolean) : AppUpdateDialogState
    data class Error(val info: AppUpdateInfo, val message: String) : AppUpdateDialogState
}

class XtuAppViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = (application as XtuLawApp).repository

    val lectures: StateFlow<List<LectureWithState>> = repo.lecturesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val cfps: StateFlow<List<CfpWithState>> = repo.cfpsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val notices: StateFlow<List<NoticeWithState>> = repo.noticesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val rules: StateFlow<List<RuleWithState>> = repo.rulesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val dailyPapers: StateFlow<List<DailyPaperWithState>> = repo.dailyPapersFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val goals: StateFlow<List<AcademicYearGoalEntity>> = repo.goalsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allCheckins: StateFlow<List<LectureCheckinEntity>> = repo.allCheckinsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val settings: StateFlow<AppSettings> = repo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    private val _settingsLoaded = MutableStateFlow(false)
    val settingsLoaded: StateFlow<Boolean> = _settingsLoaded.asStateFlow()

    private val _overlayClearVersion = MutableStateFlow(0)
    val overlayClearVersion: StateFlow<Int> = _overlayClearVersion.asStateFlow()

    private val _selectedYearCode = MutableStateFlow(AcademicYearRule.defaultYearForDate().yearCode)
    val selectedYearCode: StateFlow<String> = _selectedYearCode.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val currentYearCheckins: StateFlow<List<LectureCheckinEntity>> = _selectedYearCode
        .flatMapLatest { yearCode -> repo.observeCheckinsByYear(yearCode) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _currentTab = MutableStateFlow(MainTab.LECTURES)
    val currentTab: StateFlow<MainTab> = _currentTab.asStateFlow()

    private val _showCheckinPage = MutableStateFlow(false)
    val showCheckinPage: StateFlow<Boolean> = _showCheckinPage.asStateFlow()

    private val _showSettings = MutableStateFlow(false)
    val showSettings: StateFlow<Boolean> = _showSettings.asStateFlow()

    private val _openApiConfigDirectly = MutableStateFlow(false)
    val openApiConfigDirectly: StateFlow<Boolean> = _openApiConfigDirectly.asStateFlow()

    private val _showOnboarding = MutableStateFlow(false)
    val showOnboarding: StateFlow<Boolean> = _showOnboarding.asStateFlow()

    private val _isSyncingLectures = MutableStateFlow(false)
    val isSyncingLectures: StateFlow<Boolean> = _isSyncingLectures.asStateFlow()

    private val _lastLecturesRefreshOk = MutableStateFlow(true)
    val lastLecturesRefreshOk: StateFlow<Boolean> = _lastLecturesRefreshOk.asStateFlow()

    private val _isSyncingCfps = MutableStateFlow(false)
    val isSyncingCfps: StateFlow<Boolean> = _isSyncingCfps.asStateFlow()

    private val _lastCfpsRefreshOk = MutableStateFlow(true)
    val lastCfpsRefreshOk: StateFlow<Boolean> = _lastCfpsRefreshOk.asStateFlow()

    private val _isSyncingPapers = MutableStateFlow(false)
    val isSyncingPapers: StateFlow<Boolean> = _isSyncingPapers.asStateFlow()

    private val _lastPapersRefreshOk = MutableStateFlow(true)
    val lastPapersRefreshOk: StateFlow<Boolean> = _lastPapersRefreshOk.asStateFlow()

    private val _busyCount = MutableStateFlow(0)
    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _isTestingYuanbao = MutableStateFlow(false)
    val isTestingYuanbao: StateFlow<Boolean> = _isTestingYuanbao.asStateFlow()

    private val _yuanbaoTestFeedback = MutableStateFlow<Pair<Boolean, String>?>(null)
    val yuanbaoTestFeedback: StateFlow<Pair<Boolean, String>?> = _yuanbaoTestFeedback.asStateFlow()

    private val _isTestingByok = MutableStateFlow(false)
    val isTestingByok: StateFlow<Boolean> = _isTestingByok.asStateFlow()

    private val _byokTestFeedback = MutableStateFlow<Pair<Boolean, String>?>(null)
    val byokTestFeedback: StateFlow<Pair<Boolean, String>?> = _byokTestFeedback.asStateFlow()

    private val _isTestingPkulaw = MutableStateFlow(false)
    val isTestingPkulaw: StateFlow<Boolean> = _isTestingPkulaw.asStateFlow()

    private val _pkulawTestFeedback = MutableStateFlow<Pair<Boolean, String>?>(null)
    val pkulawTestFeedback: StateFlow<Pair<Boolean, String>?> = _pkulawTestFeedback.asStateFlow()

    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    private val _updateDialogState = MutableStateFlow<AppUpdateDialogState>(AppUpdateDialogState.Hidden)
    val updateDialogState: StateFlow<AppUpdateDialogState> = _updateDialogState.asStateFlow()
    private var updateDownloadJob: Job? = null

    private inline fun <T> withBusyTracking(block: () -> T): T {
        val next = _busyCount.value + 1
        _busyCount.value = next
        _isBusy.value = true
        return try {
            block()
        } finally {
            val dec = (_busyCount.value - 1).coerceAtLeast(0)
            _busyCount.value = dec
            _isBusy.value = dec > 0
        }
    }

    private val _pendingCheckinPrefill = MutableStateFlow<PendingCheckinPrefill?>(null)
    val pendingCheckinPrefill: StateFlow<PendingCheckinPrefill?> = _pendingCheckinPrefill.asStateFlow()

    // 剪贴板自动检测到的疑似微信征文文本（显示 30 秒后自动优雅收起）
    private val _clipboardSuggestion = MutableStateFlow<String?>(null)
    val clipboardSuggestion: StateFlow<String?> = _clipboardSuggestion.asStateFlow()
    private var lastDismissedClipboard: String = ""
    private var clipboardDismissJob: Job? = null

    // 征文补录弹窗的预设文本（来自剪贴板或外部 ShareReceiver）
    private val _manualCfpDialogSeed = MutableStateFlow<String?>(null)
    val manualCfpDialogSeed: StateFlow<String?> = _manualCfpDialogSeed.asStateFlow()

    private val _toastState = MutableStateFlow<FloatingToastData?>(null)
    val toastState: StateFlow<FloatingToastData?> = _toastState.asStateFlow()
    private var toastDismissJob: Job? = null

    private val _exportEvents = MutableSharedFlow<ExportShareEvent>(extraBufferCapacity = 2)
    val exportEvents = _exportEvents.asSharedFlow()

    init {
        viewModelScope.launch {
            repo.ensureSeeded()
            val cur = repo.settingsStore.currentSettings()
            _settingsLoaded.value = true
            if (!cur.onboardingCompleted) {
                _showOnboarding.value = true
            } else {
                // 打开应用后自动静默刷新一次最新讲座与云端征文，保证每次打开都是最新内容
                launch { autoRefreshOnLaunch() }
                delay(1_200L)
                checkForAppUpdate(manual = false)
            }
        }
    }

    /**
     * 打开应用后的自动静默刷新：
     * - 同步最新湘大法学讲座与云端征文，不打扰离线用户；
     * - 若用户配置了元宝搜索且距上次同步已超过 2 小时，也顺带轻刷新一次征文（避免频繁冷启动浪费免费额度）。
     */
    private suspend fun autoRefreshOnLaunch() {
        if (_isSyncingLectures.value) return
        val startedAt = System.currentTimeMillis()
        _isSyncingLectures.value = true
        try {
            val prevSyncMs = repo.settingsStore.currentSettings().lastSyncTimeMs
            val msg = repo.syncData(preferDirectWebsite = false)
            val curSettings = repo.settingsStore.currentSettings()
            if (curSettings.yuanbaoApiKey.isNotBlank() && System.currentTimeMillis() - prevSyncMs >= 2 * 3600_000L) {
                runCatching { repo.syncCfpsWithYuanbaoOrMirror() }
            }
            val elapsed = System.currentTimeMillis() - startedAt
            if (elapsed < 420L) delay(420L - elapsed)
            _lastLecturesRefreshOk.value = msg.startsWith("同步成功")
        } catch (_: Exception) {
            // 启动自动刷新遇离线静默忽略，展示本地 Room 离线快照，且不显示伪完成提示
            _lastLecturesRefreshOk.value = false
        } finally {
            _isSyncingLectures.value = false
        }
    }

    fun checkForAppUpdate(manual: Boolean) {
        if (_isCheckingUpdate.value) return
        viewModelScope.launch {
            _isCheckingUpdate.value = true
            try {
                val settings = repo.settingsStore.currentSettings()
                val update = repo.checkAppUpdate()
                if (update == null) {
                    if (manual) {
                        toast("当前已是最新版本 v${BuildConfig.VERSION_NAME}", ToastTone.SUCCESS)
                    }
                    return@launch
                }
                if (!manual && settings.skippedUpdateVersion == update.versionName) {
                    return@launch
                }
                _updateDialogState.value = AppUpdateDialogState.Available(update)
            } catch (e: Exception) {
                if (manual) {
                    toast("检查更新失败：${e.message ?: "请检查网络"}", ToastTone.ERROR)
                }
            } finally {
                _isCheckingUpdate.value = false
            }
        }
    }

    fun startUpdateDownload(info: AppUpdateInfo) {
        val prevJob = updateDownloadJob
        _updateDialogState.value = AppUpdateDialogState.Downloading(
            info = info,
            progress = DownloadProgress(0L, info.apkSizeBytes, "准备下载…")
        )
        updateDownloadJob = viewModelScope.launch {
            prevJob?.cancelAndJoin()
            try {
                val apkFile = repo.downloadUpdateApk(info) { prog ->
                    _updateDialogState.value = AppUpdateDialogState.Downloading(info, prog)
                }
                val ctx = getApplication<Application>()
                val canInstall = SystemIntents.canRequestPackageInstalls(ctx)
                _updateDialogState.value = AppUpdateDialogState.ReadyToInstall(
                    info = info,
                    apkFile = apkFile,
                    needsPermission = !canInstall
                )
                if (canInstall) {
                    SystemIntents.launchApkInstaller(ctx, apkFile)
                }
            } catch (_: CancellationException) {
                _updateDialogState.value = AppUpdateDialogState.Available(info)
            } catch (e: Exception) {
                _updateDialogState.value = AppUpdateDialogState.Error(
                    info = info,
                    message = e.message ?: "下载失败，请稍后重试"
                )
            }
        }
    }

    fun cancelUpdateDownload() {
        val current = _updateDialogState.value
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        if (current is AppUpdateDialogState.Downloading) {
            _updateDialogState.value = AppUpdateDialogState.Available(current.info)
        }
    }

    fun retryInstallIfPermitted() {
        val current = _updateDialogState.value
        if (current is AppUpdateDialogState.ReadyToInstall) {
            val ctx = getApplication<Application>()
            val canInstall = SystemIntents.canRequestPackageInstalls(ctx)
            if (canInstall) {
                _updateDialogState.value = current.copy(needsPermission = false)
                val ok = SystemIntents.launchApkInstaller(ctx, current.apkFile)
                if (!ok) {
                    toast("未能唤起系统安装器，请检查安装权限", ToastTone.ERROR)
                }
            }
        }
    }

    fun dismissUpdateDialog(skipThisVersion: Boolean = false) {
        val current = _updateDialogState.value
        val versionToSkip = when (current) {
            is AppUpdateDialogState.Available -> current.info.versionName
            is AppUpdateDialogState.Error -> current.info.versionName
            is AppUpdateDialogState.ReadyToInstall -> current.info.versionName
            else -> ""
        }
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        _updateDialogState.value = AppUpdateDialogState.Hidden
        if (skipThisVersion && versionToSkip.isNotBlank()) {
            viewModelScope.launch {
                repo.settingsStore.setSkippedUpdateVersion(versionToSkip)
            }
            toast("已跳过 v$versionToSkip，后续新版本仍会提醒")
        }
    }

    fun replayOnboarding() {
        _showSettings.value = false
        _showOnboarding.value = true
    }

    fun finishOnboarding(jumpToApiConfig: Boolean = false) {
        _showOnboarding.value = false
        viewModelScope.launch {
            repo.settingsStore.setOnboardingCompleted(true)
            launch { autoRefreshOnLaunch() }
        }
        if (jumpToApiConfig) {
            openSettings(open = true, jumpToApiConfig = true)
        }
    }

    fun selectTab(tab: MainTab) {
        _showSettings.value = false
        _showCheckinPage.value = false
        _currentTab.value = tab
        _overlayClearVersion.value += 1
    }

    /** 供 HorizontalPager 左右滑动自然切换主频道使用，不触发全屏叠层重置闪烁 */
    fun selectTabFromSwipe(tab: MainTab) {
        if (_currentTab.value != tab) {
            _currentTab.value = tab
        }
    }

    fun openCheckinPage() {
        _showSettings.value = false
        _currentTab.value = MainTab.LECTURES
        _showCheckinPage.value = true
        _overlayClearVersion.value += 1
    }

    fun closeCheckinPage() {
        _showCheckinPage.value = false
    }

    fun openSettings(open: Boolean, jumpToApiConfig: Boolean = false) {
        _openApiConfigDirectly.value = open && jumpToApiConfig
        _showSettings.value = open
    }

    fun clearApiConfigJumpFlag() {
        _openApiConfigDirectly.value = false
    }

    fun selectAcademicYear(yearCode: String) {
        _selectedYearCode.value = yearCode
        viewModelScope.launch { repo.ensureYearGoal(yearCode) }
    }

    fun toast(msg: String, tone: ToastTone = guessTone(msg)) {
        toastDismissJob?.cancel()
        _toastState.value = FloatingToastData(message = msg, tone = tone)
        toastDismissJob = viewModelScope.launch {
            delay(if (tone == ToastTone.ERROR) 3400L else 2400L)
            _toastState.value = null
        }
    }

    private fun guessTone(msg: String): ToastTone = when {
        msg.contains("失败") || msg.contains("错误") || msg.contains("未填写") || msg.contains("报错") -> ToastTone.ERROR
        msg.contains("成功") || msg.contains("已保存") || msg.contains("已加密保存") || msg.contains("已更新") || msg.contains("已复制") || msg.contains("已打包") || msg.contains("已入库") -> ToastTone.SUCCESS
        else -> ToastTone.INFO
    }

    fun syncNow(preferDirectWebsite: Boolean = true) {
        if (_isSyncingLectures.value) return
        viewModelScope.launch {
            val startedAt = System.currentTimeMillis()
            _isSyncingLectures.value = true
            try {
                val msg = repo.syncData(preferDirectWebsite = preferDirectWebsite)
                val elapsed = System.currentTimeMillis() - startedAt
                if (elapsed < 380L) delay(380L - elapsed)
                _lastLecturesRefreshOk.value = msg.startsWith("同步成功")
                toast(msg)
            } catch (e: Exception) {
                _lastLecturesRefreshOk.value = false
                toast("同步失败：${e.message ?: "请检查网络"}", ToastTone.ERROR)
            } finally {
                _isSyncingLectures.value = false
            }
        }
    }

    fun toggleLectureInterested(lectureId: String) {
        viewModelScope.launch { repo.toggleLectureInterested(lectureId) }
    }

    fun markLectureCalendarAdded(lectureId: String) {
        viewModelScope.launch { repo.markLectureCalendarAdded(lectureId) }
    }

    fun parsePosterWithByok(lecture: CachedLectureEntity, onFinished: () -> Unit = {}) {
        viewModelScope.launch {
            withBusyTracking {
                try {
                    val res = repo.parseLecturePosterWithByok(lecture)
                    val info = listOfNotNull(
                        res.eventTime.takeIf { it.isNotBlank() }?.let { "时间 $it" },
                        res.location.takeIf { it.isNotBlank() }?.let { "地点 $it" }
                    ).joinToString("，")
                    toast(if (info.isNotBlank()) "海报识别成功：$info" else "已识别海报，未提取到明确时间地点")
                } catch (e: Exception) {
                    toast(e.message ?: "海报识别失败", ToastTone.ERROR)
                } finally {
                    onFinished()
                }
            }
        }
    }

    fun startCheckinFromLecture(lecture: CachedLectureEntity) {
        val dateStr = lecture.eventTime.take(10).ifBlank { lecture.publishDate }
        val targetYear = AcademicYearRule.yearCodeForEventDate(dateStr)
        _selectedYearCode.value = targetYear
        _pendingCheckinPrefill.value = PendingCheckinPrefill(
            lectureId = lecture.id,
            title = lecture.title,
            speaker = lecture.speaker,
            eventDate = dateStr,
            location = lecture.location
        )
        _showSettings.value = false
        _currentTab.value = MainTab.LECTURES
        _showCheckinPage.value = true
        _overlayClearVersion.value += 1
    }

    fun startCheckinFromLectureEmpty() {
        val todayStr = java.time.LocalDate.now().toString()
        val targetYear = AcademicYearRule.yearCodeForEventDate(todayStr)
        _selectedYearCode.value = targetYear
        _pendingCheckinPrefill.value = PendingCheckinPrefill(
            eventDate = todayStr
        )
        _showSettings.value = false
        _currentTab.value = MainTab.LECTURES
        _showCheckinPage.value = true
        _overlayClearVersion.value += 1
    }

    fun clearPendingCheckinPrefill() {
        _pendingCheckinPrefill.value = null
    }

    fun markNoticeRead(noticeId: String) {
        viewModelScope.launch { repo.markNoticeRead(noticeId) }
    }

    fun toggleNoticeBookmarked(noticeId: String) {
        viewModelScope.launch { repo.toggleNoticeBookmarked(noticeId) }
    }

    fun toggleNoticePinned(noticeId: String) {
        viewModelScope.launch {
            val pinned = repo.toggleNoticePinned(noticeId)
            toast(if (pinned) "已置顶该通知到顶部" else "已取消置顶", ToastTone.SUCCESS)
        }
    }

    fun markAllNoticesRead() {
        viewModelScope.launch {
            val count = repo.markAllNoticesRead()
            if (count > 0) {
                toast("已将 $count 条未读通知全部标为已读", ToastTone.SUCCESS)
            } else {
                toast("当前没有未读通知")
            }
        }
    }

    fun markRuleRead(ruleId: String) {
        viewModelScope.launch { repo.markRuleRead(ruleId) }
    }

    fun toggleRuleBookmarked(ruleId: String) {
        viewModelScope.launch { repo.toggleRuleBookmarked(ruleId) }
    }

    fun toggleRulePinned(ruleId: String) {
        viewModelScope.launch {
            val pinned = repo.toggleRulePinned(ruleId)
            toast(if (pinned) "已置顶该制度到顶部" else "已取消置顶", ToastTone.SUCCESS)
        }
    }

    fun updateCfpTrack(cfpId: String, trackStatus: String, personalNote: String) {
        viewModelScope.launch {
            repo.updateCfpTrackState(cfpId, trackStatus, personalNote)
            toast("已更新进度：${TrackStatus.labelOf(trackStatus)}", ToastTone.SUCCESS)
        }
    }

    fun updateCfpDisciplineTags(cfpId: String, tags: List<String>) {
        viewModelScope.launch {
            repo.updateCfpDisciplineTags(cfpId, tags)
            val label = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(3)
                .ifEmpty { listOf("法学综合") }.joinToString("、")
            toast("已更新学科方向：$label", ToastTone.SUCCESS)
        }
    }

    fun markCfpCalendarAdded(cfpId: String) {
        viewModelScope.launch { repo.markCfpCalendarAdded(cfpId) }
    }

    fun checkClipboardForCfp(rawClipboard: String) {
        val clean = rawClipboard.trim()
        if (clean.isBlank() || clean == lastDismissedClipboard || clean == _clipboardSuggestion.value) return
        if (!WechatCfpParser.looksLikeCfpClipboard(clean)) return
        viewModelScope.launch {
            // 新手引导展示期间不弹出剪贴板提示，避免 30 秒倒计时在遮罩背后白白消耗
            if (_showOnboarding.value) return@launch
            // 直接读 DataStore 持久值，彻底避免冷启动 StateFlow 默认值导致的误弹窗竞态
            val enabled = repo.settingsStore.currentSettings().enableClipboardPrompt
            if (!enabled) return@launch
            if (clean == lastDismissedClipboard || clean == _clipboardSuggestion.value) return@launch
            _clipboardSuggestion.value = clean
            clipboardDismissJob?.cancel()
            clipboardDismissJob = viewModelScope.launch {
                delay(30_000L)
                if (_clipboardSuggestion.value == clean) {
                    lastDismissedClipboard = clean
                    _clipboardSuggestion.value = null
                }
            }
        }
    }

    fun dismissClipboardSuggestion() {
        clipboardDismissJob?.cancel()
        lastDismissedClipboard = _clipboardSuggestion.value.orEmpty()
        _clipboardSuggestion.value = null
    }

    fun acceptClipboardSuggestion() {
        clipboardDismissJob?.cancel()
        val text = _clipboardSuggestion.value ?: return
        lastDismissedClipboard = text
        _clipboardSuggestion.value = null
        _showSettings.value = false
        _showCheckinPage.value = false
        _currentTab.value = MainTab.CFPS
        _manualCfpDialogSeed.value = text
    }

    fun openManualCfpDialog(seedText: String = "") {
        _manualCfpDialogSeed.value = seedText
    }

    fun closeManualCfpDialog() {
        _manualCfpDialogSeed.value = null
    }

    fun parseCfpInputAsync(
        raw: String,
        onResult: (ParsedCfpDraft) -> Unit,
        onError: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            withBusyTracking {
                try {
                    val draft = repo.parseCfpInput(raw)
                    onResult(draft)
                } catch (e: Exception) {
                    val msg = "解析失败：${e.message ?: "请检查网络或配置"}"
                    onError(msg)
                    toast(msg, ToastTone.ERROR)
                }
            }
        }
    }

    fun parseCfpScreenshotAsync(
        uri: Uri,
        onResult: (ParsedCfpDraft) -> Unit,
        onError: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            withBusyTracking {
                try {
                    val draft = repo.parseCfpScreenshot(uri)
                    onResult(draft)
                } catch (e: Exception) {
                    val msg = e.message ?: "截图识图失败，请核对 AI 密钥与识图模型"
                    onError(msg)
                    toast(msg, ToastTone.ERROR)
                }
            }
        }
    }

    fun saveManualCfp(draft: ParsedCfpDraft, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            repo.saveManualCfp(draft)
            toast("征文已入库并开启倒计时", ToastTone.SUCCESS)
            _manualCfpDialogSeed.value = null
            onSaved()
        }
    }

    fun deleteManualCfp(cfpId: String) {
        viewModelScope.launch {
            repo.deleteManualCfp(cfpId)
            toast("已删除该补录征文")
        }
    }

    fun preparePhotoForCheckin(
        uri: Uri,
        yearCode: String,
        eventDate: String,
        onPrepared: (ProcessedPhotoResult) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            withBusyTracking {
                try {
                    val res = repo.prepareCheckinPhoto(uri, yearCode, eventDate)
                    onPrepared(res)
                } catch (e: Exception) {
                    onError(e.message ?: "照片处理失败")
                }
            }
        }
    }

    fun commitCheckin(
        yearCode: String,
        lectureId: String?,
        title: String,
        speaker: String,
        eventDate: String,
        location: String,
        reflectionNote: String,
        processedPhoto: ProcessedPhotoResult,
        onDone: () -> Unit
    ) {
        viewModelScope.launch {
            repo.commitCheckin(
                yearCode = yearCode,
                lectureId = lectureId,
                title = title,
                speaker = speaker,
                eventDate = eventDate,
                location = location,
                reflectionNote = reflectionNote,
                processedPhoto = processedPhoto
            )
            _selectedYearCode.value = yearCode
            toast("打卡成功！已归入 $yearCode 学年", ToastTone.SUCCESS)
            onDone()
        }
    }

    fun updateCheckinMetadata(
        id: Long,
        title: String,
        speaker: String,
        location: String,
        eventDate: String,
        note: String
    ) {
        viewModelScope.launch {
            repo.updateCheckinMetadata(id, title, speaker, location, eventDate, note)
            toast("打卡记录已更新", ToastTone.SUCCESS)
        }
    }

    fun deleteCheckin(entity: LectureCheckinEntity) {
        viewModelScope.launch {
            repo.deleteCheckin(entity)
            toast("已删除打卡记录")
        }
    }

    fun exportYearZip(yearCode: String) {
        viewModelScope.launch {
            withBusyTracking {
                try {
                    val res = repo.exportYearMaterialPackage(yearCode)
                    if (res == null || res.checkinCount == 0) {
                        toast("$yearCode 学年暂无打卡记录可导出")
                    } else {
                        _exportEvents.emit(ExportShareEvent(res.zipFile, yearCode, res.checkinCount))
                    }
                } catch (e: Exception) {
                    toast("导出失败：${e.message}", ToastTone.ERROR)
                }
            }
        }
    }

    fun restoreFromZip(uri: Uri) {
        viewModelScope.launch {
            withBusyTracking {
                try {
                    val res = repo.restoreFromBackupZip(uri)
                    toast("恢复完成：导入 ${res.importedCheckins} 条打卡", ToastTone.SUCCESS)
                } catch (e: Exception) {
                    toast("恢复失败：${e.message}", ToastTone.ERROR)
                }
            }
        }
    }

    fun syncCfpsNow() {
        if (_isSyncingCfps.value) return
        viewModelScope.launch {
            val startedAt = System.currentTimeMillis()
            _isSyncingCfps.value = true
            try {
                val msg = repo.syncCfpsWithYuanbaoOrMirror()
                val elapsed = System.currentTimeMillis() - startedAt
                if (elapsed < 380L) delay(380L - elapsed)
                _lastCfpsRefreshOk.value = true
                toast(msg, ToastTone.SUCCESS)
            } catch (e: Exception) {
                _lastCfpsRefreshOk.value = false
                if (e.message == "NEED_YUANBAO_KEY") {
                    toast("请先填入免费的腾讯云元宝搜索 Key")
                    openSettings(open = true, jumpToApiConfig = true)
                } else {
                    toast("征文刷新失败：${e.message ?: "请检查网络或 Key"}", ToastTone.ERROR)
                }
            } finally {
                _isSyncingCfps.value = false
            }
        }
    }

    fun saveYuanbaoSettings(apiUrl: String, apiKey: String) {
        viewModelScope.launch {
            repo.settingsStore.updateYuanbaoConfig(apiUrl, apiKey)
            _yuanbaoTestFeedback.value = true to "密钥已加密保存！前往「征文」页下拉即可实时搜征文"
            toast("元宝搜索密钥已加密保存", ToastTone.SUCCESS)
        }
    }

    /**
     * 原子化保存并测试元宝搜索：严格先落盘再直接拿当前参数测试，彻底消除并发竞态导致的首次失败！
     */
    fun saveAndTestYuanbao(apiUrl: String, apiKey: String) {
        if (_isTestingYuanbao.value) return
        viewModelScope.launch {
            _isTestingYuanbao.value = true
            _yuanbaoTestFeedback.value = null
            try {
                repo.settingsStore.updateYuanbaoConfig(apiUrl, apiKey)
                val msg = repo.testYuanbaoConnectionDirect(apiUrl, apiKey)
                _yuanbaoTestFeedback.value = true to msg
                toast(msg, ToastTone.SUCCESS)
            } catch (e: Exception) {
                val err = e.message ?: "请检查网络或 Key 是否正确"
                _yuanbaoTestFeedback.value = false to "连接失败：$err"
                toast("元宝搜索连接失败：$err", ToastTone.ERROR)
            } finally {
                _isTestingYuanbao.value = false
            }
        }
    }

    fun setDockIconOnly(iconOnly: Boolean) {
        viewModelScope.launch {
            repo.settingsStore.updateDockIconOnly(iconOnly)
        }
    }

    fun setThemeAccent(accent: String) {
        viewModelScope.launch {
            repo.settingsStore.updateThemeAccent(accent)
            toast(if (accent == "XTU_RED") "已切换为「湘大红」主题配色" else "已切换为「湘水蓝」主题配色", ToastTone.SUCCESS)
        }
    }

    fun savePkulawSettings(apiKey: String) {
        viewModelScope.launch {
            repo.settingsStore.updatePkulawConfig(apiKey)
            val clean = com.xtulaw.assistant.data.local.SecureSettingsStore.sanitizeApiKey(apiKey)
            _pkulawTestFeedback.value = if (clean.isBlank()) {
                true to "已清空北大法宝 Token，恢复普通版云端定时论文推送模式"
            } else {
                true to "北大法宝 Token 已加密保存！前往「每日论文」下拉即可即时刷新核心论文"
            }
            toast(if (clean.isBlank()) "已恢复云端定时论文模式" else "北大法宝密钥已加密保存", ToastTone.SUCCESS)
        }
    }

    fun saveAndTestPkulaw(apiKey: String) {
        if (_isTestingPkulaw.value) return
        viewModelScope.launch {
            _isTestingPkulaw.value = true
            _pkulawTestFeedback.value = null
            try {
                repo.settingsStore.updatePkulawConfig(apiKey)
                val msg = repo.testPkulawConnectionDirect(apiKey)
                _pkulawTestFeedback.value = true to msg
                toast(msg, ToastTone.SUCCESS)
            } catch (e: Exception) {
                val err = e.message ?: "请核对北大法宝 MCP Access Token 是否正确"
                _pkulawTestFeedback.value = false to err
                toast("北大法宝测试失败：$err", ToastTone.ERROR)
            } finally {
                _isTestingPkulaw.value = false
            }
        }
    }

    fun saveByokSettings(baseUrl: String, apiKey: String, textModel: String, visionModel: String) {
        viewModelScope.launch {
            repo.settingsStore.updateByokConfig(baseUrl, apiKey, textModel, visionModel)
            _byokTestFeedback.value = true to "AI 密钥已加密保存！建议点右侧「保存并测试」确认文本与识图双通道均已连通"
            toast("AI 模型配置已加密保存", ToastTone.SUCCESS)
        }
    }

    /**
     * 原子化保存并同时实测 AI 文本模型 + 视觉识图模型连通性，零竞态一次成功
     */
    fun saveAndTestByok(baseUrl: String, apiKey: String, textModel: String, visionModel: String) {
        if (_isTestingByok.value) return
        viewModelScope.launch {
            _isTestingByok.value = true
            _byokTestFeedback.value = null
            try {
                repo.settingsStore.updateByokConfig(baseUrl, apiKey, textModel, visionModel)
                val msg = repo.testByokConnectionDirect(baseUrl, apiKey, textModel, visionModel)
                _byokTestFeedback.value = true to msg
                toast(msg, ToastTone.SUCCESS)
            } catch (e: Exception) {
                val err = e.message ?: "请核对 API Key、接口地址和模型名称"
                _byokTestFeedback.value = false to err
                toast("AI 接口测试失败：$err", ToastTone.ERROR)
            } finally {
                _isTestingByok.value = false
            }
        }
    }

    /**
     * 一键导入同学/课题组分享的配置口令（自动保存并逐项测通）
     */
    fun importSharedApiConfig(config: SharedApiConfig) {
        val current = settings.value
        val summary = config.summaryLabel()
        toast("已导入配置口令（$summary），正在验证连通性…", ToastTone.SUCCESS)
        if (config.hasYuanbao) {
            val url = config.yuanbaoApiUrl.ifBlank { current.yuanbaoApiUrl }
            saveAndTestYuanbao(url, config.yuanbaoApiKey)
        }
        if (config.hasByok) {
            val baseUrl = config.byokBaseUrl.ifBlank { current.byokBaseUrl }
            val textModel = config.byokTextModel.ifBlank { current.byokTextModel }
            val visionModel = config.byokVisionModel
            saveAndTestByok(baseUrl, config.byokApiKey, textModel, visionModel)
        }
        if (config.hasPkulaw) {
            saveAndTestPkulaw(config.pkulawApiKey)
        }
    }

    fun saveSyncSettings(repoSlug: String, directFallback: Boolean) {
        viewModelScope.launch {
            repo.settingsStore.updateSyncConfig(repoSlug, directFallback)
            toast("数据源配置已更新", ToastTone.SUCCESS)
        }
    }

    fun saveCheckinPrefs(targetCount: Int, verifiedOnly: Boolean) {
        viewModelScope.launch {
            repo.settingsStore.updateCheckinPrefs(targetCount, verifiedOnly)
            repo.updateYearGoalTarget(_selectedYearCode.value, targetCount)
            WidgetUpdater.requestRefreshAsync(getApplication())
            toast("本学年目标已设为 $targetCount 场", ToastTone.SUCCESS)
        }
    }

    fun setClipboardPromptEnabled(enabled: Boolean) {
        viewModelScope.launch { repo.settingsStore.updateClipboardPrompt(enabled) }
    }

    fun syncDailyPapersNow() {
        if (_isSyncingPapers.value) return
        viewModelScope.launch {
            val startedAt = System.currentTimeMillis()
            _isSyncingPapers.value = true
            try {
                val msg = repo.syncDailyPapersNow()
                val elapsed = System.currentTimeMillis() - startedAt
                if (elapsed < 380L) delay(380L - elapsed)
                _lastPapersRefreshOk.value = msg.startsWith("已同步") || msg.startsWith("北大法宝")
                toast(msg, if (_lastPapersRefreshOk.value) ToastTone.SUCCESS else ToastTone.INFO)
            } catch (e: Exception) {
                _lastPapersRefreshOk.value = false
                toast("论文同步失败：${e.message}", ToastTone.ERROR)
            } finally {
                _isSyncingPapers.value = false
            }
        }
    }

    fun markPaperRead(paperId: String) {
        viewModelScope.launch { repo.markPaperRead(paperId) }
    }

    fun togglePaperBookmarked(paperId: String) {
        viewModelScope.launch {
            val bookmarked = repo.togglePaperBookmarked(paperId)
            toast(if (bookmarked) "已星标收藏该篇论文" else "已取消论文收藏", ToastTone.SUCCESS)
        }
    }

    fun updatePaperNote(paperId: String, note: String) {
        viewModelScope.launch {
            repo.updatePaperNote(paperId, note)
            toast("阅读批注已保存", ToastTone.SUCCESS)
        }
    }
}
