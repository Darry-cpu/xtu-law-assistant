package com.xtulaw.assistant.ui.cfps

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xtulaw.assistant.data.local.CachedDailyPaperEntity
import com.xtulaw.assistant.data.local.DailyPaperWithState
import com.xtulaw.assistant.domain.LawDisciplineClassifier
import com.xtulaw.assistant.domain.LawFuzzySearch
import com.xtulaw.assistant.ui.common.BiliPaiPullToRefreshBox
import com.xtulaw.assistant.ui.common.GlassCard
import com.xtulaw.assistant.ui.common.GlassCircleIconButton
import com.xtulaw.assistant.ui.common.LiquidGlassSurface
import com.xtulaw.assistant.ui.common.LocalIsTabletSheet
import com.xtulaw.assistant.ui.common.SoftPillBadge
import com.xtulaw.assistant.ui.common.SystemIntents
import com.xtulaw.assistant.ui.common.adaptiveNavigationBarsPadding
import com.xtulaw.assistant.ui.common.adaptiveStatusBarsPadding
import com.xtulaw.assistant.ui.common.bounceClickable
import com.xtulaw.assistant.ui.theme.SoftAmber
import java.time.LocalDate

/**
 * 标准中文法学引注格式：作者：《篇名》，载《期刊》XXXX年第X期
 */
internal fun formatPaperCitation(paper: CachedDailyPaperEntity): String {
    val authorText = paper.authorList.joinToString("、").ifBlank { "佚名" }
    val cleanTitle = paper.title.trim().removePrefix("《").removeSuffix("》")
    val cleanJournal = paper.journal.trim().removePrefix("《").removeSuffix("》")
    val rawIssue = paper.issue.trim()
    val issuePart = when {
        rawIssue.isEmpty() -> ""
        rawIssue.startsWith("第") -> rawIssue
        rawIssue.all { it.isDigit() } -> "第${rawIssue}期"
        else -> rawIssue
    }
    val yearPart = if (paper.publishYear > 0) "${paper.publishYear}年" else ""
    return "${authorText}：《${cleanTitle}》，载《${cleanJournal}》${yearPart}${issuePart}"
}

internal fun formatPushDateGroupTitle(
    pushDate: String,
    count: Int,
    today: LocalDate = LocalDate.now()
): String {
    val parsed = runCatching { LocalDate.parse(pushDate) }.getOrNull()
    val prefix = when (parsed) {
        today -> "今日精选"
        today.minusDays(1) -> "昨日精选"
        null -> pushDate
        else -> "${parsed.monthValue}月${parsed.dayOfMonth}日"
    }
    return "$prefix · $count 篇"
}

private const val PAPER_FILTER_ALL = "全部"
private const val PAPER_FILTER_BOOKMARKED = "已收藏"

