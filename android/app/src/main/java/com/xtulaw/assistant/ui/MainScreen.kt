package com.xtulaw.assistant.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xtulaw.assistant.R
import com.xtulaw.assistant.data.local.LectureCheckinEntity
import com.xtulaw.assistant.data.local.VerifyStatus
import com.xtulaw.assistant.domain.AcademicYearRule
import com.xtulaw.assistant.ui.affairs.AffairsHubScreen
import com.xtulaw.assistant.ui.affairs.ArticleDetailModel
import com.xtulaw.assistant.ui.affairs.ArticleDetailPage
import com.xtulaw.assistant.ui.cfps.CfpDetailPage
import com.xtulaw.assistant.ui.cfps.CfpsScreen
import com.xtulaw.assistant.ui.cfps.DailyPaperDetailPage
import com.xtulaw.assistant.ui.checkin.CheckinDetailPage
import com.xtulaw.assistant.ui.checkin.CheckinScreen
import com.xtulaw.assistant.ui.common.AppUpdateModalDialog
import com.xtulaw.assistant.ui.common.FloatingGlassToastHost
import com.xtulaw.assistant.ui.common.LiquidGlassSurface
import com.xtulaw.assistant.ui.common.SmoothOverlayPage
import com.xtulaw.assistant.ui.common.SystemIntents
import com.xtulaw.assistant.ui.common.bounceClickable
import com.xtulaw.assistant.ui.lectures.LectureDetailPage
import com.xtulaw.assistant.ui.lectures.LecturesScreen
import com.xtulaw.assistant.ui.onboarding.OnboardingOverlay
import com.xtulaw.assistant.ui.settings.SettingsScreen
import com.xtulaw.assistant.ui.theme.LocalThemeAccent
import com.xtulaw.assistant.ui.theme.SoftCoral
import com.xtulaw.assistant.ui.theme.ThemeAccent
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private data class ArticleDetailKey(
    val isRule: Boolean,
    val id: String
)

