package com.xtulaw.assistant.ui.cfps

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xtulaw.assistant.data.local.CfpWithState
import com.xtulaw.assistant.data.local.DailyPaperWithState
import com.xtulaw.assistant.data.local.TrackStatus
import com.xtulaw.assistant.data.remote.ParsedCfpDraft
import com.xtulaw.assistant.domain.CfpAudienceFilter
import com.xtulaw.assistant.domain.LawDisciplineClassifier
import com.xtulaw.assistant.domain.LawFuzzySearch
import com.xtulaw.assistant.domain.LectureStatusResolver
import com.xtulaw.assistant.ui.common.BiliPaiPullToRefreshBox
import com.xtulaw.assistant.ui.common.FloatingBlurredTopHeader
import com.xtulaw.assistant.ui.common.GlassCard
import com.xtulaw.assistant.ui.common.GlassCircleIconButton
import com.xtulaw.assistant.ui.common.LiquidGlassSurface
import com.xtulaw.assistant.ui.common.LiquidScrollableFilterBar
import com.xtulaw.assistant.ui.common.LiquidSegmentedTabs
import com.xtulaw.assistant.ui.common.LocalIsTabletSheet
import com.xtulaw.assistant.ui.common.QuickActionCircle
import com.xtulaw.assistant.ui.common.ScrollToTopGlassButton
import com.xtulaw.assistant.ui.common.SoftPillBadge
import com.xtulaw.assistant.ui.common.SystemIntents
import com.xtulaw.assistant.ui.common.adaptiveNavigationBarsPadding
import com.xtulaw.assistant.ui.common.adaptiveStatusBarsPadding
import com.xtulaw.assistant.ui.common.bounceClickable
import com.xtulaw.assistant.ui.theme.MintGreen
import com.xtulaw.assistant.ui.theme.SoftAmber
import com.xtulaw.assistant.ui.theme.SoftCoral
import com.xtulaw.assistant.ui.theme.StatusAmberBgDark
import com.xtulaw.assistant.ui.theme.StatusAmberBgLight
import com.xtulaw.assistant.ui.theme.StatusGreenBgDark
import com.xtulaw.assistant.ui.theme.StatusGreenBgLight
import com.xtulaw.assistant.ui.theme.StatusRedBgDark
import com.xtulaw.assistant.ui.theme.StatusRedBgLight
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch

private enum class CfpChannelMode(val label: String) {
    CFPS("法学征文"),
    PAPERS("每日论文")
}

private enum class CfpSegment(val label: String) {
    ALL("全部"),
    MEETING("会议"),
    JOURNAL("期刊"),
    CONTEST("比赛"),
    MINE("我的")
}

