package com.xtulaw.assistant.ui.affairs

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xtulaw.assistant.data.local.NoticeWithState
import com.xtulaw.assistant.data.local.RuleWithState
import com.xtulaw.assistant.domain.LawFuzzySearch
import com.xtulaw.assistant.ui.common.BiliPaiPullToRefreshBox
import com.xtulaw.assistant.ui.common.CardAccentTile
import com.xtulaw.assistant.ui.common.GlassCard
import com.xtulaw.assistant.ui.common.GlassCircleIconButton
import com.xtulaw.assistant.ui.common.LiquidGlassSurface
import com.xtulaw.assistant.ui.common.LiquidScrollableFilterBar
import com.xtulaw.assistant.ui.common.SoftPillBadge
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

internal enum class NoticeFilter(val label: String) {
    ALL("全部"),
    UNREAD("未读"),
    ADMISSION("招生"),
    PUBLICITY("公示"),
    ACADEMIC("学术征稿"),
    ACTIVITY("活动"),
    AID("奖助")
}

internal enum class RuleFilter(val label: String) {
    ALL("全部"),
    BOOKMARKED("已收藏"),
    UNDERGRAD("本科生"),
    MASTER("硕士"),
    PHD("博士"),
    DEGREE_TRAINING("学位与培养")
}

internal val DEGREE_TRAINING_TAGS = setOf("学位授予", "推免转专业", "毕业论文")
internal val DEGREE_TRAINING_RE = Regex("学位|培养|论文|推免|免试攻读|转专业|大纲|答辩|课程")

/**
 * 二级《通知公告》页：
 * - 按置顶优先 + 发布日期倒序排列；
 * - 支持分类标签筛选（全部 / 未读 / 招生 / 公示 / 学术征稿 / 活动 / 奖助）；
 * - 顶栏支持一键「全部标为已读」，支持下拉刷新。
 */