@Composable
fun MainScreen(viewModel: XtuAppViewModel) {
    val context = LocalContext.current

    val currentTab by viewModel.currentTab.collectAsState()
    val showCheckinPage by viewModel.showCheckinPage.collectAsState()
    val showSettings by viewModel.showSettings.collectAsState()
    val openApiConfigDirectly by viewModel.openApiConfigDirectly.collectAsState()
    val showOnboarding by viewModel.showOnboarding.collectAsState()
    val toastState by viewModel.toastState.collectAsState()
    val lectures by viewModel.lectures.collectAsState()
    val cfps by viewModel.cfps.collectAsState()
    val notices by viewModel.notices.collectAsState()
    val rules by viewModel.rules.collectAsState()
    val dailyPapers by viewModel.dailyPapers.collectAsState()
    val goals by viewModel.goals.collectAsState()
    val selectedYearCode by viewModel.selectedYearCode.collectAsState()
    val yearCheckins by viewModel.currentYearCheckins.collectAsState()
    val allCheckins by viewModel.allCheckins.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val isSyncingLectures by viewModel.isSyncingLectures.collectAsState()
    val lastLecturesRefreshOk by viewModel.lastLecturesRefreshOk.collectAsState()
    val isSyncingCfps by viewModel.isSyncingCfps.collectAsState()
    val lastCfpsRefreshOk by viewModel.lastCfpsRefreshOk.collectAsState()
    val isSyncingPapers by viewModel.isSyncingPapers.collectAsState()
    val lastPapersRefreshOk by viewModel.lastPapersRefreshOk.collectAsState()
    val isBusy by viewModel.isBusy.collectAsState()
    val isTestingYuanbao by viewModel.isTestingYuanbao.collectAsState()
    val yuanbaoTestFeedback by viewModel.yuanbaoTestFeedback.collectAsState()
    val isTestingByok by viewModel.isTestingByok.collectAsState()
    val byokTestFeedback by viewModel.byokTestFeedback.collectAsState()
    val isTestingPkulaw by viewModel.isTestingPkulaw.collectAsState()
    val pkulawTestFeedback by viewModel.pkulawTestFeedback.collectAsState()
    val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsState()
    val updateDialogState by viewModel.updateDialogState.collectAsState()
    val pendingPrefill by viewModel.pendingCheckinPrefill.collectAsState()
    val clipboardSuggestion by viewModel.clipboardSuggestion.collectAsState()
    val manualCfpSeed by viewModel.manualCfpDialogSeed.collectAsState()
    val overlayClearVersion by viewModel.overlayClearVersion.collectAsState()

    // 讲座页顶部胶囊展示当前默认学年的实时集章进度（与讲座卡片「已参加」徽章实时联动）
    val currentAcademicYearCode = remember { AcademicYearRule.defaultYearForDate().yearCode }
    val currentYearTarget = remember(goals, currentAcademicYearCode, settings.defaultTargetCount) {
        (goals.firstOrNull { it.yearCode == currentAcademicYearCode }?.targetCount ?: settings.defaultTargetCount)
            .coerceAtLeast(1)
    }
    val currentYearCompleted = remember(allCheckins, currentAcademicYearCode, settings.countVerifiedOnly) {
        val list = allCheckins.filter { it.yearCode == currentAcademicYearCode }
        if (settings.countVerifiedOnly) list.count { it.verifyStatus == VerifyStatus.VERIFIED } else list.size
    }
    val checkedLectureIds = remember(allCheckins) {
        allCheckins.mapNotNull { it.lectureId?.takeIf { id -> id.isNotBlank() } }.toSet()
    }
    val checkedTitles = remember(allCheckins) {
        allCheckins.mapNotNull { it.title.trim().takeIf { t -> t.isNotBlank() } }.toSet()
    }
    val unreadNoticesCount = remember(notices) { notices.count { !it.isRead } }

    // 沉浸式二级页与详情页路由（全部以 ID 实时关联数据流 + 保留退场动画最后一帧内容，消除关闭瞬间白屏闪现）
    var detailLectureId by remember { mutableStateOf<String?>(null) }
    var detailCfpId by remember { mutableStateOf<String?>(null) }
    var detailPaperId by remember { mutableStateOf<String?>(null) }
    var detailCheckinId by remember { mutableStateOf<Long?>(null) }
    var detailArticleKey by remember { mutableStateOf<ArticleDetailKey?>(null) }

    // 从小部件、通知栏或外部跳转切换目标页面时，统一收起所有可能遮挡的二级详情浮层
    LaunchedEffect(overlayClearVersion) {
        if (overlayClearVersion > 0) {
            detailArticleKey = null
            detailLectureId = null
            detailCfpId = null
            detailPaperId = null
            detailCheckinId = null
        }
    }

    val activeLecture = remember(lectures, detailLectureId) {
        detailLectureId?.let { id -> lectures.firstOrNull { it.lecture.id == id } }
    }
    val activeCfp = remember(cfps, detailCfpId) {
        detailCfpId?.let { id -> cfps.firstOrNull { it.cfp.id == id } }
    }
    val activePaper = remember(dailyPapers, detailPaperId) {
        detailPaperId?.let { id -> dailyPapers.firstOrNull { it.paper.id == id } }
    }
    val activeCheckin = remember(allCheckins, detailCheckinId) {
        detailCheckinId?.let { id -> allCheckins.firstOrNull { it.id == id } }
    }
    val activeArticle = remember(notices, rules, detailArticleKey) {
        detailArticleKey?.let { key ->
            if (key.isRule) {
                rules.firstOrNull { it.rule.id == key.id }?.let { ArticleDetailModel.fromRule(it) }
            } else {
                notices.firstOrNull { it.notice.id == key.id }?.let { ArticleDetailModel.fromNotice(it) }
            }
        }
    }

    // 若后台清理移除了当前打开的征文或论文，同步清空其 ID，防止后续再入库时意外自动弹出详情页
    LaunchedEffect(detailCfpId, activeCfp, cfps) {
        if (detailCfpId != null && activeCfp == null && cfps.isNotEmpty()) detailCfpId = null
    }
    LaunchedEffect(detailPaperId, activePaper, dailyPapers) {
        if (detailPaperId != null && activePaper == null && dailyPapers.isNotEmpty()) detailPaperId = null
    }

    var renderedLecture by remember { mutableStateOf<com.xtulaw.assistant.data.local.LectureWithState?>(null) }
    var renderedCfp by remember { mutableStateOf<com.xtulaw.assistant.data.local.CfpWithState?>(null) }
    var renderedPaper by remember { mutableStateOf<com.xtulaw.assistant.data.local.DailyPaperWithState?>(null) }
    var renderedCheckin by remember { mutableStateOf<LectureCheckinEntity?>(null) }
    var renderedArticle by remember { mutableStateOf<ArticleDetailModel?>(null) }
    if (activeLecture != null) renderedLecture = activeLecture
    if (activeCfp != null) renderedCfp = activeCfp
    if (activePaper != null) renderedPaper = activePaper
    if (activeCheckin != null) renderedCheckin = activeCheckin
    if (activeArticle != null) renderedArticle = activeArticle

    val hasOverlayOpen = showCheckinPage ||
        activeLecture != null ||
        activeCfp != null ||
        activePaper != null ||
        activeCheckin != null ||
        activeArticle != null ||
        showSettings

    LaunchedEffect(Unit) {
        viewModel.exportEvents.collect { evt ->
            val ok = SystemIntents.shareZipFile(context, evt.zipFile, evt.yearCode)
            if (ok) {
                viewModel.toast("已打包 ${evt.yearCode} 学年听讲证明（共 ${evt.count} 场）")
            } else {
                viewModel.toast("已导出至 ${evt.zipFile.name}")
            }
        }
    }

    val tabs = MainTab.entries
    val pagerState = rememberPagerState(initialPage = currentTab.ordinal, pageCount = { tabs.size })
    val scope = rememberCoroutineScope()
    val pagerPosition by remember(pagerState) {
        derivedStateOf {
            (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                .coerceIn(0f, (tabs.size - 1).toFloat())
        }
    }

    // 手势左右滑动切页后实时同步当前主频道（零闪烁）
    LaunchedEffect(pagerState.settledPage) {
        val settled = tabs.getOrNull(pagerState.settledPage) ?: return@LaunchedEffect
        if (settled != currentTab) {
            viewModel.selectTabFromSwipe(settled)
        }
    }

    // 外部跳转（桌面小部件、通知栏、剪贴板快捷录入等）同步平滑滑行到目标页
    LaunchedEffect(currentTab) {
        val targetIdx = currentTab.ordinal
        if (pagerState.currentPage != targetIdx && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(
                page = targetIdx,
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 360f)
            )
        }
    }

    fun selectPrimaryTab(tab: MainTab) {
        detailArticleKey = null
        detailLectureId = null
        detailCfpId = null
        detailPaperId = null
        detailCheckinId = null
        viewModel.selectTab(tab)
        if (pagerState.targetPage != tab.ordinal) {
            scope.launch {
                pagerState.animateScrollToPage(
                    page = tab.ordinal,
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 380f)
                )
            }
        }
    }

    // 显式 Surface 包裹，保证深色/浅色模式下全局 LocalContentColor 永远正确继承！
    Surface(
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.fillMaxSize()
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWideScreen = maxWidth >= 600.dp
            val isExpandedScreen = maxWidth >= 840.dp

            // 澎湃 OS / iPadOS 视差联动动效：手机端微缩左移，平板端柔和微缩压暗衬托居中玻璃浮窗
            val activeBgScale by animateFloatAsState(
                targetValue = when {
                    !hasOverlayOpen -> 1f
                    isWideScreen -> 0.975f
                    else -> 0.94f
                },
                animationSpec = spring(dampingRatio = 0.88f, stiffness = 360f),
                label = "bgAdaptiveScale"
            )
            val activeBgShiftX by animateDpAsState(
                targetValue = if (hasOverlayOpen && !isWideScreen) (-22).dp else 0.dp,
                animationSpec = spring(dampingRatio = 0.88f, stiffness = 360f),
                label = "bgAdaptiveShift"
            )
            val activeScrimAlpha by animateFloatAsState(
                targetValue = when {
                    !hasOverlayOpen -> 0f
                    isWideScreen -> 0.42f
                    else -> 0.24f
                },
                animationSpec = tween(240),
                label = "bgAdaptiveScrim"
            )

            // 主界面层（带二级页打开时的视差微缩联动）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = activeBgScale
                        scaleY = activeBgScale
                        translationX = activeBgShiftX.toPx()
                    }
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    // 平板宽屏：左侧悬浮液态玻璃侧边导航（顶部品牌标 + 居中 3 频道 + 底部快操与设置）
                    if (isWideScreen) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxHeight()
                                .statusBarsPadding()
                                .navigationBarsPadding()
                                .padding(start = 14.dp, end = 2.dp, top = 12.dp, bottom = 14.dp)
                        ) {
                            FloatingGlassSideRail(
                                currentTab = currentTab,
                                pagePosition = pagerPosition,
                                iconOnly = settings.dockIconOnly,
                                unreadNoticesCount = unreadNoticesCount,
                                onSelectTab = ::selectPrimaryTab,
                                onQuickAction = {
                                    when (currentTab) {
                                        MainTab.LECTURES -> viewModel.startCheckinFromLectureEmpty()
                                        MainTab.AFFAIRS -> viewModel.syncNow(true)
                                        MainTab.CFPS -> viewModel.openManualCfpDialog("")
                                    }
                                },
                                onOpenSettings = { viewModel.openSettings(true) }
                            )
                        }
                    }

                    // 内容区 + 手机悬浮液态玻璃胶囊底栏
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        // 一级频道真实手势左右滑动切换（HorizontalPager + 立体微缩放景深过渡 + 底部 Dock 1:1 跟手滑行）
                        HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = 1,
                            userScrollEnabled = !hasOverlayOpen && !showOnboarding,
                            key = { tabs[it].name },
                            modifier = Modifier.fillMaxSize()
                        ) { page ->
                            val tab = tabs[page]
                            val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).coerceIn(-1f, 1f)
                            val absOffset = abs(pageOffset)
                            val pageScale = 1f - 0.035f * absOffset
                            val pageAlpha = 1f - 0.16f * absOffset

                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = pageScale
                                        scaleY = pageScale
                                        alpha = pageAlpha
                                    }
                            ) {
                                when (tab) {
                                    MainTab.LECTURES -> LecturesScreen(
                                        lectures = lectures,
                                        checkedLectureIds = checkedLectureIds,
                                        checkedTitles = checkedTitles,
                                        yearCompletedCount = currentYearCompleted,
                                        yearTargetCount = currentYearTarget,
                                        isSyncing = isSyncingLectures,
                                        lastRefreshSucceeded = lastLecturesRefreshOk,
                                        isWideScreen = isWideScreen,
                                        onOpenSettings = { viewModel.openSettings(true) },
                                        onOpenCheckinPage = viewModel::openCheckinPage,
                                        onRefresh = viewModel::syncNow,
                                        onOpenDetail = { detailLectureId = it },
                                        onToggleInterested = viewModel::toggleLectureInterested,
                                        onQuickCheckin = { viewModel.startCheckinFromLecture(it.lecture) }
                                    )

                                    MainTab.AFFAIRS -> AffairsHubScreen(
                                        notices = notices,
                                        rules = rules,
                                        isSyncing = isSyncingLectures,
                                        lastRefreshSucceeded = lastLecturesRefreshOk,
                                        isWideScreen = isWideScreen,
                                        onOpenSettings = { viewModel.openSettings(true) },
                                        onRefresh = viewModel::syncNow,
                                        onMarkAllNoticesRead = viewModel::markAllNoticesRead,
                                        onToggleNoticeBookmarked = viewModel::toggleNoticeBookmarked,
                                        onToggleNoticePinned = viewModel::toggleNoticePinned,
                                        onToggleRuleBookmarked = viewModel::toggleRuleBookmarked,
                                        onToggleRulePinned = viewModel::toggleRulePinned,
                                        onOpenNotice = { detailArticleKey = ArticleDetailKey(isRule = false, id = it) },
                                        onOpenRule = { detailArticleKey = ArticleDetailKey(isRule = true, id = it) }
                                    )

                                    MainTab.CFPS -> CfpsScreen(
                                        cfps = cfps,
                                        dailyPapers = dailyPapers,
                                        isSyncing = isSyncingCfps,
                                        lastRefreshSucceeded = lastCfpsRefreshOk,
                                        isSyncingPapers = isSyncingPapers,
                                        lastPapersRefreshSucceeded = lastPapersRefreshOk,
                                        hasPkulawApiKey = settings.pkulawApiKey.isNotBlank(),
                                        isBusy = isBusy,
                                        manualDialogSeed = manualCfpSeed,
                                        isWideScreen = isWideScreen,
                                        onOpenSettings = { viewModel.openSettings(true) },
                                        onRefreshCfps = viewModel::syncCfpsNow,
                                        onRefreshPapers = viewModel::syncDailyPapersNow,
                                        onOpenDetail = { detailCfpId = it },
                                        onOpenPaperDetail = { detailPaperId = it },
                                        onTogglePaperBookmark = viewModel::togglePaperBookmarked,
                                        onOpenManualDialog = viewModel::openManualCfpDialog,
                                        onCloseManualDialog = viewModel::closeManualCfpDialog,
                                        onParseText = viewModel::parseCfpInputAsync,
                                        onParseScreenshot = viewModel::parseCfpScreenshotAsync,
                                        onSaveManualCfp = { viewModel.saveManualCfp(it) }
                                    )
                                }
                            }
                        }

                        // 微信剪贴板检测到征文时的悬浮液态玻璃灵动条（绝不遮挡二级打卡页或其他叠层；30 秒后带丝滑动画退场）
                        var lastClipboardPreview by remember { mutableStateOf("") }
                        if (!clipboardSuggestion.isNullOrBlank()) {
                            lastClipboardPreview = clipboardSuggestion!!
                        }
                        androidx.compose.animation.AnimatedVisibility(
                            visible = clipboardSuggestion != null && !hasOverlayOpen,
                            enter = slideInVertically(
                                initialOffsetY = { -it * 2 },
                                animationSpec = spring(dampingRatio = 0.72f, stiffness = 400f)
                            ) + scaleIn(
                                initialScale = 0.90f,
                                animationSpec = spring(dampingRatio = 0.72f, stiffness = 400f)
                            ) + fadeIn(tween(220)),
                            exit = slideOutVertically(
                                targetOffsetY = { -it * 2 },
                                animationSpec = tween(360, easing = FastOutSlowInEasing)
                            ) + scaleOut(
                                targetScale = 0.88f,
                                animationSpec = tween(320, easing = FastOutSlowInEasing)
                            ) + fadeOut(tween(260)),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .statusBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 62.dp)
                        ) {
                            val clipPreview = clipboardSuggestion ?: lastClipboardPreview
                            if (clipPreview.isNotBlank()) {
                                LiquidGlassSurface(
                                    shape = RoundedCornerShape(20.dp),
                                    shadowElevation = 12.dp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .widthIn(max = 540.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                    ) {
                                        Icon(Icons.Default.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("发现刚复制的征文信息", style = MaterialTheme.typography.labelLarge)
                                            Text(
                                                text = clipPreview.replace("\n", " "),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary)
                                                .bounceClickable(haptic = true, onClick = viewModel::acceptClipboardSuggestion)
                                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Text("一键录入", style = MaterialTheme.typography.labelMedium, color = Color.White)
                                        }
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "关闭",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .size(18.dp)
                                                .bounceClickable(onClick = viewModel::dismissClipboardSuggestion)
                                        )
                                    }
                                }
                            }
                        }

                        // 手机窄屏：BiliPai 同款「真实液态滑块悬浮胶囊底栏 + 右侧圆形快操键」（3 个一级 Tab：讲座 / 院务 / 征文）
                        if (!isWideScreen) {
                            FloatingGlassBottomBar(
                                currentTab = currentTab,
                                pagePosition = pagerPosition,
                                iconOnly = settings.dockIconOnly,
                                unreadNoticesCount = unreadNoticesCount,
                                onSelectTab = ::selectPrimaryTab,
                                onQuickAction = {
                                    when (currentTab) {
                                        MainTab.LECTURES -> viewModel.startCheckinFromLectureEmpty()
                                        MainTab.AFFAIRS -> viewModel.syncNow(true)
                                        MainTab.CFPS -> viewModel.openManualCfpDialog("")
                                    }
                                },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .padding(horizontal = 20.dp, vertical = 14.dp)
                            )
                        }
                    }
                }

                // 底层柔和压暗幕布（二级页面滑入/平板浮窗弹出时提供立体景深）
                if (activeScrimAlpha > 0.005f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = activeScrimAlpha))
                    )
                }
            }

            // 二级页面层 1：学年 8 次集章拍照打卡页（平板宽屏居中大浮窗展示 4 列集章墙）
            SmoothOverlayPage(
                visible = showCheckinPage,
                isWideScreen = isWideScreen,
                maxSheetWidth = if (isExpandedScreen) 900.dp else 720.dp,
                onDismiss = viewModel::closeCheckinPage
            ) {
                CheckinScreen(
                    selectedYearCode = selectedYearCode,
                    goals = goals,
                    yearCheckins = yearCheckins,
                    allCheckins = allCheckins,
                    settings = settings,
                    pendingPrefill = pendingPrefill,
                    isBusy = isBusy,
                    isWideScreen = isWideScreen,
                    onBack = viewModel::closeCheckinPage,
                    onSelectYear = viewModel::selectAcademicYear,
                    onClearPrefill = viewModel::clearPendingCheckinPrefill,
                    onOpenCheckinDetail = { detailCheckinId = it.id },
                    onPreparePhoto = viewModel::preparePhotoForCheckin,
                    onCommitCheckin = viewModel::commitCheckin,
                    onExportZip = viewModel::exportYearZip,
                    onToast = viewModel::toast
                )
            }

            // 三级详情页层：讲座详情、征文详情、打卡记录详情、统一院务文章详情
            SmoothOverlayPage(
                visible = activeLecture != null,
                isWideScreen = isWideScreen,
                maxSheetWidth = if (isExpandedScreen) 880.dp else 640.dp,
                onDismiss = { detailLectureId = null }
            ) {
                renderedLecture?.let { item ->
                    val isCheckedIn = item.lecture.id in checkedLectureIds ||
                        (item.lecture.title.isNotBlank() && item.lecture.title.trim() in checkedTitles)
                    LectureDetailPage(
                        item = item,
                        isCheckedIn = isCheckedIn,
                        isBusy = isBusy,
                        hasByokKey = settings.byokApiKey.isNotBlank(),
                        onBack = { detailLectureId = null },
                        onToggleInterested = { viewModel.toggleLectureInterested(item.lecture.id) },
                        onCalendarAdded = { viewModel.markLectureCalendarAdded(item.lecture.id) },
                        onStartCheckin = {
                            detailLectureId = null
                            viewModel.startCheckinFromLecture(item.lecture)
                        },
                        onParsePosterAi = { viewModel.parsePosterWithByok(item.lecture) },
                        onToast = viewModel::toast
                    )
                }
            }

            SmoothOverlayPage(
                visible = activeCfp != null,
                isWideScreen = isWideScreen,
                maxSheetWidth = if (isExpandedScreen) 860.dp else 640.dp,
                onDismiss = { detailCfpId = null }
            ) {
                renderedCfp?.let { item ->
                    CfpDetailPage(
                        item = item,
                        onBack = { detailCfpId = null },
                        onUpdateTrack = { status, note -> viewModel.updateCfpTrack(item.cfp.id, status, note) },
                        onUpdateDisciplineTags = { tags -> viewModel.updateCfpDisciplineTags(item.cfp.id, tags) },
                        onCalendarAdded = { viewModel.markCfpCalendarAdded(item.cfp.id) },
                        onDeleteManual = {
                            detailCfpId = null
                            viewModel.deleteManualCfp(item.cfp.id)
                        },
                        onToast = viewModel::toast
                    )
                }
            }

            SmoothOverlayPage(
                visible = activePaper != null,
                isWideScreen = isWideScreen,
                maxSheetWidth = if (isExpandedScreen) 760.dp else 660.dp,
                onDismiss = { detailPaperId = null }
            ) {
                renderedPaper?.let { paperItem ->
                    DailyPaperDetailPage(
                        item = paperItem,
                        onBack = { detailPaperId = null },
                        onMarkRead = { viewModel.markPaperRead(paperItem.paper.id) },
                        onToggleBookmark = { viewModel.togglePaperBookmarked(paperItem.paper.id) },
                        onSaveNote = { note -> viewModel.updatePaperNote(paperItem.paper.id, note) },
                        onToast = viewModel::toast
                    )
                }
            }

            SmoothOverlayPage(
                visible = activeCheckin != null,
                isWideScreen = isWideScreen,
                maxSheetWidth = if (isExpandedScreen) 760.dp else 640.dp,
                onDismiss = { detailCheckinId = null }
            ) {
                renderedCheckin?.let { rec ->
                    CheckinDetailPage(
                        record = rec,
                        onBack = { detailCheckinId = null },
                        onSave = { t, sp, loc, dt, nt ->
                            viewModel.updateCheckinMetadata(rec.id, t, sp, loc, dt, nt)
                            detailCheckinId = null
                        },
                        onDelete = {
                            viewModel.deleteCheckin(rec)
                            detailCheckinId = null
                        }
                    )
                }
            }

            SmoothOverlayPage(
                visible = activeArticle != null,
                isWideScreen = isWideScreen,
                maxSheetWidth = if (isExpandedScreen) 760.dp else 660.dp,
                onDismiss = { detailArticleKey = null }
            ) {
                renderedArticle?.let { article ->
                    ArticleDetailPage(
                        article = article,
                        onBack = { detailArticleKey = null },
                        onMarkRead = {
                            if (article.isRule) viewModel.markRuleRead(article.id)
                            else viewModel.markNoticeRead(article.id)
                        },
                        onToggleBookmark = {
                            if (article.isRule) viewModel.toggleRuleBookmarked(article.id)
                            else viewModel.toggleNoticeBookmarked(article.id)
                        },
                        onTogglePin = {
                            if (article.isRule) viewModel.toggleRulePinned(article.id)
                            else viewModel.toggleNoticePinned(article.id)
                        },
                        onToast = viewModel::toast
                    )
                }
            }

            SmoothOverlayPage(
                visible = showSettings,
                isWideScreen = isWideScreen,
                maxSheetWidth = if (isExpandedScreen) 720.dp else 640.dp,
                onDismiss = { viewModel.openSettings(false) }
            ) {
                SettingsScreen(
                    settings = settings,
                    isTestingYuanbao = isTestingYuanbao,
                    yuanbaoTestFeedback = yuanbaoTestFeedback,
                    isTestingByok = isTestingByok,
                    byokTestFeedback = byokTestFeedback,
                    isTestingPkulaw = isTestingPkulaw,
                    pkulawTestFeedback = pkulawTestFeedback,
                    isCheckingUpdate = isCheckingUpdate,
                    openApiConfigOnEnter = openApiConfigDirectly,
                    onConsumedApiConfigJump = viewModel::clearApiConfigJumpFlag,
                    onBack = { viewModel.openSettings(false) },
                    onSaveYuanbao = viewModel::saveYuanbaoSettings,
                    onTestYuanbao = viewModel::saveAndTestYuanbao,
                    onSaveByok = viewModel::saveByokSettings,
                    onTestByok = viewModel::saveAndTestByok,
                    onSavePkulaw = viewModel::savePkulawSettings,
                    onTestPkulaw = viewModel::saveAndTestPkulaw,
                    onImportSharedConfig = viewModel::importSharedApiConfig,
                    onSelectThemeAccent = viewModel::setThemeAccent,
                    onToggleDockIconOnly = viewModel::setDockIconOnly,
                    onSaveSync = viewModel::saveSyncSettings,
                    onSaveCheckinPrefs = viewModel::saveCheckinPrefs,
                    onToggleClipboardPrompt = viewModel::setClipboardPromptEnabled,
                    onRestoreBackupZip = viewModel::restoreFromZip,
                    onReplayOnboarding = viewModel::replayOnboarding,
                    onCheckUpdate = { viewModel.checkForAppUpdate(manual = true) },
                    onToast = viewModel::toast
                )
            }

            // 首次启动 & 设置页随时可重看的新手引导动画全屏叠层
            OnboardingOverlay(
                visible = showOnboarding,
                onFinish = viewModel::finishOnboarding
            )

            // 应用版本更新强提醒弹窗（支持一键自动下载安装，也可明确点击跳过）
            AppUpdateModalDialog(
                state = updateDialogState,
                onStartDownload = viewModel::startUpdateDownload,
                onCancelDownload = viewModel::cancelUpdateDownload,
                onRetryInstall = viewModel::retryInstallIfPermitted,
                onDismiss = viewModel::dismissUpdateDialog
            )

            // 灵动岛风格顶部悬浮液态玻璃胶囊提示（取代丑陋黑方框 Snackbar）
            FloatingGlassToastHost(
                toast = toastState,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 12.dp)
            )
        }
    }
}

