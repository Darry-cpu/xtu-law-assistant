package com.xtulaw.assistant.ui.lectures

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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.xtulaw.assistant.R
import com.xtulaw.assistant.data.local.LectureWithState
import com.xtulaw.assistant.domain.LawFuzzySearch
import com.xtulaw.assistant.domain.LectureLiveStatus
import com.xtulaw.assistant.domain.LectureStatusResolver
import com.xtulaw.assistant.ui.common.GlassCard
import com.xtulaw.assistant.ui.common.GlassCircleIconButton
import com.xtulaw.assistant.ui.common.LiquidGlassSurface
import com.xtulaw.assistant.ui.common.LiquidSegmentedTabs
import com.xtulaw.assistant.ui.common.QuickActionCircle
import com.xtulaw.assistant.ui.common.SoftPillBadge
import com.xtulaw.assistant.ui.common.SystemIntents
import com.xtulaw.assistant.ui.common.bounceClickable
import com.xtulaw.assistant.ui.theme.MintGreen
import com.xtulaw.assistant.ui.theme.SoftAmber

private enum class LectureSegment(val label: String) {
    ALL("全部"),
    UPCOMING("近期"),
    SAVED("想听")
}

@Composable
fun LecturesScreen(
    lectures: List<LectureWithState>,
    isSyncing: Boolean,
    isWideScreen: Boolean,
    onOpenSettings: () -> Unit,
    onRefresh: (Boolean) -> Unit,
    onOpenDetail: (String) -> Unit,
    onToggleInterested: (String) -> Unit,
    onQuickCheckin: (LectureWithState) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var segment by remember { mutableStateOf(LectureSegment.ALL) }

    val expandedDiscipline = remember(searchQuery) {
        LawFuzzySearch.expandedDisciplineLabel(searchQuery)
    }

    val items = remember(lectures, searchQuery, segment) {
        val hasQuery = searchQuery.isNotBlank()
        lectures.mapNotNull { item ->
            val status = LectureStatusResolver.resolveStatus(
                eventTime = item.lecture.eventTime,
                publishDate = item.lecture.publishDate,
                isReview = item.lecture.isReview
            )
            val segOk = when (segment) {
                LectureSegment.ALL -> true
                LectureSegment.UPCOMING -> status != LectureLiveStatus.ENDED
                LectureSegment.SAVED -> item.isInterested
            }
            if (!segOk) return@mapNotNull null

            val score = if (!hasQuery) {
                1
            } else {
                LawFuzzySearch.matchScore(
                    searchQuery,
                    item.lecture.title,
                    item.lecture.rawTitle,
                    item.lecture.speaker,
                    item.lecture.series,
                    item.lecture.location
                )
            }
            if (score <= 0) null else Triple(item, status, score)
        }.sortedWith(
            if (hasQuery) {
                compareByDescending<Triple<LectureWithState, LectureLiveStatus, Int>> { it.third }
                    .thenBy { it.second.sortRank }
                    .thenByDescending { it.first.lecture.publishDate }
            } else {
                compareBy<Triple<LectureWithState, LectureLiveStatus, Int>> { it.second.sortRank }
                    .thenByDescending { it.first.lecture.publishDate }
                    .thenByDescending { it.first.lecture.id }
            }
        ).map { it.first to it.second }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        // 顶部 BiliPai 风格：蓝雪头像 + 液态玻璃搜索胶囊 + 圆形刷新按钮
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.brand_avatar),
                contentDescription = "湘大法学助手设置",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .bounceClickable(pressedScale = 0.90f, haptic = true, onClick = onOpenSettings)
            )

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
                                text = "搜讲座、主讲人或学科（如民商法）…",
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

            LiquidGlassSurface(
                shape = CircleShape,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .size(42.dp)
                    .bounceClickable(enabled = !isSyncing, pressedScale = 0.90f, haptic = true) {
                        onRefresh(true)
                    }
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    if (isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "刷新讲座",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // 居中极简分段胶囊（全部 · 近期 · 想听）
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            LiquidSegmentedTabs(
                items = LectureSegment.entries,
                selected = segment,
                labelOf = { it.label },
                onSelect = { segment = it }
            )
        }

        if (expandedDiscipline != null && searchQuery.isNotBlank()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                SoftPillBadge(
                    text = "已按「$expandedDiscipline」广义学科语义扩展检索 · 命中 ${items.size} 场",
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }

        AnimatedContent(
            targetState = Triple(segment, searchQuery, items.isEmpty()),
            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
            label = "lectureListAnim",
            modifier = Modifier.weight(1f)
        ) { (_, _, isEmpty) ->
            if (isEmpty) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(32.dp)
                    ) {
                        Text(
                            text = if (segment == LectureSegment.SAVED) "还没有收藏想听的讲座" else "暂时没有符合条件的讲座",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (segment == LectureSegment.SAVED) "点卡片上的书签图标即可收藏" else "点右上角刷新按钮可立刻同步湘大法学官网",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = if (isWideScreen) GridCells.Adaptive(minSize = 330.dp) else GridCells.Fixed(1),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 10.dp,
                        bottom = if (isWideScreen) 32.dp else 112.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(items, key = { it.first.lecture.id }) { (item, status) ->
                        LecturePosterCard(
                            item = item,
                            liveStatus = status,
                            onClick = { onOpenDetail(item.lecture.id) },
                            onToggleInterested = { onToggleInterested(item.lecture.id) },
                            onQuickCheckin = { onQuickCheckin(item) },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LecturePosterCard(
    item: LectureWithState,
    liveStatus: LectureLiveStatus,
    onClick: () -> Unit,
    onToggleInterested: () -> Unit,
    onQuickCheckin: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lecture = item.lecture
    val isDark = isSystemInDarkTheme()
    val isExpired = liveStatus == LectureLiveStatus.ENDED

    // 已过期讲座施加低饱和高级灰色滤镜，一眼区分“鲜亮未过期”与“灰态已结束”
    val expiredColorFilter = remember {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.08f) })
    }

    val (pillText, pillBg, pillFg) = when (liveStatus) {
        LectureLiveStatus.ONGOING -> Triple("正在开讲", MintGreen.copy(alpha = 0.92f), Color.White)
        LectureLiveStatus.UPCOMING -> Triple(
            LectureStatusResolver.countdownText(lecture.eventTime, liveStatus),
            MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
            Color.White
        )
        LectureLiveStatus.UNKNOWN_TIME -> Triple("时间见海报", SoftAmber.copy(alpha = 0.92f), Color.White)
        LectureLiveStatus.ENDED -> Triple(
            "已结束 · ${lecture.eventTime.ifBlank { lecture.publishDate }}",
            Color(0xFF4B5563).copy(alpha = 0.78f),
            Color(0xFFE5E7EB)
        )
    }

    val bookmarkScale by animateFloatAsState(
        targetValue = if (item.isInterested) 1.12f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "bookmarkScale"
    )

    GlassCard(
        cornerRadius = 18.dp,
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (isExpired) 0.76f else 1f)
    ) {
        Column {
            // BiliPai 风格大海报封面（16:9；已过期自动叠加低饱和灰色滤镜）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(if (isDark) Color(0xFF1D2230) else Color(0xFFE8EDF6))
            ) {
                if (lecture.posterUrl.isNotBlank()) {
                    AsyncImage(
                        model = lecture.posterUrl,
                        contentDescription = lecture.title,
                        contentScale = ContentScale.Crop,
                        colorFilter = if (isExpired) expiredColorFilter else null,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                if (isExpired) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF6B7280).copy(alpha = if (isDark) 0.24f else 0.16f))
                    )
                }

                // 底部柔和渐变，让海报角标自然融合
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.62f))
                            )
                        )
                )

                // 左下角时间/状态胶囊
                SoftPillBadge(
                    text = pillText,
                    containerColor = pillBg,
                    contentColor = pillFg,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                )

                // 右上角轻盈书签收藏
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.42f))
                        .bounceClickable(pressedScale = 0.85f, haptic = true, onClick = onToggleInterested)
                ) {
                    Icon(
                        imageVector = if (item.isInterested) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = "收藏想听",
                        tint = if (item.isInterested) SoftAmber else Color.White,
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer(scaleX = bookmarkScale, scaleY = bookmarkScale)
                    )
                }
            }

            // 下方极简留白文字区
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = lecture.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isExpired) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val subtitle = listOfNotNull(
                        lecture.speaker.takeIf { it.isNotBlank() },
                        lecture.location.takeIf { it.isNotBlank() } ?: lecture.series.takeIf { it.isNotBlank() }
                    ).joinToString(" · ").ifBlank { "湘潭大学法学学部" }

                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    Spacer(Modifier.width(8.dp))

                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (isExpired) MaterialTheme.colorScheme.surfaceVariant
                                else MaterialTheme.colorScheme.primaryContainer
                            )
                            .bounceClickable(pressedScale = 0.92f, haptic = true, onClick = onQuickCheckin)
                            .padding(horizontal = 11.dp, vertical = 5.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CameraAlt,
                                contentDescription = null,
                                tint = if (isExpired) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (isExpired) "补打卡" else "打卡",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isExpired) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 沉浸式全屏「讲座二级详情页」—— 彻底替代丑弹窗！
 * 对标 BiliPai 详情页质感：全宽海报顶图 + 悬浮玻璃返回键 + 圆形快捷操作栏 + 极简信息卡 + 底部大号打卡胶囊。
 */