@Composable
internal fun DailyPapersListPane(
    papers: List<DailyPaperWithState>,
    searchQuery: String,
    bookmarkedOnly: Boolean,
    isSyncing: Boolean,
    lastRefreshSucceeded: Boolean,
    isWideScreen: Boolean,
    onSelectBookmarkedOnly: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onToggleBookmark: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedDiscipline by remember { mutableStateOf(PAPER_FILTER_ALL) }
    val horizontalPad = if (isWideScreen) 20.dp else 16.dp
    val bookmarkedCount = remember(papers) { papers.count { it.isBookmarked } }
    val filterOptions = remember {
        listOf(PAPER_FILTER_ALL, PAPER_FILTER_BOOKMARKED) + LawDisciplineClassifier.STANDARD_DISCIPLINES
    }

    val activeFilter = if (bookmarkedOnly) PAPER_FILTER_BOOKMARKED else selectedDiscipline

    val expandedDiscipline = remember(searchQuery) {
        LawFuzzySearch.expandedDisciplineLabel(searchQuery)
    }

    val filtered = remember(papers, searchQuery, activeFilter) {
        val hasQuery = searchQuery.isNotBlank()
        papers.mapNotNull { item ->
            val p = item.paper
            val catOk = when (activeFilter) {
                PAPER_FILTER_ALL -> true
                PAPER_FILTER_BOOKMARKED -> item.isBookmarked
                else -> p.tagList.contains(activeFilter)
            }
            if (!catOk) return@mapNotNull null

            val score = if (!hasQuery) {
                1
            } else {
                LawFuzzySearch.matchScore(
                    searchQuery,
                    p.title,
                    p.authors,
                    p.journal,
                    p.abstractText,
                    p.keywords,
                    p.disciplineTags
                )
            }
            if (score <= 0) null else item to score
        }.sortedWith(
            if (hasQuery) {
                compareByDescending<Pair<DailyPaperWithState, Int>> { it.second }
                    .thenByDescending { it.first.paper.pushDate }
                    .thenByDescending { it.first.paper.publishYear }
            } else {
                compareByDescending<Pair<DailyPaperWithState, Int>> { it.first.paper.pushDate }
                    .thenByDescending { it.first.paper.publishYear }
                    .thenBy { it.first.paper.id }
            }
        ).map { it.first }
    }

    val groupedByDate = remember(filtered) {
        val map = LinkedHashMap<String, MutableList<DailyPaperWithState>>()
        for (item in filtered) {
            val key = item.paper.pushDate.ifBlank { "未知日期" }
            map.getOrPut(key) { mutableListOf() }.add(item)
        }
        map.entries.map { it.key to it.value.toList() }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // 学科与已收藏筛选胶囊栏
        LazyRow(
            contentPadding = PaddingValues(horizontal = horizontalPad, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(filterOptions) { option ->
                val isSelected = activeFilter == option
                val label = if (option == PAPER_FILTER_BOOKMARKED && bookmarkedCount > 0) {
                    "已收藏 ($bookmarkedCount)"
                } else {
                    option
                }
                PaperFilterChip(
                    label = label,
                    selected = isSelected,
                    onClick = {
                        if (option == PAPER_FILTER_BOOKMARKED) {
                            onSelectBookmarkedOnly(true)
                        } else {
                            onSelectBookmarkedOnly(false)
                            selectedDiscipline = option
                        }
                    }
                )
            }
        }

        if (expandedDiscipline != null && searchQuery.isNotBlank()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPad, vertical = 3.dp)
            ) {
                SoftPillBadge(
                    text = "已按「$expandedDiscipline」广义学科语义扩展检索 · 命中 ${filtered.size} 篇",
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }

        BiliPaiPullToRefreshBox(
            isRefreshing = isSyncing,
            lastRefreshSucceeded = lastRefreshSucceeded,
            onRefresh = onRefresh,
            pullingText = "下拉同步每日论文",
            releaseText = "松手立即同步",
            refreshingText = "正在同步核心期刊论文…",
            completedText = "已同步最新精选论文",
            modifier = Modifier.weight(1f)
        ) {
            if (filtered.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(32.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = when {
                                activeFilter == PAPER_FILTER_BOOKMARKED -> "还没有星标收藏的论文"
                                searchQuery.isNotBlank() -> "未匹配到相关核心论文"
                                else -> "暂时没有该学科的精选论文"
                            },
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "每日早 08:00 自动精选 10 篇近三年核心法学期刊论文，下拉即可刷新",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = if (isWideScreen) GridCells.Adaptive(minSize = 270.dp) else GridCells.Fixed(1),
                    contentPadding = PaddingValues(
                        start = horizontalPad,
                        end = horizontalPad,
                        top = 4.dp,
                        bottom = if (isWideScreen) 28.dp else 112.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(if (isWideScreen) 14.dp else 12.dp),
                    verticalArrangement = Arrangement.spacedBy(if (isWideScreen) 14.dp else 11.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    groupedByDate.forEach { (pushDate, dayItems) ->
                        item(
                            key = "header_$pushDate",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp, bottom = 2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = formatPushDateGroupTitle(pushDate, dayItems.size),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Spacer(Modifier.weight(1f))
                                Text(
                                    text = pushDate,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        items(dayItems, key = { it.paper.id }) { item ->
                            DailyPaperCard(
                                item = item,
                                compactGrid = isWideScreen,
                                onClick = { onOpenDetail(item.paper.id) },
                                onToggleBookmark = { onToggleBookmark(item.paper.id) },
                                modifier = Modifier.animateItem()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PaperFilterChip(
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
        label = "paperChipBg"
    )
    val fgColor by animateColorAsState(
        targetValue = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(180),
        label = "paperChipFg"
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
            .padding(horizontal = 13.dp, vertical = 7.dp)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DailyPaperCard(
    item: DailyPaperWithState,
    compactGrid: Boolean,
    onClick: () -> Unit,
    onToggleBookmark: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = item.paper
    val unread = !item.isRead
    val starScale by animateFloatAsState(
        targetValue = if (item.isBookmarked) 1.15f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "paperStarScale"
    )
    val yearIssue = listOfNotNull(
        p.publishYear.takeIf { it > 0 }?.toString(),
        p.issue.takeIf { it.isNotBlank() }
    ).joinToString(" ")

    GlassCard(
        cornerRadius = 18.dp,
        onClick = onClick,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(15.dp)
        ) {
            // 顶行：未读点 + 期刊名徽章 + 年期（左占满） + 星标收藏（右对齐贴边）
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (unread) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                    SoftPillBadge(
                        text = p.journal.ifBlank { "法学核心期刊" },
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (yearIssue.isNotBlank()) {
                        Text(
                            text = yearIssue,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
                Icon(
                    imageVector = if (item.isBookmarked) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    contentDescription = if (item.isBookmarked) "取消收藏" else "星标收藏",
                    tint = if (item.isBookmarked) SoftAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(21.dp)
                        .graphicsLayer(scaleX = starScale, scaleY = starScale)
                        .bounceClickable(pressedScale = 0.82f, haptic = true, showRipple = false, onClick = onToggleBookmark)
                )
            }

            // 篇名
            Text(
                text = p.title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = if (compactGrid) 16.sp else 16.sp,
                    lineHeight = 23.sp
                ),
                fontWeight = if (unread) FontWeight.Bold else FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            // 作者 + 学科标签
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val authorText = p.authorList.joinToString("、").ifBlank { "佚名" }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.align(Alignment.CenterVertically)
                ) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = authorText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                p.tagList.take(2).forEach { tag ->
                    SoftPillBadge(
                        text = tag,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (item.personalNote.isNotBlank()) {
                    SoftPillBadge(
                        text = "有批注",
                        containerColor = SoftAmber.copy(alpha = 0.16f),
                        contentColor = SoftAmber
                    )
                }
            }

            // 2-3 行摘要预览
            Text(
                text = p.abstractText.ifBlank { "点击进入纯阅读详情页查看完整题录、关键词与添加个人批注。" },
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                minLines = if (compactGrid) 3 else 2,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * 每日核心论文「纯阅读详情页」（零外链跳转，平板端自动承载于居中圆角液态玻璃浮窗）
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DailyPaperDetailPage(
    item: DailyPaperWithState,
    onBack: () -> Unit,
    onMarkRead: () -> Unit,
    onToggleBookmark: () -> Unit,
    onSaveNote: (String) -> Unit,
    onToast: (String) -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val inTabletSheet = LocalIsTabletSheet.current
    val p = item.paper

    LaunchedEffect(p.id) {
        onMarkRead()
    }

    var noteText by remember(p.id, item.personalNote) { mutableStateOf(item.personalNote) }
    val hasNoteChanged = noteText.trim() != item.personalNote.trim()
    val citationText = remember(p.id, p.title, p.authors, p.journal, p.publishYear, p.issue) {
        formatPaperCitation(p)
    }
    val yearIssue = listOfNotNull(
        p.publishYear.takeIf { it > 0 }?.let { "${it}年" },
        p.issue.takeIf { it.isNotBlank() }
    ).joinToString(" ")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .adaptiveStatusBarsPadding(sheetTopPadding = 8.dp)
        ) {
            // 顶栏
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
                Text(
                    text = "每日核心论文",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (p.pushDate.isNotBlank()) {
                    SoftPillBadge(
                        text = "${p.pushDate} 推送",
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 纯阅读滚动内容区
            val contentPad = if (inTabletSheet) 24.dp else 18.dp
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(start = contentPad, end = contentPad, top = 6.dp, bottom = 104.dp)
            ) {
                // 1. 题录信息主卡
                SelectionContainer {
                    GlassCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(18.dp)
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                SoftPillBadge(
                                    text = p.journal.ifBlank { "法学核心期刊" },
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                if (yearIssue.isNotBlank()) {
                                    SoftPillBadge(
                                        text = yearIssue,
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                p.tagList.forEach { tag ->
                                    SoftPillBadge(
                                        text = tag,
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }

                            Text(
                                text = p.title,
                                style = MaterialTheme.typography.headlineSmall.copy(lineHeight = 30.sp),
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = p.authorList.joinToString("、").ifBlank { "佚名" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            if (p.keywordList.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(top = 2.dp)
                                ) {
                                    p.keywordList.forEach { kw ->
                                        SoftPillBadge(
                                            text = "# $kw",
                                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. 全文摘要卡片（支持长按自由选中复制）
                SelectionContainer {
                    GlassCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(18.dp)
                        ) {
                            Text(
                                text = "内容摘要",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = p.abstractText.ifBlank { "该篇论文暂无摘要文本，可依据上方关键词与标准引注信息在校园图书馆或知网/北大法宝查阅全文。" },
                                style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 27.sp),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // 3. 标准法学引注预览卡
                SelectionContainer {
                    GlassCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Text(
                                text = "标准引注参考",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = citationText,
                                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // 4. 个人阅读批注（保存在本地 paper_user_state，同步绝不覆盖）
                GlassCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(18.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.EditNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "个人阅读批注",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            if (hasNoteChanged) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                        .bounceClickable(pressedScale = 0.92f, haptic = true) {
                                            onSaveNote(noteText)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = "保存批注",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = noteText,
                            onValueChange = { noteText = it },
                            placeholder = { Text("随手记下核心论点、结构亮点或可引用的观点…") },
                            minLines = 3,
                            maxLines = 6,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // 底部纯本地操作栏：仅 3 个本地动作（星标收藏 / 一键复制篇名 / 一键复制引注），不做任何外链跳转
        LiquidGlassSurface(
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            shadowElevation = 18.dp,
            darkAlpha = 0.95f,
            lightAlpha = 0.97f,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .adaptiveNavigationBarsPadding(sheetBottomPadding = 4.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                PaperLocalActionButton(
                    icon = if (item.isBookmarked) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    label = if (item.isBookmarked) "已收藏" else "星标收藏",
                    highlighted = item.isBookmarked,
                    highlightColor = SoftAmber,
                    onClick = onToggleBookmark,
                    modifier = Modifier.weight(1f)
                )
                PaperLocalActionButton(
                    icon = Icons.Default.ContentCopy,
                    label = "复制篇名",
                    highlighted = false,
                    highlightColor = MaterialTheme.colorScheme.primary,
                    onClick = {
                        SystemIntents.copyToClipboard(context, "论文篇名", p.title)
                        onToast("已复制篇名")
                    },
                    modifier = Modifier.weight(1f)
                )
                PaperLocalActionButton(
                    icon = Icons.Default.FormatQuote,
                    label = "复制引注",
                    highlighted = true,
                    highlightColor = MaterialTheme.colorScheme.primary,
                    onClick = {
                        SystemIntents.copyToClipboard(context, "法学引注", citationText)
                        onToast("已复制引注：$citationText")
                    },
                    modifier = Modifier.weight(1.15f)
                )
            }
        }
    }
}

@Composable
private fun PaperLocalActionButton(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    highlightColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val bgColor by animateColorAsState(
        targetValue = when {
            highlighted -> highlightColor
            isDark -> Color(0xFF202533)
            else -> Color(0xFFEEF2F8)
        },
        animationSpec = tween(180),
        label = "paperActionBg"
    )
    val fgColor = if (highlighted) Color.White else MaterialTheme.colorScheme.onSurface

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .height(44.dp)
            .clip(CircleShape)
            .background(bgColor)
            .bounceClickable(pressedScale = 0.94f, haptic = true, onClick = onClick)
            .padding(horizontal = 10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = fgColor,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