/**
 * 复刻 BiliPai 首页底部的「真实物理滑块悬浮液态玻璃胶囊 + 右侧圆形快操键」
 * 适配 3 个一级频道：讲座 / 院务 / 征文（并支持无字极简 Dock 模式）
 */
@Composable
private fun FloatingGlassBottomBar(
    currentTab: MainTab,
    pagePosition: Float,
    iconOnly: Boolean,
    unreadNoticesCount: Int,
    onSelectTab: (MainTab) -> Unit,
    onQuickAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val isXtuRed = LocalThemeAccent.current == ThemeAccent.XTU_RED
    val tabs = MainTab.entries
    val selectedIndex = tabs.indexOf(currentTab).coerceAtLeast(0)
    val thumbBg = when {
        isDark && isXtuRed -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f)
        isDark -> Color.White.copy(alpha = 0.14f)
        else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f)
    }
    val barHeight by animateDpAsState(
        targetValue = if (iconOnly) 54.dp else 62.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 400f),
        label = "dockHeight"
    )
    // 滑动过程中的液态水滴微拉伸波形（静止为 0，滑动中段轻微舒展，到达后柔和回弹）
    val frac = pagePosition - pagePosition.toInt().toFloat()
    val liquidWave = sin(PI * frac.coerceIn(0f, 1f)).toFloat()

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
    ) {
        LiquidGlassSurface(
            shape = CircleShape,
            shadowElevation = 18.dp,
            modifier = Modifier
                .weight(1f)
                .height(barHeight)
                .pointerInput(selectedIndex, tabs.size) {
                    var totalDrag = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { totalDrag = 0f },
                        onHorizontalDrag = { _, dragAmount -> totalDrag += dragAmount },
                        onDragEnd = {
                            val threshold = (size.width / (tabs.size * 2.4f)).coerceAtLeast(36f)
                            when {
                                totalDrag > threshold && selectedIndex < tabs.lastIndex -> onSelectTab(tabs[selectedIndex + 1])
                                totalDrag < -threshold && selectedIndex > 0 -> onSelectTab(tabs[selectedIndex - 1])
                            }
                            totalDrag = 0f
                        }
                    )
                }
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp)
            ) {
                val itemWidth = maxWidth / tabs.size

                // 1:1 实时跟手滑行的液态玻璃高亮滑块（支持页面左右滑动与 Dock 直接横滑）
                Box(
                    modifier = Modifier
                        .offset { IntOffset((itemWidth.toPx() * pagePosition).roundToInt(), 0) }
                        .width(itemWidth)
                        .fillMaxHeight()
                        .graphicsLayer {
                            scaleX = 1f + 0.065f * liquidWave
                            scaleY = 1f - 0.055f * liquidWave
                        }
                        .clip(CircleShape)
                        .background(thumbBg)
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxSize()
                ) {
                    tabs.forEachIndexed { index, tab ->
                        val proximity = (1f - abs(pagePosition - index)).coerceIn(0f, 1f)
                        val selected = proximity >= 0.5f
                        val tint = lerp(
                            MaterialTheme.colorScheme.onSurfaceVariant,
                            MaterialTheme.colorScheme.primary,
                            proximity
                        )
                        val iconPop = 1f + 0.14f * proximity
                        val showDot = tab == MainTab.AFFAIRS && unreadNoticesCount > 0

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .bounceClickable(pressedScale = 0.88f, haptic = true, showRipple = false) { onSelectTab(tab) }
                        ) {
                            Box(contentAlignment = Alignment.TopEnd) {
                                Icon(
                                    imageVector = iconForTab(tab),
                                    contentDescription = tab.title,
                                    tint = tint,
                                    modifier = Modifier
                                        .size(if (iconOnly) 24.dp else 21.dp)
                                        .graphicsLayer(scaleX = iconPop, scaleY = iconPop)
                                )
                                if (showDot) {
                                    Box(
                                        modifier = Modifier
                                            .offset(x = 3.dp, y = (-2).dp)
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(SoftCoral)
                                    )
                                }
                            }
                            if (!iconOnly) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = tab.title,
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = tint
                                )
                            }
                        }
                    }
                }
            }
        }

        // 右侧独立悬浮玻璃圆形快操键（与 Dock 栏等高联动）
        LiquidGlassSurface(
            shape = CircleShape,
            shadowElevation = 18.dp,
            modifier = Modifier
                .size(barHeight)
                .bounceClickable(pressedScale = 0.86f, haptic = true, onClick = onQuickAction)
        ) {
            AnimatedContent(
                targetState = currentTab,
                transitionSpec = {
                    (scaleIn(initialScale = 0.6f, animationSpec = spring(dampingRatio = 0.6f, stiffness = 450f)) + fadeIn(tween(180))) togetherWith
                        (scaleOut(targetScale = 0.6f, animationSpec = tween(140)) + fadeOut(tween(120)))
                },
                label = "quickActionIcon",
                modifier = Modifier.align(Alignment.Center)
            ) { tab ->
                val (actionIcon, actionDesc) = when (tab) {
                    MainTab.LECTURES -> Icons.Default.CameraAlt to "快速拍照打卡"
                    MainTab.AFFAIRS -> Icons.Default.Refresh to "同步院务公告与制度"
                    MainTab.CFPS -> Icons.Default.Add to "手动录入征文"
                }
                Icon(
                    imageVector = actionIcon,
                    contentDescription = actionDesc,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(23.dp)
                )
            }
        }
    }
}