@Composable
fun NoticesListScreen(
    notices: List<NoticeWithState>,
    isSyncing: Boolean,
    lastRefreshSucceeded: Boolean = true,
    isWideScreen: Boolean,
    onBack: () -> Unit,
    onRefresh: (Boolean) -> Unit,
    onMarkAllRead: () -> Unit,
    onToggleBookmarked: (String) -> Unit,
    onOpenNotice: (String) -> Unit
) {
    BackHandler(onBack = onBack)
    var selectedFilter by remember { mutableStateOf(NoticeFilter.ALL) }
    val unreadCount = remember(notices) { notices.count { !it.isRead } }

    val filtered = remember(notices, selectedFilter) {
        notices.filter { item ->
            when (selectedFilter) {
                NoticeFilter.ALL -> true
                NoticeFilter.UNREAD -> !item.isRead
                NoticeFilter.ADMISSION -> item.notice.tagList.contains("招生")
                NoticeFilter.PUBLICITY -> item.notice.tagList.contains("公示")
                NoticeFilter.ACADEMIC -> item.notice.tagList.contains("学术征稿")
                NoticeFilter.ACTIVITY -> item.notice.tagList.contains("活动")
                NoticeFilter.AID -> item.notice.tagList.contains("奖助")
            }
        }.sortedWith(
            compareByDescending<NoticeWithState> { it.isUserPinned }
                .thenByDescending { it.notice.publishDate }
                .thenByDescending { it.notice.id }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // 顶部栏：返回 + 标题 + 一键「全部标为已读」
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            GlassCircleIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "返回",
                onClick = onBack,
                size = 40.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "通知公告",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (unreadCount > 0) "共 ${notices.size} 条 · $unreadCount 条未读" else "共 ${notices.size} 条 · 已全部阅读",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            LiquidGlassSurface(
                shape = CircleShape,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .height(38.dp)
                    .bounceClickable(
                        enabled = unreadCount > 0,
                        pressedScale = 0.92f,
                        haptic = true,
                        onClick = onMarkAllRead
                    )
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DoneAll,
                        contentDescription = null,
                        tint = if (unreadCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "全部已读",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (unreadCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 与「法学征文」一致的液态玻璃筛选轨道
        Box(
            contentAlignment = if (isWideScreen) Alignment.CenterStart else Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            LiquidScrollableFilterBar(
                items = NoticeFilter.entries,
                selected = selectedFilter,
                labelOf = { filter ->
                    if (filter == NoticeFilter.UNREAD && unreadCount > 0) {
                        "未读 ($unreadCount)"
                    } else {
                        filter.label
                    }
                },
                onSelect = { selectedFilter = it }
            )
        }

        BiliPaiPullToRefreshBox(
            isRefreshing = isSyncing,
            lastRefreshSucceeded = lastRefreshSucceeded,
            onRefresh = { onRefresh(true) },
            pullingText = "下拉同步通知",
            releaseText = "松手立即同步",
            refreshingText = "正在同步官网通知…",
            completedText = "已同步最新通知",
            modifier = Modifier.weight(1f)
        ) {
            AnimatedContent(
                targetState = selectedFilter to filtered.isEmpty(),
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(130)) },
                label = "noticeListAnim",
                modifier = Modifier.fillMaxSize()
            ) { (curFilter, isEmpty) ->
                if (isEmpty) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(32.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (curFilter == NoticeFilter.UNREAD) "太棒了，所有通知都已读完" else "该分类暂无通知公告",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "下拉即可同步湘潭大学法学学部官网最新通知",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = if (isWideScreen) GridCells.Adaptive(minSize = 340.dp) else GridCells.Fixed(1),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filtered, key = { it.notice.id }) { item ->
                            NoticeFullCard(
                                item = item,
                                onClick = { onOpenNotice(item.notice.id) },
                                onToggleBookmark = { onToggleBookmarked(item.notice.id) },
                                modifier = Modifier.animateItem()
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 二级《规章制度》页：
 * - 全量离线可查，支持实时本地模糊检索；
 * - 支持分类筛选（全部 / 已收藏 / 本科生 / 硕士 / 博士 / 学位与培养）与卡片星标收藏。
 */
@Composable
fun RulesListScreen(
    rules: List<RuleWithState>,
    isWideScreen: Boolean,
    onBack: () -> Unit,
    onToggleBookmarked: (String) -> Unit,
    onOpenRule: (String) -> Unit
) {
    BackHandler(onBack = onBack)
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(RuleFilter.ALL) }
    val bookmarkedCount = remember(rules) { rules.count { it.isBookmarked } }

    val filtered = remember(rules, searchQuery, selectedFilter) {
        val hasQuery = searchQuery.isNotBlank()
        rules.mapNotNull { item ->
            val rule = item.rule
            val catOk = when (selectedFilter) {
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // 顶部栏：返回 + 标题 + 离线篇数徽章
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            GlassCircleIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "返回",
                onClick = onBack,
                size = 40.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "规章制度",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "全量离线工具书 · 随时速查与下载附件",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            SoftPillBadge(
                text = "共 ${rules.size} 篇",
                containerColor = MintGreen.copy(alpha = 0.15f),
                contentColor = MintGreen
            )
        }

        // 实时本地搜索框
        LiquidGlassSurface(
            shape = CircleShape,
            shadowElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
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
                            text = "本地搜索制度标题、正文或附件名（如奖学金、推免）…",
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

        // 与「法学征文」一致的液态玻璃筛选轨道
        Box(
            contentAlignment = if (isWideScreen) Alignment.CenterStart else Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            LiquidScrollableFilterBar(
                items = RuleFilter.entries,
                selected = selectedFilter,
                labelOf = { filter ->
                    if (filter == RuleFilter.BOOKMARKED && bookmarkedCount > 0) {
                        "已收藏 ($bookmarkedCount)"
                    } else {
                        filter.label
                    }
                },
                onSelect = { selectedFilter = it }
            )
        }

        AnimatedContent(
            targetState = selectedFilter to filtered.isEmpty(),
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(130)) },
            label = "rulesListAnim",
            modifier = Modifier.weight(1f)
        ) { (curFilter, isEmpty) ->
            if (isEmpty) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (curFilter == RuleFilter.BOOKMARKED) "还没有星标收藏的规章制度" else "未找到匹配的规章制度",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (curFilter == RuleFilter.BOOKMARKED) "点击制度卡片或详情页右上角星星，即可置顶到院务首页" else "尝试更换筛选分类或缩短关键词",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = if (isWideScreen) GridCells.Adaptive(minSize = 340.dp) else GridCells.Fixed(1),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filtered, key = { it.rule.id }) { item ->
                        RuleFullCard(
                            item = item,
                            onClick = { onOpenRule(item.rule.id) },
                            onToggleBookmark = { onToggleBookmarked(item.rule.id) },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun GlassFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val bgColor by animateColorAsState(
        targetValue = when {
            selected -> MaterialTheme.colorScheme.primary
            isDark -> Color(0xFF1A1E29)
            else -> Color.White.copy(alpha = 0.85f)
        },
        animationSpec = tween(180),
        label = "filterPillBg"
    )
    val fgColor by animateColorAsState(
        targetValue = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(180),
        label = "filterPillFg"
    )
    val borderColor = when {
        selected -> Color.Transparent
        isDark -> Color.White.copy(alpha = 0.10f)
        else -> Color.Black.copy(alpha = 0.06f)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .clip(CircleShape)
            .background(bgColor)
            .border(0.75.dp, borderColor, CircleShape)
            .bounceClickable(pressedScale = 0.92f, haptic = true, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = fgColor,
            maxLines = 1
        )
    }
}

private fun splitPublishDateForTile(publishDate: String): Pair<String, String> {
    val parts = publishDate.trim().split("-")
    return if (parts.size >= 3 && parts[0].length == 4) {
        "${parts[1]}-${parts[2]}" to "${parts[0]}年"
    } else {
        publishDate.takeLast(5).ifBlank { "最新" } to "公告"
    }
}

private fun shortRuleTileLabel(tags: List<String>, title: String): String {
    return when {
        tags.contains("本科生") || title.contains("本科") -> "本科"
        tags.contains("硕士") || title.contains("硕士") -> "硕士"
        tags.contains("博士") || title.contains("博士") -> "博士"
        tags.contains("学位授予") || title.contains("学位") -> "学位"
        tags.contains("推免转专业") || title.contains("推免") -> "推免"
        tags.contains("毕业论文") || title.contains("论文") -> "论文"
        else -> "制度"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NoticeFullCard(
    item: NoticeWithState,
    uniformGrid: Boolean = false,
    onClick: () -> Unit,
    onToggleBookmark: () -> Unit,
    onTogglePin: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val notice = item.notice
    val isDark = isSystemInDarkTheme()
    val unread = !item.isRead
    val starScale by animateFloatAsState(
        targetValue = if (item.isBookmarked) 1.15f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "noticeStarPop"
    )
    val pinScale by animateFloatAsState(
        targetValue = if (item.isUserPinned) 1.15f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "noticePinPop"
    )

    val (monthDay, yearText) = remember(notice.publishDate) { splitPublishDateForTile(notice.publishDate) }
    val (tilePrimary, tileSub, tileBg, tileFg) = when {
        item.isUserPinned -> listOf(
            monthDay,
            "已置顶",
            if (isDark) StatusRedBgDark else StatusRedBgLight,
            SoftCoral
        )
        unread -> listOf(
            monthDay,
            "未读",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.primary
        )
        else -> listOf(
            monthDay,
            yearText,
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    GlassCard(
        cornerRadius = 18.dp,
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .then(if (uniformGrid) Modifier.heightIn(min = 126.dp) else Modifier)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (uniformGrid) 11.dp else 14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center)
                .padding(if (uniformGrid) 13.dp else 14.dp)
        ) {
            CardAccentTile(
                primaryText = tilePrimary as String,
                secondaryText = tileSub as String,
                containerColor = tileBg as Color,
                contentColor = tileFg as Color,
                compact = uniformGrid
            )

            Column(
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        val tags = notice.tagList.take(2)
                        if (tags.isEmpty()) {
                            SoftPillBadge(
                                text = "院务通知",
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            tags.forEachIndexed { idx, tag ->
                                SoftPillBadge(
                                    text = tag,
                                    containerColor = if (idx == 0) {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    },
                                    contentColor = if (idx == 0) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    }
                                )
                            }
                        }
                        if (notice.attachmentList.isNotEmpty()) {
                            SoftPillBadge(
                                text = "附件 ${notice.attachmentList.size}",
                                containerColor = if (isDark) StatusGreenBgDark else StatusGreenBgLight,
                                contentColor = MintGreen
                            )
                        }
                        if (notice.isExternal) {
                            Text(
                                text = "公众号",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (item.isUserPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            contentDescription = if (item.isUserPinned) "取消置顶" else "置顶通知",
                            tint = if (item.isUserPinned) SoftCoral else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(18.dp)
                                .graphicsLayer(
                                    scaleX = pinScale,
                                    scaleY = pinScale,
                                    rotationZ = if (item.isUserPinned) 0f else 28f
                                )
                                .bounceClickable(pressedScale = 0.84f, haptic = true, showRipple = false, onClick = onTogglePin)
                        )
                        Icon(
                            imageVector = if (item.isBookmarked) Icons.Filled.Star else Icons.Outlined.StarBorder,
                            contentDescription = "收藏通知",
                            tint = if (item.isBookmarked) SoftAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(20.dp)
                                .graphicsLayer(scaleX = starScale, scaleY = starScale)
                                .bounceClickable(pressedScale = 0.84f, haptic = true, showRipple = false, onClick = onToggleBookmark)
                        )
                    }
                }

                Text(
                    text = notice.title,
                    style = if (uniformGrid) MaterialTheme.typography.titleSmall.copy(fontSize = 14.5.sp, lineHeight = 20.sp) else MaterialTheme.typography.titleMedium,
                    fontWeight = if (unread) FontWeight.Bold else FontWeight.Medium,
                    color = if (unread) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    minLines = if (uniformGrid) 2 else 1,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = notice.summary.ifBlank { "${notice.publishDate} · 湘潭大学法学学部官网通知" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RuleFullCard(
    item: RuleWithState,
    uniformGrid: Boolean = false,
    onClick: () -> Unit,
    onToggleBookmark: () -> Unit,
    onTogglePin: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val rule = item.rule
    val isDark = isSystemInDarkTheme()
    val starScale by animateFloatAsState(
        targetValue = if (item.isBookmarked) 1.16f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "ruleStarPop"
    )
    val pinScale by animateFloatAsState(
        targetValue = if (item.isUserPinned) 1.15f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "rulePinPop"
    )

    val tilePrimary = remember(rule.tags, rule.title) { shortRuleTileLabel(rule.tagList, rule.title) }
    val yearPart = rule.publishDate.take(4)
    val tileSub = when {
        item.isUserPinned -> "已置顶"
        rule.attachmentList.isNotEmpty() -> "${rule.attachmentList.size} 附件"
        yearPart.length == 4 && yearPart.all { it.isDigit() } -> "${yearPart}年"
        else -> "规章"
    }
    val (tileBg, tileFg) = when {
        item.isUserPinned -> (if (isDark) StatusRedBgDark else StatusRedBgLight) to SoftCoral
        item.isBookmarked -> (if (isDark) StatusAmberBgDark else StatusAmberBgLight) to SoftAmber
        rule.attachmentList.isNotEmpty() -> (if (isDark) StatusGreenBgDark else StatusGreenBgLight) to MintGreen
        else -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.primary
    }

    GlassCard(
        cornerRadius = 18.dp,
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .then(if (uniformGrid) Modifier.heightIn(min = 126.dp) else Modifier)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (uniformGrid) 11.dp else 14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center)
                .padding(if (uniformGrid) 13.dp else 14.dp)
        ) {
            CardAccentTile(
                primaryText = tilePrimary,
                secondaryText = tileSub,
                containerColor = tileBg,
                contentColor = tileFg,
                compact = uniformGrid
            )

            Column(
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        val tags = rule.tagList.take(2)
                        if (tags.isEmpty()) {
                            SoftPillBadge(
                                text = "规章制度",
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            tags.forEachIndexed { idx, tag ->
                                SoftPillBadge(
                                    text = tag,
                                    containerColor = if (idx == 0) {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    } else {
                                        if (isDark) StatusGreenBgDark else StatusGreenBgLight
                                    },
                                    contentColor = if (idx == 0) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MintGreen
                                    }
                                )
                            }
                        }
                        if (rule.publishDate.isNotBlank()) {
                            Text(
                                text = rule.publishDate,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (item.isUserPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            contentDescription = if (item.isUserPinned) "取消置顶" else "置顶制度",
                            tint = if (item.isUserPinned) SoftCoral else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(18.dp)
                                .graphicsLayer(
                                    scaleX = pinScale,
                                    scaleY = pinScale,
                                    rotationZ = if (item.isUserPinned) 0f else 28f
                                )
                                .bounceClickable(pressedScale = 0.82f, haptic = true, showRipple = false, onClick = onTogglePin)
                        )
                        Icon(
                            imageVector = if (item.isBookmarked) Icons.Filled.Star else Icons.Outlined.StarBorder,
                            contentDescription = "星标收藏",
                            tint = if (item.isBookmarked) SoftAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(20.dp)
                                .graphicsLayer(scaleX = starScale, scaleY = starScale)
                                .bounceClickable(pressedScale = 0.82f, haptic = true, showRipple = false, onClick = onToggleBookmark)
                        )
                    }
                }

                Text(
                    text = rule.title,
                    style = if (uniformGrid) MaterialTheme.typography.titleSmall.copy(fontSize = 14.5.sp, lineHeight = 20.sp) else MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    minLines = if (uniformGrid) 2 else 1,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = buildString {
                        val s = rule.summary.trim()
                        if (s.isNotBlank()) {
                            append(s)
                        } else {
                            append("全量离线可查")
                            if (rule.attachmentList.isNotEmpty()) append(" · 含 ${rule.attachmentList.size} 个附件可下载")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
