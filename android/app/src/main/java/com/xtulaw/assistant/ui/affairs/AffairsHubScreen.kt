package com.xtulaw.assistant.ui.affairs

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.xtulaw.assistant.data.local.NoticeWithState
import com.xtulaw.assistant.data.local.RuleWithState
import com.xtulaw.assistant.domain.LawFuzzySearch
import com.xtulaw.assistant.ui.common.BiliPaiPullToRefreshBox
import com.xtulaw.assistant.ui.common.FloatingBlurredTopHeader
import com.xtulaw.assistant.ui.common.GlassCircleIconButton
import com.xtulaw.assistant.ui.common.LiquidGlassSurface
import com.xtulaw.assistant.ui.common.LiquidScrollableFilterBar
import com.xtulaw.assistant.ui.common.LiquidSegmentedTabs
import com.xtulaw.assistant.ui.common.ScrollToTopGlassButton
import com.xtulaw.assistant.ui.common.SoftPillBadge
import com.xtulaw.assistant.ui.common.bounceClickable
import com.xtulaw.assistant.ui.theme.SoftAmber
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch

private enum class AffairsSegment(val label: String) {
    NOTICES("通知公告"),
    RULES("规章制度")
}

/**
 * 一级「院务」页（与「征文」页完全一致的左右分段液态玻璃滑块布局）：
 * - 顶栏：左侧设置按钮 + 中间统一模糊搜索框（同时检索通知公告与规章制度）+ 右侧上下文快捷胶囊（通知页「全部已读」/ 制度页「已收藏」切换）；
 * - 居中左右分段胶囊：「通知公告」|「规章制度」（搜索时自动显示双栏命中数量，点击丝滑横滑切换）；
 * - 左侧「通知公告」：支持分类筛选（全部 / 未读 / 招生 / 公示 / 学术征稿 / 活动 / 奖助）与下拉同步；
 * - 右侧「规章制度」：全量离线可查，支持分类筛选（全部 / 已收藏 / 本科生 / 硕士 / 博士 / 学位与培养）与星标收藏置顶。
 */
