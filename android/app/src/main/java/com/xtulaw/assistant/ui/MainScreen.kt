package com.xtulaw.assistant.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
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
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xtulaw.assistant.data.local.LectureCheckinEntity
import com.xtulaw.assistant.ui.cfps.CfpDetailPage
import com.xtulaw.assistant.ui.cfps.CfpsScreen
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

@Composable
fun MainScreen(viewModel: XtuAppViewModel) {
    val context = LocalContext.current

    val currentTab by viewModel.currentTab.collectAsState()
    val showSettings by viewModel.showSettings.collectAsState()
    val openApiConfigDirectly by viewModel.openApiConfigDirectly.collectAsState()
    val showOnboarding by viewModel.showOnboarding.collectAsState()
    val toastState by viewModel.toastState.collectAsState()
    val lectures by viewModel.lectures.collectAsState()
    val cfps by viewModel.cfps.collectAsState()
    val goals by viewModel.goals.collectAsState()
    val selectedYearCode by viewModel.selectedYearCode.collectAsState()
    val yearCheckins by viewModel.currentYearCheckins.collectAsState()
    val allCheckins by viewModel.allCheckins.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val isSyncingLectures by viewModel.isSyncingLectures.collectAsState()
    val lastLecturesRefreshOk by viewModel.lastLecturesRefreshOk.collectAsState()
    val isSyncingCfps by viewModel.isSyncingCfps.collectAsState()
    val lastCfpsRefreshOk by viewModel.lastCfpsRefreshOk.collectAsState()
    val isBusy by viewModel.isBusy.collectAsState()
    val isTestingYuanbao by viewModel.isTestingYuanbao.collectAsState()
    val yuanbaoTestFeedback by viewModel.yuanbaoTestFeedback.collectAsState()
    val isTestingByok by viewModel.isTestingByok.collectAsState()
    val byokTestFeedback by viewModel.byokTestFeedback.collectAsState()
    val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsState()
    val updateDialogState by viewModel.updateDialogState.collectAsState()
    val pendingPrefill by viewModel.pendingCheckinPrefill.collectAsState()
    val clipboardSuggestion by viewModel.clipboardSuggestion.collectAsState()
    val manualCfpSeed by viewModel.manualCfpDialogSeed.collectAsState()

    // 沉浸式二级详情页路由（全部以 ID 实时关联数据流 + 保留退场动画期间的最后一帧内容，彻底消除关闭瞬间的白屏闪现）
    var detailLectureId by remember { mutableStateOf<String?>(null) }
    var detailCfpId by remember { mutableStateOf<String?>(null) }
    var detailCheckinId by remember { mutableStateOf<Long?>(null) }

    val activeLecture = remember(lectures, detailLectureId) {
        detailLectureId?.let { id -> lectures.firstOrNull { it.lecture.id == id } }
    }
    val activeCfp = remember(cfps, detailCfpId) {
        detailCfpId?.let { id -> cfps.firstOrNull { it.cfp.id == id } }
    }
    val activeCheckin = remember(allCheckins, detailCheckinId) {
        detailCheckinId?.let { id -> allCheckins.firstOrNull { it.id == id } }
    }

    var renderedLecture by remember { mutableStateOf<com.xtulaw.assistant.data.local.LectureWithState?>(null) }
    var renderedCfp by remember { mutableStateOf<com.xtulaw.assistant.data.local.CfpWithState?>(null) }
    var renderedCheckin by remember { mutableStateOf<LectureCheckinEntity?>(null) }
    if (activeLecture != null) renderedLecture = activeLecture
    if (activeCfp != null) renderedCfp = activeCfp
    if (activeCheckin != null) renderedCheckin = activeCheckin

    val hasOverlayOpen = activeLecture != null || activeCfp != null || activeCheckin != null || showSettings

    // 澎湃 OS / iOS 视差联动动效：二级页面滑入时底层主页优雅微缩 + 轻微左移 + 柔暗压底
    val backgroundScale by animateFloatAsState(
        targetValue = if (hasOverlayOpen) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 360f),
        label = "bgParallaxScale"
    )
    val backgroundShiftX by animateDpAsState(
        targetValue = if (hasOverlayOpen) (-22).dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 360f),
        label = "bgParallaxShift"
    )
    val scrimAlpha by animateFloatAsState(
        targetValue = if (hasOverlayOpen) 0.24f else 0f,
        animationSpec = tween(260),
        label = "bgScrimAlpha"
    )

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

    // 显式 Surface 包裹，保证深色/浅色模式下全局 LocalContentColor 永远正确继承！
    Surface(
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.fillMaxSize()
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWideScreen = maxWidth >= 600.dp

            // 主界面层（带二级页打开时的视差微缩联动）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = backgroundScale
                        scaleY = backgroundScale
                        translationX = backgroundShiftX.toPx()
                    }
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    // 平板宽屏：左侧悬浮液态玻璃侧边导航（带真实纵向滑块）
                    if (isWideScreen) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxHeight()
                                .statusBarsPadding()
                                .navigationBarsPadding()
                                .padding(start = 14.dp, top = 16.dp, bottom = 16.dp)
                        ) {
                            FloatingGlassSideRail(
                                currentTab = currentTab,
                                iconOnly = settings.dockIconOnly,
                                onSelectTab = viewModel::selectTab,
                                onOpenSettings = { viewModel.openSettings(true) }
                            )
                        }
                    }

                    // 内容区 + 手机悬浮液态玻璃胶囊底栏
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        // 一级频道物理弹簧视差横滑 + 微缩放丝滑过渡
                        AnimatedContent(
                            targetState = currentTab,
                            transitionSpec = {
                                val forward = targetState.ordinal > initialState.ordinal
                                val slideSpring = spring<IntOffset>(
                                    dampingRatio = 0.86f,
                                    stiffness = 380f
                                )
                                val enter = slideInHorizontally(
                                    animationSpec = slideSpring,
                                    initialOffsetX = { if (forward) (it * 0.28f).toInt() else -(it * 0.28f).toInt() }
                                ) + fadeIn(tween(240, easing = FastOutSlowInEasing)) + scaleIn(
                                    initialScale = 0.965f,
                                    animationSpec = tween(260, easing = FastOutSlowInEasing)
                                )
                                val exit = slideOutHorizontally(
                                    animationSpec = slideSpring,
                                    targetOffsetX = { if (forward) -(it * 0.16f).toInt() else (it * 0.16f).toInt() }
                                ) + fadeOut(tween(170)) + scaleOut(
                                    targetScale = 0.975f,
                                    animationSpec = tween(200)
                                )
                                enter togetherWith exit
                            },
                            label = "mainTabTransition",
                            modifier = Modifier.fillMaxSize()
                        ) { tab ->
                            when (tab) {
                                MainTab.LECTURES -> LecturesScreen(
                                    lectures = lectures,
                                    isSyncing = isSyncingLectures,
                                    lastRefreshSucceeded = lastLecturesRefreshOk,
                                    isWideScreen = isWideScreen,
                                    onOpenSettings = { viewModel.openSettings(true) },
                                    onRefresh = viewModel::syncNow,
                                    onOpenDetail = { detailLectureId = it },
                                    onToggleInterested = viewModel::toggleLectureInterested,
                                    onQuickCheckin = { viewModel.startCheckinFromLecture(it.lecture) }
                                )

                                MainTab.CFPS -> CfpsScreen(
                                    cfps = cfps,
                                    isSyncing = isSyncingCfps,
                                    lastRefreshSucceeded = lastCfpsRefreshOk,
                                    isBusy = isBusy,
                                    manualDialogSeed = manualCfpSeed,
                                    isWideScreen = isWideScreen,
                                    onOpenSettings = { viewModel.openSettings(true) },
                                    onRefreshCfps = viewModel::syncCfpsNow,
                                    onOpenDetail = { detailCfpId = it },
                                    onOpenManualDialog = viewModel::openManualCfpDialog,
                                    onCloseManualDialog = viewModel::closeManualCfpDialog,
                                    onParseText = viewModel::parseCfpInputAsync,
                                    onParseScreenshot = viewModel::parseCfpScreenshotAsync,
                                    onSaveManualCfp = { viewModel.saveManualCfp(it) }
                                )

                                MainTab.CHECKIN -> CheckinScreen(
                                    selectedYearCode = selectedYearCode,
                                    goals = goals,
                                    yearCheckins = yearCheckins,
                                    allCheckins = allCheckins,
                                    settings = settings,
                                    pendingPrefill = pendingPrefill,
                                    isBusy = isBusy,
                                    isWideScreen = isWideScreen,
                                    onOpenSettings = { viewModel.openSettings(true) },
                                    onSelectYear = viewModel::selectAcademicYear,
                                    onClearPrefill = viewModel::clearPendingCheckinPrefill,
                                    onOpenCheckinDetail = { detailCheckinId = it.id },
                                    onPreparePhoto = viewModel::preparePhotoForCheckin,
                                    onCommitCheckin = viewModel::commitCheckin,
                                    onExportZip = viewModel::exportYearZip,
                                    onToast = viewModel::toast
                                )
                            }
                        }

                        // 微信剪贴板检测到征文时的悬浮液态玻璃灵动条（仅在讲座/征文页展示，绝不遮挡打卡界面；30 秒后带丝滑动画退场）
                        var lastClipboardPreview by remember { mutableStateOf("") }
                        if (!clipboardSuggestion.isNullOrBlank()) {
                            lastClipboardPreview = clipboardSuggestion!!
                        }
                        androidx.compose.animation.AnimatedVisibility(
                            visible = clipboardSuggestion != null && currentTab != MainTab.CHECKIN && !hasOverlayOpen,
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
                                    modifier = Modifier.fillMaxWidth()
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

                        // 手机窄屏：BiliPai 同款「真实液态滑块悬浮胶囊底栏 + 右侧圆形快操键」（支持无字极简 Dock）
                        if (!isWideScreen) {
                            FloatingGlassBottomBar(
                                currentTab = currentTab,
                                iconOnly = settings.dockIconOnly,
                                onSelectTab = viewModel::selectTab,
                                onQuickAction = {
                                    when (currentTab) {
                                        MainTab.LECTURES -> viewModel.startCheckinFromLectureEmpty()
                                        MainTab.CFPS -> viewModel.openManualCfpDialog("")
                                        MainTab.CHECKIN -> viewModel.startCheckinFromLectureEmpty()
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

                // 底层柔和压暗幕布（二级页面滑入时提供立体景深）
                if (scrimAlpha > 0.005f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = scrimAlpha))
                    )
                }
            }

            // 沉浸式二级详情页叠层（物理弹簧丝滑推入 + 退场完整保留内容不闪白）
            SmoothOverlayPage(visible = activeLecture != null) {
                renderedLecture?.let { item ->
                    LectureDetailPage(
                        item = item,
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

            SmoothOverlayPage(visible = activeCfp != null) {
                renderedCfp?.let { item ->
                    CfpDetailPage(
                        item = item,
                        onBack = { detailCfpId = null },
                        onUpdateTrack = { status, note -> viewModel.updateCfpTrack(item.cfp.id, status, note) },
                        onCalendarAdded = { viewModel.markCfpCalendarAdded(item.cfp.id) },
                        onDeleteManual = {
                            detailCfpId = null
                            viewModel.deleteManualCfp(item.cfp.id)
                        },
                        onToast = viewModel::toast
                    )
                }
            }

            SmoothOverlayPage(visible = activeCheckin != null) {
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

            SmoothOverlayPage(visible = showSettings) {
                SettingsScreen(
                    settings = settings,
                    isTestingYuanbao = isTestingYuanbao,
                    yuanbaoTestFeedback = yuanbaoTestFeedback,
                    isTestingByok = isTestingByok,
                    byokTestFeedback = byokTestFeedback,
                    isCheckingUpdate = isCheckingUpdate,
                    openApiConfigOnEnter = openApiConfigDirectly,
                    onConsumedApiConfigJump = viewModel::clearApiConfigJumpFlag,
                    onBack = { viewModel.openSettings(false) },
                    onSaveYuanbao = viewModel::saveYuanbaoSettings,
                    onTestYuanbao = viewModel::saveAndTestYuanbao,
                    onSaveByok = viewModel::saveByokSettings,
                    onTestByok = viewModel::saveAndTestByok,
                    onImportSharedConfig = viewModel::importSharedApiConfig,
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
 */
@Composable
private fun FloatingGlassBottomBar(
    currentTab: MainTab,
    iconOnly: Boolean,
    onSelectTab: (MainTab) -> Unit,
    onQuickAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val tabs = MainTab.entries
    val selectedIndex = tabs.indexOf(currentTab).coerceAtLeast(0)
    val thumbBg = if (isDark) Color.White.copy(alpha = 0.14f) else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.90f)
    val barHeight by animateDpAsState(
        targetValue = if (iconOnly) 54.dp else 62.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 400f),
        label = "dockHeight"
    )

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
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp)
            ) {
                val itemWidth = maxWidth / tabs.size
                val slideOffset by animateDpAsState(
                    targetValue = itemWidth * selectedIndex,
                    animationSpec = spring(
                        dampingRatio = 0.68f,
                        stiffness = 380f
                    ),
                    label = "bottomPillSlide"
                )

                // 真实滑行的液态玻璃高亮滑块
                Box(
                    modifier = Modifier
                        .offset { IntOffset(slideOffset.roundToPx(), 0) }
                        .width(itemWidth)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(thumbBg)
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxSize()
                ) {
                    tabs.forEach { tab ->
                        val selected = tab == currentTab
                        val tint by animateColorAsState(
                            targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            animationSpec = tween(220),
                            label = "navTint"
                        )
                        val iconPop by animateFloatAsState(
                            targetValue = if (selected) 1.14f else 1f,
                            animationSpec = spring(dampingRatio = 0.52f, stiffness = 460f),
                            label = "navIconPop"
                        )

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .bounceClickable(pressedScale = 0.88f, haptic = true, showRipple = false) { onSelectTab(tab) }
                        ) {
                            Icon(
                                imageVector = iconForTab(tab),
                                contentDescription = tab.title,
                                tint = tint,
                                modifier = Modifier
                                    .size(if (iconOnly) 24.dp else 21.dp)
                                    .graphicsLayer(scaleX = iconPop, scaleY = iconPop)
                            )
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
                val actionIcon = when (tab) {
                    MainTab.CFPS -> Icons.Default.Add
                    MainTab.LECTURES, MainTab.CHECKIN -> Icons.Default.CameraAlt
                }
                Icon(
                    imageVector = actionIcon,
                    contentDescription = "快捷操作",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(23.dp)
                )
            }
        }
    }
}

/**
 * 平板宽屏专属：悬浮圆角液态玻璃侧边栏（带真实纵向物理滑块 + 支持无字纯净模式）
 */
@Composable
private fun FloatingGlassSideRail(
    currentTab: MainTab,
    iconOnly: Boolean,
    onSelectTab: (MainTab) -> Unit,
    onOpenSettings: () -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val tabs = MainTab.entries
    val selectedIndex = tabs.indexOf(currentTab).coerceAtLeast(0)
    val thumbBg = if (isDark) Color.White.copy(alpha = 0.14f) else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f)
    val railWidth by animateDpAsState(
        targetValue = if (iconOnly) 66.dp else 74.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 400f),
        label = "railWidth"
    )
    val slotSize = if (iconOnly) 50.dp else 56.dp
    val itemStep = slotSize + 10.dp

    LiquidGlassSurface(
        shape = RoundedCornerShape(32.dp),
        shadowElevation = 16.dp,
        modifier = Modifier
            .width(railWidth)
            .fillMaxHeight()
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 20.dp, horizontal = 8.dp)
        ) {
            Spacer(Modifier.weight(0.18f))

            Box(
                modifier = Modifier
                    .width(slotSize)
                    .height(itemStep * tabs.size - 10.dp)
            ) {
                val slideY by animateDpAsState(
                    targetValue = itemStep * selectedIndex,
                    animationSpec = spring(dampingRatio = 0.68f, stiffness = 380f),
                    label = "railSlideY"
                )

                Box(
                    modifier = Modifier
                        .offset { IntOffset(0, slideY.roundToPx()) }
                        .size(slotSize)
                        .clip(RoundedCornerShape(18.dp))
                        .background(thumbBg)
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize()
                ) {
                    tabs.forEach { tab ->
                        val selected = tab == currentTab
                        val tint by animateColorAsState(
                            targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            animationSpec = tween(220),
                            label = "railTint"
                        )
                        val iconPop by animateFloatAsState(
                            targetValue = if (selected) 1.14f else 1f,
                            animationSpec = spring(dampingRatio = 0.52f, stiffness = 460f),
                            label = "railIconPop"
                        )
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .size(slotSize)
                                .clip(RoundedCornerShape(18.dp))
                                .bounceClickable(pressedScale = 0.88f, haptic = true, showRipple = false) { onSelectTab(tab) }
                        ) {
                            Icon(
                                iconForTab(tab),
                                tab.title,
                                tint = tint,
                                modifier = Modifier
                                    .size(if (iconOnly) 24.dp else 22.dp)
                                    .graphicsLayer(scaleX = iconPop, scaleY = iconPop)
                            )
                            if (!iconOnly) {
                                Spacer(Modifier.height(3.dp))
                                Text(tab.title, fontSize = 11.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, color = tint)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.weight(1f))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .size(slotSize)
                    .clip(RoundedCornerShape(18.dp))
                    .bounceClickable(pressedScale = 0.88f, haptic = true, onClick = onOpenSettings)
            ) {
                Icon(Icons.Default.Settings, "设置", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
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
    MainTab.CFPS -> Icons.AutoMirrored.Filled.Article
    MainTab.CHECKIN -> Icons.Default.CameraAlt
}