@Composable
fun LectureDetailPage(
    item: LectureWithState,
    isBusy: Boolean,
    hasByokKey: Boolean,
    onBack: () -> Unit,
    onToggleInterested: () -> Unit,
    onCalendarAdded: () -> Unit,
    onStartCheckin: () -> Unit,
    onParsePosterAi: () -> Unit,
    onToast: (String) -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val lecture = item.lecture
    var showZoomPoster by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 96.dp)
        ) {
            // 1. 顶部沉浸式高清海报（占满宽度，点击放大）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black)
            ) {
                if (lecture.posterUrl.isNotBlank()) {
                    AsyncImage(
                        model = lecture.posterUrl,
                        contentDescription = lecture.title,
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showZoomPoster = true }
                    )
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Text("暂无海报图片", color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }

                // 顶部渐变保底，确保悬浮返回键永远清晰
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(92.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)
                            )
                        )
                )

                // 悬浮玻璃导航按钮
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    GlassCircleIconButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        onClick = onBack
                    )
                    if (lecture.posterUrl.isNotBlank()) {
                        SoftPillBadge(
                            text = "轻点海报可放大",
                            containerColor = Color.Black.copy(alpha = 0.45f),
                            contentColor = Color.White
                        )
                    }
                }
            }

            // 2. 标题与系列期数
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (lecture.series.isNotBlank()) {
                    SoftPillBadge(
                        text = lecture.series,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Text(
                    text = lecture.title,
                    style = MaterialTheme.typography.headlineSmall
                )

                Spacer(Modifier.height(4.dp))

                // 3. BiliPai 同款一排圆润快捷操作图标
                Row(
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    QuickActionCircle(
                        icon = if (item.isInterested) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                        label = if (item.isInterested) "已想听" else "想听",
                        active = item.isInterested,
                        accentColor = SoftAmber,
                        onClick = onToggleInterested
                    )
                    QuickActionCircle(
                        icon = Icons.Default.CalendarMonth,
                        label = if (item.calendarAdded) "已加日历" else "加日历",
                        active = item.calendarAdded,
                        accentColor = MintGreen,
                        onClick = {
                            if (SystemIntents.addLectureToCalendar(context, lecture)) {
                                onCalendarAdded()
                            } else {
                                onToast("未找到系统日历")
                            }
                        }
                    )
                    if (lecture.posterUrl.isNotBlank()) {
                        val hasSchedule = lecture.eventTime.isNotBlank() && lecture.location.isNotBlank()
                        QuickActionCircle(
                            icon = Icons.Default.AutoAwesome,
                            label = when {
                                isBusy -> "识别中"
                                hasSchedule -> "AI重读"
                                else -> "AI读海报"
                            },
                            active = hasByokKey,
                            onClick = {
                                if (!isBusy) onParsePosterAi()
                            }
                        )
                    }
                    QuickActionCircle(
                        icon = Icons.Default.OpenInBrowser,
                        label = "看官网",
                        onClick = { SystemIntents.openUrl(context, lecture.sourceUrl) }
                    )
                }

                Spacer(Modifier.height(6.dp))

                // 4. 极简干净的讲座信息卡片
                GlassCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        DetailInfoRow(
                            icon = Icons.Default.Person,
                            label = "主讲人",
                            value = lecture.speaker.ifBlank { "见上方海报" }
                        )
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                        DetailInfoRow(
                            icon = Icons.Default.Event,
                            label = "开讲时间",
                            value = lecture.eventTime.ifBlank { "请查看上方高清海报" }
                        )
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                        DetailInfoRow(
                            icon = Icons.Default.LocationOn,
                            label = "讲座地点",
                            value = lecture.location.ifBlank { "湘潭大学法学学部（详见海报）" }
                        )
                        if (lecture.meetingId.isNotBlank()) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    DetailInfoRow(
                                        icon = Icons.Default.Videocam,
                                        label = "腾讯会议",
                                        value = lecture.meetingId
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer)
                                        .bounceClickable(haptic = true) {
                                            SystemIntents.copyToClipboard(context, "腾讯会议号", lecture.meetingId)
                                            onToast("已复制会议号")
                                        }
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.ContentCopy, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                                        Spacer(Modifier.width(4.dp))
                                        Text("复制", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                    }
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "发布于 ${lecture.publishDate} · 湘潭大学法学学部官网",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                )
            }
        }

        // 5. 底部悬浮主操作胶囊按钮
        LiquidGlassSurface(
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            shadowElevation = 16.dp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Button(
                    onClick = onStartCheckin,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(Icons.Default.CameraAlt, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("拍照打卡 · 计入本学年听讲", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }

    if (showZoomPoster && lecture.posterUrl.isNotBlank()) {
        ZoomablePosterOverlay(
            imageUrl = lecture.posterUrl,
            onDismiss = { showZoomPoster = false }
        )
    }
}

@Composable
private fun DetailInfoRow(icon: ImageVector, label: String, value: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f))
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun ZoomablePosterOverlay(imageUrl: String, onDismiss: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val state = rememberTransformableState { zoomChange, panChange, _ ->
        scale = (scale * zoomChange).coerceIn(1f, 4f)
        offset = if (scale > 1f) offset + panChange else Offset.Zero
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.96f))
        ) {
            AsyncImage(
                model = imageUrl,
                contentDescription = "高清海报",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
                    .transformable(state = state)
            )
            GlassCircleIconButton(
                icon = Icons.Default.Close,
                contentDescription = "关闭",
                tint = Color.White,
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(16.dp)
            )
        }
    }
}