@Composable
fun AffairsHubScreen(
    notices: List<NoticeWithState>,
    rules: List<RuleWithState>,
    isSyncing: Boolean,
    lastRefreshSucceeded: Boolean = true,
    isWideScreen: Boolean,
    onOpenSettings: () -> Unit,
    onRefresh: (Boolean) -> Unit,
    onMarkAllNoticesRead: () -> Unit,
    onToggleNoticeBookmarked: (String) -> Unit,
    onToggleNoticePinned: (String) -> Unit,
    onToggleRuleBookmarked: (String) -> Unit,
    onToggleRulePinned: (String) -> Unit,
    onOpenNotice: (String) -> Unit,
    onOpenRule: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var segment by remember { mutableStateOf(AffairsSegment.NOTICES) }
    var noticeFilter by remember { mutableStateOf(NoticeFilter.ALL) }
    var ruleFilter by remember { mutableStateOf(RuleFilter.ALL) }

    val hasQuery = searchQuery.isNotBlank()
    val expandedDiscipline = remember(searchQuery) {
        LawFuzzySearch.expandedDisciplineLabel(searchQuery)
    }

    val unreadCount = remember(notices) { notices.count { !it.isRead } }
    val bookmarkedRulesCount = remember(rules) { rules.count { it.isBookmarked } }

    // 统一模糊检索（同时计算通知公告与规章制度的命中集合，便于在左右分段胶囊上直接显示命中数）
    val filteredNotices = remember(notices, searchQuery, noticeFilter) {
        notices.mapNotNull { item ->
            val catOk = when (noticeFilter) {
                NoticeFilter.ALL -> true
                NoticeFilter.UNREAD -> !item.isRead
                NoticeFilter.ADMISSION -> item.notice.tagList.contains("招生")
                NoticeFilter.PUBLICITY -> item.notice.tagList.contains("公示")
                NoticeFilter.ACADEMIC -> item.notice.tagList.contains("学术征稿")
                NoticeFilter.ACTIVITY -> item.notice.tagList.contains("活动")
                NoticeFilter.AID -> item.notice.tagList.contains("奖助")
            }
            if (!catOk) return@mapNotNull null

            val score = if (!hasQuery) {
                1
            } else {
                val attText = item.notice.attachmentList.joinToString(" ") { it.name }
                LawFuzzySearch.matchScore(searchQuery, item.notice.title, item.notice.tags, item.notice.summary, attText)
            }
            if (score <= 0) null else item to score
        }.sortedWith(
            if (hasQuery) {
                compareByDescending<Pair<NoticeWithState, Int>> { it.second }
                    .thenByDescending { it.first.isUserPinned }
                    .thenByDescending { it.first.notice.publishDate }
            } else {
                compareByDescending<Pair<NoticeWithState, Int>> { it.first.isUserPinned }
                    .thenByDescending { it.first.notice.publishDate }
                    .thenByDescending { it.first.notice.id }
            }
        ).map { it.first }
    }

    val filteredRules = remember(rules, searchQuery, ruleFilter) {
        rules.mapNotNull { item ->
            val rule = item.rule
            val catOk = when (ruleFilter) {
                RuleFilter.ALL -> true
                RuleFilter.BOOKMARKED -> item.isBookmarked
                RuleFilter.UNDERGRAD -> rule.tagList.contains("本科生")
                RuleFilter.MASTER -> rule.tagList.contains("硕士")
                RuleFilter.PHD -> rule.tagList.contains("博士")
                RuleFilter.DEGREE_TRAINING ->
                    rule.tagList.any { it in DEGREE_TRAINING_TAGS } || DEGREE_TRAINING_RE.containsMatchIn(rule.title)
            }
            if (!catOk) return@mapNotNull null

            val score = if (!hasQuery) {
                1
            } else {
                val attText = rule.attachmentList.joinToString(" ") { it.name }
                LawFuzzySearch.matchScore(searchQuery, rule.title, rule.tags, rule.summary, attText)
            }
            if (score <= 0) null else item to score
        }.sortedWith(
            if (hasQuery) {
                compareByDescending<Pair<RuleWithState, Int>> { it.second }
                    .thenByDescending { it.first.isUserPinned }
                    .thenByDescending { it.first.rule.publishDate }
            } else {
                compareByDescending<Pair<RuleWithState, Int>> { it.first.isUserPinned }
                    .thenByDescending { it.first.rule.publishDate }
                    .thenByDescending { it.first.rule.id }
            }
        ).map { it.first }
    }

    val hazeState = remember { HazeState() }
    val noticesGridState = rememberLazyGridState()
    val rulesGridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    var headerHeightDp by remember { mutableStateOf(196.dp) }
    val horizontalPad = if (isWideScreen) 20.dp else 16.dp

    val isHeaderScrolled by remember(segment, noticesGridState, rulesGridState) {
        derivedStateOf {
            val st = if (segment == AffairsSegment.NOTICES) noticesGridState else rulesGridState
            st.firstVisibleItemIndex > 0 || st.firstVisibleItemScrollOffset > 12
        }
    }
    val showScrollToTop by remember(segment, noticesGridState, rulesGridState, filteredNotices.isEmpty(), filteredRules.isEmpty()) {
        derivedStateOf {
            val isNotEmpty = if (segment == AffairsSegment.NOTICES) filteredNotices.isNotEmpty() else filteredRules.isNotEmpty()
            val st = if (segment == AffairsSegment.NOTICES) noticesGridState else rulesGridState
            isNotEmpty && (st.firstVisibleItemIndex >= 2 || (st.firstVisibleItemIndex >= 1 && st.firstVisibleItemScrollOffset > 160))
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 底层全屏左右分段内容区：列表直接从顶部渐进毛玻璃栏背后滑过，零截断线
        AnimatedContent(
            targetState = segment,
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
            label = "affairsSegmentTransition",
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(state = hazeState)
        ) { activeSegment ->
            val bottomPad = if (isWideScreen) 32.dp else 112.dp
            when (activeSegment) {
                AffairsSegment.NOTICES -> BiliPaiPullToRefreshBox(
                    isRefreshing = isSyncing,
                    lastRefreshSucceeded = lastRefreshSucceeded,
                    onRefresh = { onRefresh(true) },
                    pullingText = "下拉同步通知",
                    releaseText = "松手立即同步",
                    refreshingText = "正在同步官网通知…",
                    completedText = "已同步最新通知",
                    indicatorTopOffset = (headerHeightDp - 4.dp).coerceAtLeast(0.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (filteredNotices.isEmpty()) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(top = headerHeightDp + 12.dp, bottom = bottomPad, start = 32.dp, end = 32.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = when {
                                        hasQuery -> "通知公告中未匹配到“$searchQuery”"
                                        noticeFilter == NoticeFilter.UNREAD -> "太棒了，所有通知都已读完"
                                        else -> "该分类暂无通知公告"
                                    },
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = if (hasQuery && filteredRules.isNotEmpty()) {
                                        "右侧「规章制度」命中 ${filteredRules.size} 篇，点上方标签切换查看"
                                    } else {
                                        "下拉页面即可同步湘潭大学法学学部最新通知"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            state = noticesGridState,
                            columns = if (isWideScreen) GridCells.Adaptive(minSize = 255.dp) else GridCells.Fixed(1),
                            contentPadding = PaddingValues(
                                start = horizontalPad,
                                end = horizontalPad,
                                top = headerHeightDp + 2.dp,
                                bottom = bottomPad
                            ),
                            horizontalArrangement = Arrangement.spacedBy(if (isWideScreen) 14.dp else 12.dp),
                            verticalArrangement = Arrangement.spacedBy(if (isWideScreen) 14.dp else 10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(filteredNotices, key = { it.notice.id }) { item ->
                                NoticeFullCard(
                                    item = item,
                                    uniformGrid = isWideScreen,
                                    onClick = { onOpenNotice(item.notice.id) },
                                    onToggleBookmark = { onToggleNoticeBookmarked(item.notice.id) },
                                    onTogglePin = { onToggleNoticePinned(item.notice.id) },
                                    modifier = Modifier.animateItem()
                                )
                            }
                        }
                    }
                }

                AffairsSegment.RULES -> BiliPaiPullToRefreshBox(
                    isRefreshing = isSyncing,
                    lastRefreshSucceeded = lastRefreshSucceeded,
                    onRefresh = { onRefresh(true) },
                    pullingText = "下拉同步规章",
                    releaseText = "松手立即同步",
                    refreshingText = "正在同步官网规章制度…",
                    completedText = "已同步最新规章制度",
                    indicatorTopOffset = (headerHeightDp - 4.dp).coerceAtLeast(0.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (filteredRules.isEmpty()) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(top = headerHeightDp + 12.dp, bottom = bottomPad, start = 32.dp, end = 32.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = when {
                                        hasQuery -> "规章制度中未匹配到“$searchQuery”"
                                        ruleFilter == RuleFilter.BOOKMARKED -> "还没有星标收藏的规章制度"
                                        else -> "该分类暂无规章制度"
                                    },
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = when {
                                        hasQuery && filteredNotices.isNotEmpty() ->
                                            "左侧「通知公告」命中 ${filteredNotices.size} 条，点上方标签切换查看"
                                        ruleFilter == RuleFilter.BOOKMARKED ->
                                            "点制度卡片右上角的星星，即可将常用细则星标置顶"
                                        else -> "全量规章制度已离线内置，可随时搜索查看与下载附件"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            state = rulesGridState,
                            columns = if (isWideScreen) GridCells.Adaptive(minSize = 255.dp) else GridCells.Fixed(1),
                            contentPadding = PaddingValues(
                                start = horizontalPad,
                                end = horizontalPad,
                                top = headerHeightDp + 2.dp,
                                bottom = bottomPad
                            ),
                            horizontalArrangement = Arrangement.spacedBy(if (isWideScreen) 14.dp else 12.dp),
                            verticalArrangement = Arrangement.spacedBy(if (isWideScreen) 14.dp else 10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(filteredRules, key = { it.rule.id }) { item ->
                                RuleFullCard(
                                    item = item,
                                    uniformGrid = isWideScreen,
                                    onClick = { onOpenRule(item.rule.id) },
                                    onToggleBookmark = { onToggleRuleBookmarked(item.rule.id) },
                                    onTogglePin = { onToggleRulePinned(item.rule.id) },
                                    modifier = Modifier.animateItem()
                                )
                            }
                        }
                    }
                }
            }
        }

        // 顶部悬浮渐进式毛玻璃模糊栏（搜索胶囊 + 通知/制度分段 + 分类筛选轨道）
        FloatingBlurredTopHeader(
            hazeState = hazeState,
            isScrolled = isHeaderScrolled,
            onHeightMeasured = { headerHeightDp = it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .zIndex(4f)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (isWideScreen) 12.dp else 8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPad, vertical = if (isWideScreen) 12.dp else 10.dp)
            ) {
                if (isWideScreen) {
                    Text(
                        text = if (segment == AffairsSegment.NOTICES) "院务公告" else "规章制度",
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
                            .padding(horizontal = 12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(7.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "搜通知公告或规章制度…",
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

                if (segment == AffairsSegment.NOTICES) {
                    LiquidGlassSurface(
                        shape = CircleShape,
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .height(42.dp)
                            .bounceClickable(
                                enabled = unreadCount > 0,
                                pressedScale = 0.92f,
                                haptic = true,
                                onClick = onMarkAllNoticesRead
                            )
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(horizontal = 11.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.DoneAll,
                                contentDescription = "全部标为已读",
                                tint = if (unreadCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "全部已读",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (unreadCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                } else {
                    val starOnly = ruleFilter == RuleFilter.BOOKMARKED
                    LiquidGlassSurface(
                        shape = CircleShape,
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .height(42.dp)
                            .bounceClickable(pressedScale = 0.92f, haptic = true) {
                                ruleFilter = if (starOnly) RuleFilter.ALL else RuleFilter.BOOKMARKED
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(horizontal = 11.dp)
                        ) {
                            Icon(
                                imageVector = if (starOnly || bookmarkedRulesCount > 0) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                contentDescription = "星标制度",
                                tint = if (starOnly || bookmarkedRulesCount > 0) SoftAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (bookmarkedRulesCount > 0) "星标 $bookmarkedRulesCount" else "共 ${rules.size} 篇",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (starOnly) SoftAmber else MaterialTheme.colorScheme.onSurface,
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
                        items = AffairsSegment.entries,
                        selected = segment,
                        labelOf = { seg ->
                            when (seg) {
                                AffairsSegment.NOTICES -> when {
                                    hasQuery -> "通知公告 (${filteredNotices.size})"
                                    unreadCount > 0 -> "通知公告 · $unreadCount"
                                    else -> "通知公告"
                                }

                                AffairsSegment.RULES -> when {
                                    hasQuery -> "规章制度 (${filteredRules.size})"
                                    else -> "规章制度 · ${rules.size}"
                                }
                            }
                        },
                        onSelect = { segment = it },
                        tabMinWidth = 122.dp
                    )
                    Text(
                        text = if (segment == AffairsSegment.NOTICES) {
                            "共 ${filteredNotices.size} 条 · 下拉同步"
                        } else {
                            "离线全量可查 · 共 ${filteredRules.size} 篇"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                        items = AffairsSegment.entries,
                        selected = segment,
                        labelOf = { seg ->
                            when (seg) {
                                AffairsSegment.NOTICES -> when {
                                    hasQuery -> "通知公告 (${filteredNotices.size})"
                                    unreadCount > 0 -> "通知公告 · $unreadCount"
                                    else -> "通知公告"
                                }

                                AffairsSegment.RULES -> when {
                                    hasQuery -> "规章制度 (${filteredRules.size})"
                                    else -> "规章制度 · ${rules.size}"
                                }
                            }
                        },
                        onSelect = { segment = it },
                        tabMinWidth = 122.dp
                    )
                }
            }

            // 二级分类筛选轨道并入悬浮模糊顶栏，保持整片顶栏渐进毛玻璃浑然一体
            Box(
                contentAlignment = if (isWideScreen) Alignment.CenterStart else Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPad, vertical = 5.dp)
            ) {
                if (segment == AffairsSegment.NOTICES) {
                    LiquidScrollableFilterBar(
                        items = NoticeFilter.entries,
                        selected = noticeFilter,
                        labelOf = { filter ->
                            if (filter == NoticeFilter.UNREAD && unreadCount > 0) {
                                "未读 ($unreadCount)"
                            } else {
                                filter.label
                            }
                        },
                        onSelect = { noticeFilter = it }
                    )
                } else {
                    LiquidScrollableFilterBar(
                        items = RuleFilter.entries,
                        selected = ruleFilter,
                        labelOf = { filter ->
                            if (filter == RuleFilter.BOOKMARKED && bookmarkedRulesCount > 0) {
                                "已收藏 ($bookmarkedRulesCount)"
                            } else {
                                filter.label
                            }
                        },
                        onSelect = { ruleFilter = it }
                    )
                }
            }

            if (expandedDiscipline != null && hasQuery) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 3.dp)
                ) {
                    SoftPillBadge(
                        text = "已按「$expandedDiscipline」语义扩展 · 通知 ${filteredNotices.size} 条 · 制度 ${filteredRules.size} 篇",
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        // 信息流一键回到顶部悬浮液态圆钮
        ScrollToTopGlassButton(
            visible = showScrollToTop,
            isWideScreen = isWideScreen,
            onClick = {
                scope.launch {
                    val st = if (segment == AffairsSegment.NOTICES) noticesGridState else rulesGridState
                    st.animateScrollToItem(0)
                }
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .zIndex(5f)
        )
    }
}