@Composable
fun CfpsScreen(
    cfps: List<CfpWithState>,
    dailyPapers: List<DailyPaperWithState> = emptyList(),
    isSyncing: Boolean,
    lastRefreshSucceeded: Boolean = true,
    isSyncingPapers: Boolean = false,
    lastPapersRefreshSucceeded: Boolean = true,
    hasPkulawApiKey: Boolean = false,
    isBusy: Boolean,
    manualDialogSeed: String?,
    isWideScreen: Boolean,
    onOpenSettings: () -> Unit,
    onRefreshCfps: () -> Unit,
    onRefreshPapers: () -> Unit = {},
    onOpenDetail: (String) -> Unit,
    onOpenPaperDetail: (String) -> Unit = {},
    onTogglePaperBookmark: (String) -> Unit = {},
    onOpenManualDialog: (String) -> Unit,
    onCloseManualDialog: () -> Unit,
    onParseText: (String, (ParsedCfpDraft) -> Unit, (String) -> Unit) -> Unit,
    onParseScreenshot: (Uri, (ParsedCfpDraft) -> Unit, (String) -> Unit) -> Unit,
    onSaveManualCfp: (ParsedCfpDraft) -> Unit
) {
    var channelMode by remember { mutableStateOf(CfpChannelMode.CFPS) }
    var searchQuery by remember { mutableStateOf("") }
    var segment by remember { mutableStateOf(CfpSegment.ALL) }
    var showExpired by remember { mutableStateOf(false) }
    var papersBookmarkedOnly by remember { mutableStateOf(false) }
    var selectedPaperDiscipline by remember { mutableStateOf(PAPER_FILTER_ALL) }

    val hazeState = remember { HazeState() }
    val cfpGridState = rememberLazyGridState()
    val papersGridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    var headerHeightDp by remember { mutableStateOf(198.dp) }

    val activeGridState = if (channelMode == CfpChannelMode.CFPS) cfpGridState else papersGridState
    val isHeaderScrolled by remember(channelMode, cfpGridState, papersGridState) {
        derivedStateOf {
            activeGridState.firstVisibleItemIndex > 0 || activeGridState.firstVisibleItemScrollOffset > 12
        }
    }
    val showScrollToTop by remember(channelMode, cfpGridState, papersGridState) {
        derivedStateOf {
            activeGridState.firstVisibleItemIndex >= 2 ||
                (activeGridState.firstVisibleItemIndex >= 1 && activeGridState.firstVisibleItemScrollOffset > 160)
        }
    }

    LaunchedEffect(searchQuery.isNotBlank()) {
        showExpired = searchQuery.isNotBlank()
    }

    val bookmarkedPapersCount = remember(dailyPapers) { dailyPapers.count { it.isBookmarked } }
    val paperFilterOptions = remember {
        listOf(PAPER_FILTER_ALL, PAPER_FILTER_BOOKMARKED) + LawDisciplineClassifier.STANDARD_DISCIPLINES
    }
    val activePaperFilter = if (papersBookmarkedOnly) PAPER_FILTER_BOOKMARKED else selectedPaperDiscipline
    val filteredPapers = remember(dailyPapers, searchQuery, activePaperFilter) {
        filterDailyPapers(dailyPapers, searchQuery, activePaperFilter)
    }

    val expandedDiscipline = remember(searchQuery) {
        LawFuzzySearch.expandedDisciplineLabel(searchQuery)
    }

    val (activeList, expiredList) = remember(cfps, searchQuery, segment) {
        val hasQuery = searchQuery.isNotBlank()
        val scored = cfps.mapNotNull { item ->
            val segOk = when (segment) {
                CfpSegment.ALL -> true
                CfpSegment.MEETING -> item.cfp.category == "会议"
                CfpSegment.JOURNAL -> item.cfp.category == "期刊"
                CfpSegment.CONTEST -> item.cfp.category == "比赛"
                CfpSegment.MINE -> item.trackStatus != TrackStatus.NONE
            }
            if (!segOk) return@mapNotNull null

            val score = if (!hasQuery) {
                1
            } else {
                LawFuzzySearch.matchScore(
                    searchQuery,
                    item.cfp.title,
                    item.cfp.organizer,
                    item.effectiveDisciplineTags,
                    item.cfp.category,
                    item.cfp.requirements,
                    item.cfp.targetAudience
                )
            }
            if (score <= 0) null else item to score
        }

        val active = mutableListOf<Triple<CfpWithState, Long?, Int>>()
        val expired = mutableListOf<Triple<CfpWithState, Long?, Int>>()
        for ((item, score) in scored) {
            val days = LectureStatusResolver.daysUntilDeadline(item.cfp.deadline)
            if (days != null && days < 0) expired.add(Triple(item, days, score))
            else active.add(Triple(item, days, score))
        }
        if (hasQuery) {
            active.sortWith(compareByDescending<Triple<CfpWithState, Long?, Int>> { it.third }.thenBy { it.second ?: Long.MAX_VALUE })
            expired.sortWith(compareByDescending<Triple<CfpWithState, Long?, Int>> { it.third }.thenByDescending { it.second ?: Long.MIN_VALUE })
        } else {
            active.sortWith(compareBy<Triple<CfpWithState, Long?, Int>> { it.second == null }.thenBy { it.second ?: Long.MAX_VALUE })
            expired.sortByDescending { it.second ?: Long.MIN_VALUE }
        }
        active.map { it.first to it.second } to expired.map { it.first to it.second }
    }

    val horizontalPad = if (isWideScreen) 20.dp else 16.dp
    Box(modifier = Modifier.fillMaxSize()) {
        // 全出血内容层（左右弹簧切换：法学征文 | 每日论文，在顶部渐进模糊玻璃下滚动）
        AnimatedContent(
            targetState = channelMode,
            transitionSpec = {
                val forward = targetState.ordinal > initialState.ordinal
                val slideSpring = spring<IntOffset>(dampingRatio = 0.86f, stiffness = 380f)
                val enter = slideInHorizontally(
                    animationSpec = slideSpring,
                    initialOffsetX = { if (forward) (it * 0.25f).toInt() else -(it * 0.25f).toInt() }
                ) + fadeIn(tween(200, easing = FastOutSlowInEasing))
                val exit = slideOutHorizontally(
                    animationSpec = slideSpring,
                    targetOffsetX = { if (forward) -(it * 0.15f).toInt() else (it * 0.15f).toInt() }
                ) + fadeOut(tween(150))
                enter togetherWith exit
            },
            label = "cfpPaperChannelTransition",
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(state = hazeState)
        ) { activeMode ->
            if (activeMode == CfpChannelMode.PAPERS) {
                DailyPapersListPane(
                    filtered = filteredPapers,
                    searchQuery = searchQuery,
                    activeFilter = activePaperFilter,
                    isSyncing = isSyncingPapers,
                    lastRefreshSucceeded = lastPapersRefreshSucceeded,
                    hasPkulawApiKey = hasPkulawApiKey,
                    isWideScreen = isWideScreen,
                    gridState = papersGridState,
                    topContentPadding = headerHeightDp + 2.dp,
                    indicatorTopOffset = (headerHeightDp - 4.dp).coerceAtLeast(0.dp),
                    onRefresh = onRefreshPapers,
                    onOpenDetail = onOpenPaperDetail,
                    onToggleBookmark = onTogglePaperBookmark,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                BiliPaiPullToRefreshBox(
                    isRefreshing = isSyncing,
                    lastRefreshSucceeded = lastRefreshSucceeded,
                    onRefresh = onRefreshCfps,
                    pullingText = "下拉检索征文",
                    releaseText = "松手立即检索",
                    refreshingText = "正在检索最新征文…",
                    completedText = "已更新最新征文",
                    indicatorTopOffset = (headerHeightDp - 4.dp).coerceAtLeast(0.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (activeList.isEmpty() && expiredList.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(top = headerHeightDp)
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (segment == CfpSegment.MINE) "还没有追踪任何征文" else "暂时没有匹配的征文",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "下拉页面可立即检索最新征文，或点右上角 + 号粘贴微信推文/传截图录入",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            state = cfpGridState,
                            columns = if (isWideScreen) GridCells.Adaptive(minSize = 250.dp) else GridCells.Fixed(1),
                            contentPadding = PaddingValues(
                                start = horizontalPad,
                                end = horizontalPad,
                                top = headerHeightDp + 4.dp,
                                bottom = if (isWideScreen) 28.dp else 112.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(if (isWideScreen) 14.dp else 12.dp),
                            verticalArrangement = Arrangement.spacedBy(if (isWideScreen) 14.dp else 12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(activeList, key = { it.first.cfp.id }) { (item, daysLeft) ->
                                CleanCfpCard(
                                    item = item,
                                    daysLeft = daysLeft,
                                    compactGrid = isWideScreen,
                                    onClick = { onOpenDetail(item.cfp.id) },
                                    modifier = Modifier.animateItem()
                                )
                            }

                            if (expiredList.isNotEmpty()) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .bounceClickable { showExpired = !showExpired }
                                            .padding(vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = "已截稿（${expiredList.size}）",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Icon(
                                            imageVector = if (showExpired) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                if (showExpired) {
                                    items(expiredList, key = { "exp_${it.first.cfp.id}" }) { (item, daysLeft) ->
                                        CleanCfpCard(
                                            item = item,
                                            daysLeft = daysLeft,
                                            compactGrid = isWideScreen,
                                            onClick = { onOpenDetail(item.cfp.id) },
                                            modifier = Modifier.animateItem()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 顶部悬浮液态渐进模糊标签栏（搜索胶囊 + 法学征文/每日论文切换 + 二级筛选轨）
        FloatingBlurredTopHeader(
            hazeState = hazeState,
            isScrolled = isHeaderScrolled,
            onHeightMeasured = { headerHeightDp = it },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (isWideScreen) 12.dp else 10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPad, vertical = if (isWideScreen) 12.dp else 10.dp)
            ) {
                if (isWideScreen) {
                    Text(
                        text = if (channelMode == CfpChannelMode.CFPS) "法学征文" else "每日论文",
                        style = MaterialTheme.typography.headlineSmall.copy(fontSize = 21.sp),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1
                    )
                } else {
                    GlassCircleIconButton(
                        icon = Icons.Outlined.Settings,
                        contentDescription = "设置",
                        onClick = onOpenSettings,
                        size = 40.dp
                    )
                }

                LiquidGlassSurface(
                    shape = CircleShape,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = if (channelMode == CfpChannelMode.CFPS) {
                                        "搜征文、期刊或学科（如民商法）…"
                                    } else {
                                        "搜论文篇名、作者、期刊或学科…"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "清空",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(18.dp)
                                    .bounceClickable { searchQuery = "" }
                            )
                        }
                    }
                }

                if (channelMode == CfpChannelMode.CFPS) {
                    if (isWideScreen) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .height(42.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .bounceClickable(pressedScale = 0.92f, haptic = true) { onOpenManualDialog("") }
                                .padding(horizontal = 14.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "录入征文", tint = Color.White, modifier = Modifier.size(17.dp))
                            Text(
                                text = "录入征文",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1
                            )
                        }
                    } else {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .bounceClickable(pressedScale = 0.88f, haptic = true) { onOpenManualDialog("") }
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "添加征文", tint = Color.White, modifier = Modifier.size(21.dp))
                        }
                    }
                } else {
                    LiquidGlassSurface(
                        shape = CircleShape,
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .height(42.dp)
                            .bounceClickable(pressedScale = 0.92f, haptic = true) {
                                papersBookmarkedOnly = !papersBookmarkedOnly
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = if (papersBookmarkedOnly || bookmarkedPapersCount > 0) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                contentDescription = "已收藏论文",
                                tint = if (papersBookmarkedOnly || bookmarkedPapersCount > 0) SoftAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (bookmarkedPapersCount > 0) "收藏 $bookmarkedPapersCount" else "已收藏",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (papersBookmarkedOnly) SoftAmber else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            if (isWideScreen) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPad, vertical = 4.dp)
                ) {
                    LiquidSegmentedTabs(
                        items = CfpChannelMode.entries,
                        selected = channelMode,
                        labelOf = { mode ->
                            when (mode) {
                                CfpChannelMode.CFPS -> "法学征文 · ${activeList.size}"
                                CfpChannelMode.PAPERS -> "每日论文 · ${dailyPapers.size}"
                            }
                        },
                        onSelect = { channelMode = it },
                        tabMinWidth = 122.dp
                    )
                    Text(
                        text = if (channelMode == CfpChannelMode.CFPS) {
                            "征稿中 ${activeList.size} 项"
                        } else if (hasPkulawApiKey) {
                            "北大法宝 API · 下拉即时刷新"
                        } else {
                            "74本核心刊 · 每日定时推送"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    LiquidSegmentedTabs(
                        items = CfpChannelMode.entries,
                        selected = channelMode,
                        labelOf = { mode ->
                            when (mode) {
                                CfpChannelMode.CFPS -> "法学征文"
                                CfpChannelMode.PAPERS -> if (dailyPapers.isNotEmpty()) "每日论文 · ${dailyPapers.size}" else "每日论文"
                            }
                        },
                        onSelect = { channelMode = it },
                        tabMinWidth = 122.dp
                    )
                }
            }

            // 二级筛选轨：法学征文子分类 或 每日论文学科横滑轨道
            if (channelMode == CfpChannelMode.CFPS) {
                Box(
                    contentAlignment = if (isWideScreen) Alignment.CenterStart else Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = horizontalPad, vertical = 4.dp)
                ) {
                    LiquidSegmentedTabs(
                        items = CfpSegment.entries,
                        selected = segment,
                        labelOf = { it.label },
                        onSelect = { segment = it },
                        tabMinWidth = 60.dp
                    )
                }
            } else {
                Box(
                    contentAlignment = if (isWideScreen) Alignment.CenterStart else Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPad, vertical = 5.dp)
                ) {
                    LiquidScrollableFilterBar(
                        items = paperFilterOptions,
                        selected = activePaperFilter,
                        labelOf = { option ->
                            if (option == PAPER_FILTER_BOOKMARKED && bookmarkedPapersCount > 0) {
                                "已收藏 ($bookmarkedPapersCount)"
                            } else {
                                option
                            }
                        },
                        onSelect = { option ->
                            if (option == PAPER_FILTER_BOOKMARKED) {
                                papersBookmarkedOnly = true
                            } else {
                                papersBookmarkedOnly = false
                                selectedPaperDiscipline = option
                            }
                        }
                    )
                }
            }

            if (expandedDiscipline != null && searchQuery.isNotBlank()) {
                val hitText = if (channelMode == CfpChannelMode.CFPS) {
                    "命中 ${activeList.size + expiredList.size} 条"
                } else {
                    "命中 ${filteredPapers.size} 篇"
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPad, vertical = 3.dp)
                ) {
                    SoftPillBadge(
                        text = "已按「$expandedDiscipline」广义学科语义扩展检索 · $hitText",
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        // 底部居中液态玻璃一键上滑回到顶部按钮
        ScrollToTopGlassButton(
            visible = showScrollToTop,
            isWideScreen = isWideScreen,
            onClick = {
                scope.launch {
                    activeGridState.animateScrollToItem(0)
                }
            },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }

    // 极简柔和底部抽屉：微信链接/正文/截图补录征文
    if (manualDialogSeed != null) {
        AddCfpBottomSheet(
            initialSeed = manualDialogSeed,
            isBusy = isBusy,
            onDismiss = onCloseManualDialog,
            onParseText = onParseText,
            onParseScreenshot = onParseScreenshot,
            onSave = onSaveManualCfp
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CleanCfpCard(
    item: CfpWithState,
    daysLeft: Long?,
    compactGrid: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cfp = item.cfp
    val isDark = isSystemInDarkTheme()
    val isExpired = daysLeft != null && daysLeft < 0

    val (dayNum, daySub, accentBg, accentFg) = when {
        daysLeft == null -> Quad("待定", "截稿日", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
        daysLeft < 0 -> Quad("已截稿", "过期", Color(0xFF9CA3AF).copy(alpha = if (isDark) 0.18f else 0.22f), Color(0xFF6B7280))
        daysLeft == 0L -> Quad("今天", "截稿", if (isDark) StatusRedBgDark else StatusRedBgLight, SoftCoral)
        daysLeft <= 7 -> Quad("${daysLeft}天", "即将截稿", if (isDark) StatusRedBgDark else StatusRedBgLight, SoftCoral)
        daysLeft <= 30 -> Quad("${daysLeft}天", "剩余", if (isDark) StatusAmberBgDark else StatusAmberBgLight, SoftAmber)
        else -> Quad("${daysLeft}天", "剩余", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.primary)
    }

    GlassCard(
        cornerRadius = 18.dp,
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .then(if (compactGrid) Modifier.heightIn(min = 130.dp) else Modifier)
            .alpha(if (isExpired) 0.56f else 1f)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compactGrid) 11.dp else 14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center)
                .padding(if (compactGrid) 13.dp else 14.dp)
        ) {
            // 左侧醒目优雅的倒计时块
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .size(width = if (compactGrid) 56.dp else 64.dp, height = if (compactGrid) 64.dp else 68.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accentBg)
            ) {
                Text(
                    text = dayNum,
                    fontSize = if (compactGrid) 15.sp else 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = accentFg,
                    maxLines = 1
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = daySub,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = accentFg.copy(alpha = 0.85f)
                )
            }

            // 右侧极简信息
            Column(
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.weight(1f)
            ) {
                val audienceLabel = cfp.targetAudience.ifBlank { CfpAudienceFilter.UNCONFIRMED }
                val (audBg, audFg) = when {
                    isExpired -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                    audienceLabel == CfpAudienceFilter.GRADUATE || audienceLabel == CfpAudienceFilter.STUDENT ->
                        (if (isDark) StatusGreenBgDark else StatusGreenBgLight) to MintGreen
                    audienceLabel == CfpAudienceFilter.OPEN ->
                        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SoftPillBadge(
                        text = cfp.category,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SoftPillBadge(
                        text = audienceLabel,
                        containerColor = audBg,
                        contentColor = audFg
                    )
                    item.effectiveTagList.firstOrNull()?.let { tag ->
                        Text(
                            text = tag,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                    }
                    if (item.trackStatus != TrackStatus.NONE) {
                        SoftPillBadge(
                            text = TrackStatus.labelOf(item.trackStatus),
                            containerColor = if (isExpired) MaterialTheme.colorScheme.surfaceVariant else (if (isDark) StatusGreenBgDark else StatusGreenBgLight),
                            contentColor = if (isExpired) MaterialTheme.colorScheme.onSurfaceVariant else MintGreen
                        )
                    }
                }

                Text(
                    text = cfp.title,
                    style = if (compactGrid) MaterialTheme.typography.titleSmall.copy(fontSize = 14.5.sp, lineHeight = 20.sp) else MaterialTheme.typography.titleMedium,
                    color = if (isExpired) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    minLines = if (compactGrid) 2 else 1,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = listOfNotNull(
                        cfp.organizer.takeIf { it.isNotBlank() },
                        cfp.deadline?.let { "截止 $it" }
                    ).joinToString(" · ").ifBlank { "点击查看投稿详情" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

/**
 * 沉浸式全屏「征文二级详情页」—— 告别弹框！
 * 渐变倒计时头卡 + 一键切换投稿状态条 + 圆形动作栏 + 投稿要求 + 随手备忘。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CfpDetailPage(
    item: CfpWithState,
    onBack: () -> Unit,
    onUpdateTrack: (String, String) -> Unit,
    onUpdateDisciplineTags: (List<String>) -> Unit,
    onCalendarAdded: () -> Unit,
    onDeleteManual: () -> Unit,
    onToast: (String) -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val cfp = item.cfp
    val isDark = isSystemInDarkTheme()
    val daysLeft = LectureStatusResolver.daysUntilDeadline(cfp.deadline)
    var note by remember(item.cfp.id, item.personalNote) { mutableStateOf(item.personalNote) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showEditDiscipline by remember { mutableStateOf(false) }

    val themePrimary = MaterialTheme.colorScheme.primary
    val heroGradient = when {
        daysLeft != null && daysLeft in 0..7 -> Brush.linearGradient(listOf(Color(0xFFFF5E57), Color(0xFFFF8A65)))
        daysLeft != null && daysLeft in 8..30 -> Brush.linearGradient(listOf(Color(0xFFF59E0B), Color(0xFFFBBF24)))
        else -> Brush.linearGradient(
            listOf(themePrimary, androidx.compose.ui.graphics.lerp(themePrimary, Color.White, 0.22f))
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .adaptiveStatusBarsPadding(sheetTopPadding = 8.dp)
            .adaptiveNavigationBarsPadding(sheetBottomPadding = 8.dp)
    ) {
        // 顶栏
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            GlassCircleIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "返回",
                onClick = onBack
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = "${cfp.category}征文",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            if (cfp.isManualWechat) {
                GlassCircleIconButton(
                    icon = Icons.Default.Delete,
                    contentDescription = "删除",
                    tint = SoftCoral,
                    onClick = { confirmDelete = true }
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. 倒计时视觉头卡
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(heroGradient)
                    .padding(20.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val detailAudience = cfp.targetAudience.ifBlank { CfpAudienceFilter.UNCONFIRMED }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SoftPillBadge(
                            text = cfp.category,
                            containerColor = Color.White.copy(alpha = 0.24f),
                            contentColor = Color.White
                        )
                        SoftPillBadge(
                            text = detailAudience,
                            containerColor = Color.White.copy(alpha = 0.28f),
                            contentColor = Color.White
                        )
                        item.effectiveTagList.take(3).forEach { tag ->
                            SoftPillBadge(
                                text = tag,
                                containerColor = Color.White.copy(alpha = 0.18f),
                                contentColor = Color.White
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.22f))
                                .bounceClickable(haptic = true) { showEditDiscipline = true }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = "修改学科", tint = Color.White, modifier = Modifier.size(12.dp))
                            Text("改学科", style = MaterialTheme.typography.labelSmall, color = Color.White)
                        }
                    }
                    Text(
                        text = cfp.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = when {
                                daysLeft == null -> "截稿日期未注明"
                                daysLeft < 0 -> "已截稿 ${-daysLeft} 天"
                                daysLeft == 0L -> "今天截稿"
                                else -> "距截稿还有 $daysLeft 天"
                            },
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White
                        )
                        if (!cfp.deadline.isNullOrBlank()) {
                            Text(
                                text = cfp.deadline,
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                        }
                    }
                }
            }

            // 2. 一键切换投稿状态（点一下即保存，零负担）
            GlassCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("我的进度", style = MaterialTheme.typography.titleSmall)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val stages = listOf(
                            TrackStatus.WATCHING to "关注",
                            TrackStatus.DRAFTING to "拟写",
                            TrackStatus.SUBMITTED to "已投",
                            TrackStatus.ACCEPTED to "录用"
                        )
                        stages.forEach { (code, label) ->
                            val selected = item.trackStatus == code
                            val bg by animateColorAsState(
                                targetValue = when {
                                    selected -> MaterialTheme.colorScheme.primary
                                    isDark -> Color(0xFF202430)
                                    else -> Color(0xFFF0F2F7)
                                },
                                animationSpec = tween(200),
                                label = "stageBg"
                            )
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                                    .background(bg)
                                    .bounceClickable(pressedScale = 0.93f, haptic = true) {
                                        val next = if (selected) TrackStatus.NONE else code
                                        onUpdateTrack(next, note)
                                    }
                                    .padding(vertical = 10.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // 3. BiliPai 风格圆形快捷动作栏（平板宽浮窗内限宽居中，比例协调）
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 420.dp)
                ) {
                    if (cfp.email.isNotBlank()) {
                        QuickActionCircle(
                            icon = Icons.Default.Email,
                            label = "复制邮箱",
                            active = true,
                            onClick = {
                                SystemIntents.copyToClipboard(context, "投稿邮箱", cfp.email)
                                onToast("已复制：${cfp.email}")
                            }
                        )
                    }
                    QuickActionCircle(
                        icon = Icons.Default.CalendarMonth,
                        label = if (item.calendarAdded) "已加日历" else "日历提醒",
                        active = item.calendarAdded,
                        accentColor = MintGreen,
                        onClick = {
                            if (SystemIntents.addCfpDeadlineToCalendar(context, cfp)) {
                                onCalendarAdded()
                            } else {
                                onToast("未检测到系统日历")
                            }
                        }
                    )
                    if (cfp.sourceUrl.isNotBlank()) {
                        QuickActionCircle(
                            icon = Icons.Default.OpenInBrowser,
                            label = "查看原文",
                            onClick = { SystemIntents.openUrl(context, cfp.sourceUrl) }
                        )
                    }
                }
            }

            // 4. 投稿信息卡片
            GlassCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val detailAudienceLabel = cfp.targetAudience.ifBlank { CfpAudienceFilter.UNCONFIRMED }
                    val (detailAudBg, detailAudFg) = when (detailAudienceLabel) {
                        CfpAudienceFilter.GRADUATE, CfpAudienceFilter.STUDENT ->
                            (if (isDark) StatusGreenBgDark else StatusGreenBgLight) to MintGreen
                        CfpAudienceFilter.OPEN ->
                            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("参与对象", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        SoftPillBadge(
                            text = detailAudienceLabel,
                            containerColor = detailAudBg,
                            contentColor = detailAudFg
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("学科方向", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState())
                        ) {
                            item.effectiveTagList.ifEmpty { listOf("法学综合") }.forEach { tag ->
                                SoftPillBadge(
                                    text = tag,
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .bounceClickable(haptic = true) { showEditDiscipline = true }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = "修改学科", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(13.dp))
                            Text("修改", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (cfp.organizer.isNotBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("主办单位", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(cfp.organizer, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    if (cfp.email.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("投稿邮箱", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(cfp.email, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
                            }
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "复制",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(20.dp)
                                    .bounceClickable(haptic = true) {
                                        SystemIntents.copyToClipboard(context, "投稿邮箱", cfp.email)
                                        onToast("已复制投稿邮箱")
                                    }
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("投稿要求与方向", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = cfp.requirements.ifBlank { "请点击上方「查看原文」了解详细格式与字数要求。" },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            // 5. 随手选题备忘
            GlassCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("我的选题备忘", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        if (note != item.personalNote) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                                    .bounceClickable(haptic = true) {
                                        val st = if (item.trackStatus == TrackStatus.NONE) TrackStatus.WATCHING else item.trackStatus
                                        onUpdateTrack(st, note)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Check, null, Modifier.size(14.dp), tint = Color.White)
                                    Spacer(Modifier.width(4.dp))
                                    Text("保存", style = MaterialTheme.typography.labelSmall, color = Color.White)
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        placeholder = { Text("随手记下你的拟写题目、写作进度或参考思路…", style = MaterialTheme.typography.bodySmall) },
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (showEditDiscipline) {
        EditDisciplineBottomSheet(
            initialTags = item.effectiveTagList,
            onDismiss = { showEditDiscipline = false },
            onSave = { tags ->
                showEditDiscipline = false
                onUpdateDisciplineTags(tags)
            }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除这条手动录入的征文？") },
            text = { Text("删除后将同时移除本地备忘与倒计时追踪。") },
            confirmButton = {
                Button(onClick = {
                    confirmDelete = false
                    onDeleteManual()
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("取消") }
            }
        )
    }
}

/**
 * 小白零门槛底部抽屉：粘贴微信文章或选长图截图一键录入征文
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddCfpBottomSheet(
    initialSeed: String,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onParseText: (String, (ParsedCfpDraft) -> Unit, (String) -> Unit) -> Unit,
    onParseScreenshot: (Uri, (ParsedCfpDraft) -> Unit, (String) -> Unit) -> Unit,
    onSave: (ParsedCfpDraft) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var rawInput by remember(initialSeed) { mutableStateOf(initialSeed) }
    var draft by remember(initialSeed) { mutableStateOf(ParsedCfpDraft()) }
    var showMoreFields by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var tipText by remember { mutableStateOf("粘贴微信征文文字/链接，或直接传截图（无需配 API 也能免费离线识图自动填表）。") }
    var tipIsError by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            tipIsError = false
            tipText = "正在识别截图文字并提取征文信息，请稍候…"
            onParseScreenshot(
                uri,
                { parsed ->
                    draft = parsed
                    tipIsError = false
                    tipText = parsed.parseMethodNote.ifBlank { "✓ 已从截图自动提取，请确认标题和截稿日期" }
                },
                { err ->
                    tipIsError = true
                    tipText = "✗ $err"
                }
            )
        }
    }

    LaunchedEffect(initialSeed) {
        if (initialSeed.isNotBlank()) {
            tipIsError = false
            tipText = "正在自动解析粘贴的征文内容…"
            onParseText(
                initialSeed,
                { parsed ->
                    draft = parsed
                    tipIsError = false
                    tipText = parsed.parseMethodNote.ifBlank { "已自动整理好关键信息，核对无误点保存即可" }
                },
                { err ->
                    tipIsError = true
                    tipText = "✗ $err"
                }
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("添加一条法学征文", style = MaterialTheme.typography.titleLarge)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (tipIsError) SoftCoral.copy(alpha = 0.12f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                    )
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                Text(
                    text = tipText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (tipIsError) SoftCoral else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 三个小白友好快捷按钮
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        val clip = SystemIntents.readClipboardText(context)
                        if (clip.isNotBlank()) {
                            rawInput = clip
                            tipIsError = false
                            tipText = "正在解析剪贴板内容…"
                            onParseText(
                                clip,
                                { parsed ->
                                    draft = parsed
                                    tipIsError = false
                                    tipText = parsed.parseMethodNote.ifBlank { "已从剪贴板提取完成" }
                                },
                                { err ->
                                    tipIsError = true
                                    tipText = "✗ $err"
                                }
                            )
                        } else {
                            tipIsError = true
                            tipText = "剪贴板里暂时没有文字，请先到微信复制征文链接或正文"
                        }
                    },
                    enabled = !isBusy,
                    shape = CircleShape,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.ContentPaste, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("贴剪贴板", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    enabled = !isBusy,
                    shape = CircleShape,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.ImageSearch, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("传截图", maxLines = 1)
                }
                Button(
                    onClick = {
                        if (rawInput.isNotBlank()) {
                            tipIsError = false
                            tipText = "正在智能提取中…"
                            onParseText(
                                rawInput,
                                { parsed ->
                                    draft = parsed
                                    tipIsError = false
                                    tipText = parsed.parseMethodNote.ifBlank { "已智能提取完成" }
                                },
                                { err ->
                                    tipIsError = true
                                    tipText = "✗ $err"
                                }
                            )
                        }
                    },
                    enabled = !isBusy && rawInput.isNotBlank(),
                    shape = CircleShape,
                    modifier = Modifier.weight(1f)
                ) {
                    if (isBusy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                    else Icon(Icons.Default.AutoAwesome, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("自动识别", maxLines = 1)
                }
            }

            OutlinedTextField(
                value = rawInput,
                onValueChange = { rawInput = it },
                placeholder = { Text("把微信征文链接或正文贴到这里…") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            OutlinedTextField(
                value = draft.title,
                onValueChange = { draft = draft.copy(title = it) },
                label = { Text("征文名称") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = draft.deadline,
                    onValueChange = { draft = draft.copy(deadline = it) },
                    label = { Text("截稿日期") },
                    placeholder = { Text("2027-04-30") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = draft.email,
                    onValueChange = { draft = draft.copy(email = it) },
                    label = { Text("投稿邮箱（选填）") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
            }

            LiquidSegmentedTabs(
                items = listOf("会议", "期刊", "比赛"),
                selected = if (draft.category in listOf("会议", "期刊", "比赛")) draft.category else "会议",
                labelOf = { it },
                onSelect = { draft = draft.copy(category = it) }
            )

            // 学科方向直选条（自动识别后可直接一键点选纠正，最多 3 个）
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val selectedTags = LawDisciplineClassifier.parseTagList(draft.disciplineTags)
                Text(
                    text = "学科方向（可多选，最多 3 个 · 当前：${selectedTags.ifEmpty { listOf("法学综合") }.joinToString(" / ")}）",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    LawDisciplineClassifier.STANDARD_DISCIPLINES.forEach { tag ->
                        val active = tag in selectedTags
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (active) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .bounceClickable(pressedScale = 0.92f, haptic = true) {
                                    val next = toggleDisciplineSelection(selectedTags, tag)
                                    draft = draft.copy(disciplineTags = next.joinToString(","))
                                }
                                .padding(horizontal = 11.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = tag,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            TextButton(onClick = { showMoreFields = !showMoreFields }) {
                Text(if (showMoreFields) "收起更多信息" else "补充主办方、标签或链接（选填）")
                Icon(if (showMoreFields) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
            }

            if (showMoreFields) {
                OutlinedTextField(
                    value = draft.organizer,
                    onValueChange = { draft = draft.copy(organizer = it) },
                    label = { Text("主办单位") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = draft.disciplineTags,
                    onValueChange = { draft = draft.copy(disciplineTags = it) },
                    label = { Text("学科方向") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = draft.requirements,
                    onValueChange = { draft = draft.copy(requirements = it) },
                    label = { Text("字数与格式说明") },
                    minLines = 2,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = draft.sourceUrl,
                    onValueChange = { draft = draft.copy(sourceUrl = it) },
                    label = { Text("原文网址") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Button(
                onClick = {
                    if (saving) return@Button
                    saving = true
                    onSave(draft)
                },
                enabled = draft.title.isNotBlank() && !isBusy && !saving,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(if (saving) "正在保存…" else "保存到我的征文", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

private fun toggleDisciplineSelection(current: List<String>, clicked: String): List<String> {
    if (clicked == "法学综合") return listOf("法学综合")
    val withoutGeneral = current.filter { it != "法学综合" }.toMutableList()
    if (clicked in withoutGeneral) {
        withoutGeneral.remove(clicked)
    } else if (withoutGeneral.size < 3) {
        withoutGeneral.add(clicked)
    } else {
        withoutGeneral.removeAt(0)
        withoutGeneral.add(clicked)
    }
    return withoutGeneral.ifEmpty { listOf("法学综合") }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun EditDisciplineBottomSheet(
    initialTags: List<String>,
    onDismiss: () -> Unit,
    onSave: (List<String>) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selected by remember(initialTags) {
        mutableStateOf(initialTags.filter { it.isNotBlank() }.ifEmpty { listOf("法学综合") })
    }
    var customInput by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("修改征文学科方向", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "最多选择 3 个标签，保存后永久生效，云端同步刷新不会覆盖你的修改。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                LawDisciplineClassifier.STANDARD_DISCIPLINES.forEach { tag ->
                    val active = tag in selected
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (active) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant
                            )
                            .bounceClickable(pressedScale = 0.92f, haptic = true) {
                                selected = toggleDisciplineSelection(selected, tag)
                            }
                            .padding(horizontal = 13.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = tag,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            OutlinedTextField(
                value = customInput,
                onValueChange = { customInput = it },
                label = { Text("补充自定义细分学科（选填，如 财税法）") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                ) {
                    Text("取消")
                }
                Button(
                    onClick = {
                        val customList = LawDisciplineClassifier.parseTagList(customInput)
                        val merged = if (customList.isNotEmpty()) {
                            (selected.filter { it != "法学综合" } + customList).distinct().take(3)
                        } else {
                            selected
                        }
                        onSave(merged.ifEmpty { listOf("法学综合") })
                    },
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1.4f)
                        .height(46.dp)
                ) {
                    Icon(Icons.Default.Check, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("保存学科标签")
                }
            }
        }
    }
}