/**
 * 平板宽屏专属：iPadOS / BiliPai 风格悬浮圆角液态玻璃侧边栏
 * - 顶部锚定品牌圆角徽标，消除顶部大片留白；
 * - 中部自然居中排布 3 大频道（带真实纵向物理弹簧滑块 + 无字纯净模式）；
 * - 底部集成随当前频道切换的快捷动作键与设置入口，整体视觉均衡和谐。
 */
@Composable
private fun FloatingGlassSideRail(
    currentTab: MainTab,
    pagePosition: Float,
    iconOnly: Boolean,
    unreadNoticesCount: Int,
    onSelectTab: (MainTab) -> Unit,
    onQuickAction: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val isXtuRed = LocalThemeAccent.current == ThemeAccent.XTU_RED
    val tabs = MainTab.entries
    val thumbBg = when {
        isDark && isXtuRed -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f)
        isDark -> Color.White.copy(alpha = 0.14f)
        else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f)
    }
    val railWidth by animateDpAsState(
        targetValue = if (iconOnly) 66.dp else 76.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 400f),
        label = "railWidth"
    )
    val slotSize = if (iconOnly) 48.dp else 56.dp
    val itemGap = 12.dp
    val itemStep = slotSize + itemGap

    LiquidGlassSurface(
        shape = RoundedCornerShape(28.dp),
        shadowElevation = 16.dp,
        modifier = Modifier
            .width(railWidth)
            .fillMaxHeight()
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 16.dp, horizontal = 8.dp)
        ) {
            // 顶部品牌圆角徽标（优雅锚定视觉重心）
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .border(
                        width = 0.8.dp,
                        color = if (isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.06f),
                        shape = RoundedCornerShape(14.dp)
                    )
            ) {
                Image(
                    painter = painterResource(id = R.drawable.brand_avatar),
                    contentDescription = "湘大法学助手",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                modifier = Modifier.width(28.dp)
            )

            Spacer(Modifier.weight(0.35f))

            // 中部主导航滑块组（与平板手势横滑实时 1:1 联动）
            Box(
                modifier = Modifier
                    .width(slotSize)
                    .height(itemStep * tabs.size - itemGap)
            ) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset(0, (itemStep.toPx() * pagePosition).roundToInt()) }
                        .size(slotSize)
                        .clip(RoundedCornerShape(18.dp))
                        .background(thumbBg)
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(itemGap),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize()
                ) {
                    tabs.forEachIndexed { index, tab ->
                        val proximity = (1f - abs(pagePosition - index)).coerceIn(0f, 1f)
                        val selected = proximity >= 0.5f
                        val tint = lerp(
                            MaterialTheme.colorScheme.onSurfaceVariant,
                            MaterialTheme.colorScheme.primary,
                            proximity
                        )
                        val iconPop = 1f + 0.12f * proximity
                        val showDot = tab == MainTab.AFFAIRS && unreadNoticesCount > 0

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .size(slotSize)
                                .clip(RoundedCornerShape(18.dp))
                                .bounceClickable(pressedScale = 0.88f, haptic = true, showRipple = false) { onSelectTab(tab) }
                        ) {
                            Box(contentAlignment = Alignment.TopEnd) {
                                Icon(
                                    iconForTab(tab),
                                    tab.title,
                                    tint = tint,
                                    modifier = Modifier
                                        .size(if (iconOnly) 24.dp else 22.dp)
                                        .graphicsLayer(scaleX = iconPop, scaleY = iconPop)
                                )
                                if (showDot) {
                                    Box(
                                        modifier = Modifier
                                            .offset(x = 3.dp, y = (-2).dp)
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(SoftCoral)
                                    )
                                }
                            }
                            if (!iconOnly) {
                                Spacer(Modifier.height(3.dp))
                                Text(tab.title, fontSize = 11.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, color = tint)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            // 底部快捷动作键（随当前频道丝滑变形）
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (isDark) 0.72f else 0.92f))
                    .bounceClickable(pressedScale = 0.86f, haptic = true, onClick = onQuickAction)
            ) {
                AnimatedContent(
                    targetState = currentTab,
                    transitionSpec = {
                        (scaleIn(initialScale = 0.6f, animationSpec = spring(dampingRatio = 0.6f, stiffness = 450f)) + fadeIn(tween(180))) togetherWith
                            (scaleOut(targetScale = 0.6f, animationSpec = tween(140)) + fadeOut(tween(120)))
                    },
                    label = "railQuickActionIcon"
                ) { tab ->
                    val (actionIcon, actionDesc) = when (tab) {
                        MainTab.LECTURES -> Icons.Default.CameraAlt to "快速拍照打卡"
                        MainTab.AFFAIRS -> Icons.Default.Refresh to "同步院务公告与制度"
                        MainTab.CFPS -> Icons.Default.Add to "手动录入征文"
                    }
                    Icon(
                        imageVector = actionIcon,
                        contentDescription = actionDesc,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                modifier = Modifier.width(28.dp)
            )
            Spacer(Modifier.height(10.dp))

            // 底部设置入口
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .size(slotSize)
                    .clip(RoundedCornerShape(18.dp))
                    .bounceClickable(pressedScale = 0.88f, haptic = true, onClick = onOpenSettings)
            ) {
                Icon(Icons.Default.Settings, "设置", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(21.dp))
                if (!iconOnly) {
                    Spacer(Modifier.height(2.dp))
                    Text("设置", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun iconForTab(tab: MainTab) = when (tab) {
    MainTab.LECTURES -> Icons.Default.School
    MainTab.AFFAIRS -> Icons.Default.AccountBalance
    MainTab.CFPS -> Icons.AutoMirrored.Filled.Article
}
