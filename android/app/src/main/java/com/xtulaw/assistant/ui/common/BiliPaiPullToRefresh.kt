package com.xtulaw.assistant.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.xtulaw.assistant.ui.theme.MintGreen
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * BiliPai 风格渐近橡皮筋阻尼映射：
 * `d(x) = (x * c * maxOffset) / (x * c + maxOffset)`
 * 起手轻盈跟手，随拉伸加深平滑增阻，永不硬撞墙。
 */
internal fun rubberBandDistance(
    rawDistance: Float,
    maxOffset: Float,
    coefficient: Float = 0.55f
): Float {
    if (!rawDistance.isFinite() || !maxOffset.isFinite() || !coefficient.isFinite()) return 0f
    if (rawDistance <= 0f || maxOffset <= 0f || coefficient <= 0f) return 0f
    val scaled = rawDistance * coefficient
    return (scaled * maxOffset) / (scaled + maxOffset)
}

/**
 * 列表内容随下拉手势柔和下移的物理目标位移（dp）：
 * - 拉动中：使用渐近橡皮筋曲线，在顶部优雅展开指示器空间；
 * - 刷新中：平稳悬停于 58dp，让液态玻璃刷新胶囊自然居中，不遮挡首张卡片；
 * - 完成态：短暂停留 54dp 展示「刷新完成」勾选反馈后平滑回弹归零。
 */
internal fun resolvePullContentOffsetDp(
    distanceFraction: Float,
    isRefreshing: Boolean,
    showingCompleted: Boolean
): Float {
    if (isRefreshing) return 58f
    if (showingCompleted) return 54f
    if (!distanceFraction.isFinite() || distanceFraction <= 0f) return 0f
    return rubberBandDistance(
        rawDistance = distanceFraction * 155f,
        maxOffset = 132f,
        coefficient = 0.75f
    )
}

/**
 * 连续下拉弧线扫角（借鉴 BiliPai `AppPullRefreshIndicator`）：
 * 拉距 0..1 连续生长至 280°，越过阈值后以橡皮筋张力渐近逼近 305°，刷新态保持 270°。
 */
internal fun resolvePullArcSweepDegrees(
    distanceFraction: Float,
    isRefreshing: Boolean
): Float {
    if (isRefreshing) return 270f
    if (!distanceFraction.isFinite() || distanceFraction <= 0f) return 0f
    if (distanceFraction <= 1f) return 280f * distanceFraction
    return 280f + rubberBandDistance(
        rawDistance = (distanceFraction - 1f) * 45f,
        maxOffset = 25f
    )
}

/**
 * 指示器缩放曲线：
 * 拉动过程从 0.76x 柔和舒展至 1.0x，越过阈值轻度蓄力微胀至 < 1.05x（克制不浮夸）。
 */
internal fun resolvePullIndicatorScale(
    distanceFraction: Float,
    isRefreshing: Boolean,
    showingCompleted: Boolean
): Float {
    if (showingCompleted) return 1.02f
    if (isRefreshing) return 1f
    if (!distanceFraction.isFinite() || distanceFraction <= 0f) return 0.76f
    if (distanceFraction <= 1f) return 0.76f + 0.24f * distanceFraction
    return 1f + rubberBandDistance(
        rawDistance = (distanceFraction - 1f) * 0.12f,
        maxOffset = 0.05f
    )
}

/**
 * 指示器胶囊纵向锚点（借鉴 BiliPai `resolvePullIndicatorTranslationY`）：
 * 始终在顶栏与下移列表之间的空隙垂直居中，未展开足够高度时从顶缘平滑滑出。
 */
internal fun resolvePullIndicatorTranslationYPx(
    contentOffsetPx: Float,
    pillHeightPx: Float,
    minGapPx: Float
): Float {
    if (contentOffsetPx <= 0f) return -pillHeightPx
    if (contentOffsetPx < pillHeightPx + minGapPx) {
        return contentOffsetPx - pillHeightPx - minGapPx * 0.5f
    }
    val centered = (contentOffsetPx - pillHeightPx) / 2f
    val maxAllowed = (contentOffsetPx - pillHeightPx - minGapPx).coerceAtLeast(0f)
    return minOf(centered, maxAllowed)
}

private enum class PullPhase { IDLE, PULLING, READY, REFRESHING, COMPLETED }

/**
 * 借鉴 BiliPai（jay3-yy/BiliPai）动效架构打造的液态玻璃弹性下拉刷新容器：
 * 1. **内容跟手下移 + 阻尼弹簧回弹**：借助 `Animatable` + `snapshotFlow` + `graphicsLayer` 零重组驱动列表下移与回弹；
 * 2. **单一绘制节点连续弧线**：下拉张力弧线与刷新旋转弧线共用同一 `drawBehind` 节点，松手零闪跳、静默零开销；
 * 3. **越界微震动反馈**：跨过触发阈值瞬间给予细腻线性马达轻震 + 文案平滑翻转；
 * 4. **刷新完成勾选态**：刷新成功后胶囊原地过渡为薄荷绿「✓ 刷新完成」停留半拍再丝滑收起。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BiliPaiPullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    lastRefreshSucceeded: Boolean = true,
    pullingText: String = "下拉刷新",
    releaseText: String = "松手刷新",
    refreshingText: String = "正在刷新…",
    completedText: String = "刷新完成",
    threshold: Dp = 76.dp,
    indicatorTopOffset: Dp = 0.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val state = rememberPullToRefreshState()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    // 刷新成功后的短暂「✓ 刷新完成」优雅收尾态
    var showingCompleted by remember { mutableStateOf(false) }
    var wasRefreshing by remember { mutableStateOf(false) }
    LaunchedEffect(isRefreshing) {
        if (isRefreshing) {
            wasRefreshing = true
            showingCompleted = false
        } else if (wasRefreshing) {
            wasRefreshing = false
            if (lastRefreshSucceeded) {
                showingCompleted = true
                delay(480L)
                showingCompleted = false
            }
        }
    }

    // 跨过下拉触发阈值瞬间给予一次细腻轻震反馈（借鉴 BiliPai AppHapticScene.REFRESH）
    LaunchedEffect(state, isRefreshing) {
        var armed = false
        snapshotFlow {
            !isRefreshing && !state.isAnimating && state.distanceFraction >= 1f
        }.distinctUntilChanged().collect { overThreshold ->
            if (overThreshold && !armed) {
                armed = true
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            } else if (!overThreshold) {
                armed = false
            }
        }
    }

    // 仅在协程中采样拉距与阶段，驱动图形层位移，杜绝逐帧触发内容区重组（借鉴 BiliPai HomePullRefreshMotion）
    val contentOffsetDp = rememberPullContentOffsetDp(
        state = state,
        isRefreshing = isRefreshing,
        showingCompleted = showingCompleted
    )

    Box(
        modifier = modifier
            .clipToBounds()
            .pullToRefresh(
                state = state,
                isRefreshing = isRefreshing,
                onRefresh = onRefresh,
                threshold = threshold
            )
    ) {
        // 列表内容层：跟手橡皮筋下移 + 阻尼弹簧丝滑归位
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = contentOffsetDp.value * density.density
                },
            content = content
        )

        // 悬浮液态玻璃刷新胶囊（垂直居中于展开空隙，静止时完全隐藏零开销）
        BiliPaiPullRefreshPillIndicator(
            state = state,
            isRefreshing = isRefreshing,
            showingCompleted = showingCompleted,
            contentOffsetDp = contentOffsetDp,
            indicatorTopOffset = indicatorTopOffset,
            pullingText = pullingText,
            releaseText = releaseText,
            refreshingText = refreshingText,
            completedText = completedText,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .zIndex(2f)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun rememberPullContentOffsetDp(
    state: PullToRefreshState,
    isRefreshing: Boolean,
    showingCompleted: Boolean
): State<Float> {
    val offsetDp = remember(state) { Animatable(0f) }
    val reboundSpring = remember {
        spring<Float>(
            dampingRatio = 0.88f,
            stiffness = 440f
        )
    }
    LaunchedEffect(state, isRefreshing, showingCompleted) {
        var animJob: Job? = null
        snapshotFlow {
            val fraction = state.distanceFraction
            val stateAnimating = state.isAnimating
            val target = resolvePullContentOffsetDp(
                distanceFraction = fraction,
                isRefreshing = isRefreshing,
                showingCompleted = showingCompleted
            )
            // 手指实时拖拽时 1:1 跟手贴合，松手/刷新/归位阶段全部走平滑弹簧
            val snap = !isRefreshing && !showingCompleted && !stateAnimating && fraction > 0f
            target to snap
        }.collect { (target, snap) ->
            animJob?.cancel()
            animJob = launch {
                if (snap) {
                    offsetDp.snapTo(target)
                } else {
                    offsetDp.animateTo(target, reboundSpring)
                }
            }
        }
    }
    return offsetDp.asState()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BiliPaiPullRefreshPillIndicator(
    state: PullToRefreshState,
    isRefreshing: Boolean,
    showingCompleted: Boolean,
    contentOffsetDp: State<Float>,
    indicatorTopOffset: Dp,
    pullingText: String,
    releaseText: String,
    refreshingText: String,
    completedText: String,
    modifier: Modifier = Modifier
) {
    val fraction = state.distanceFraction
    val phase = when {
        isRefreshing -> PullPhase.REFRESHING
        showingCompleted -> PullPhase.COMPLETED
        fraction >= 1f && !state.isAnimating -> PullPhase.READY
        fraction > 0.04f -> PullPhase.PULLING
        else -> PullPhase.IDLE
    }

    // 用 derivedStateOf 隔离布尔可见性阈值，杜绝弹簧滑行期间 120fps 逐帧触发组合重组
    val isVisiblyOpen by remember(contentOffsetDp) {
        derivedStateOf { contentOffsetDp.value > 0.5f }
    }
    if (phase == PullPhase.IDLE && !isVisiblyOpen) return

    val accentColor = MaterialTheme.colorScheme.primary
    val secondaryTextColor = MaterialTheme.colorScheme.onSurfaceVariant

    var lastVisibleLabel by remember { mutableStateOf(pullingText) }
    var lastWasCompleted by remember { mutableStateOf(false) }
    val labelText = when (phase) {
        PullPhase.PULLING -> pullingText
        PullPhase.READY -> releaseText
        PullPhase.REFRESHING -> refreshingText
        PullPhase.COMPLETED -> completedText
        PullPhase.IDLE -> lastVisibleLabel
    }
    if (phase != PullPhase.IDLE) {
        lastVisibleLabel = labelText
        lastWasCompleted = (phase == PullPhase.COMPLETED)
    }
    val renderCompletedIcon = showingCompleted || (phase == PullPhase.IDLE && lastWasCompleted)
    val labelColor by animateColorAsState(
        targetValue = when {
            phase == PullPhase.READY -> accentColor
            phase == PullPhase.COMPLETED || renderCompletedIcon -> MintGreen
            phase == PullPhase.REFRESHING -> MaterialTheme.colorScheme.onSurface
            else -> secondaryTextColor
        },
        animationSpec = tween(180),
        label = "pullLabelColor"
    )

    // 仅在 isRefreshing 期间挂载旋转动画，静默态零帧预算消耗
    val spinAngleState: State<Float>? = if (isRefreshing) {
        val infinite = rememberInfiniteTransition(label = "bilipai_refresh_spin")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 780, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "bilipai_refresh_angle"
        )
    } else {
        null
    }

    // 刷新完成时的薄荷绿勾选描边生长进度（在收起滑回阶段也保持勾选完整显示，杜绝空胶囊闪烁）
    val checkProgress by animateFloatAsState(
        targetValue = if (renderCompletedIcon) 1f else 0f,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "pullCheckProgress"
    )

    val pillHeightDp = 36.dp
    val minGapDp = 8.dp
    val density = LocalDensity.current
    // 复用 Path 与 PathMeasure，杜绝 drawBehind 动画期间逐帧内存分配
    val fullCheckPath = remember { Path() }
    val partialCheckPath = remember { Path() }
    val checkPathMeasure = remember { PathMeasure() }

    LiquidGlassSurface(
        shape = CircleShape,
        shadowElevation = 8.dp,
        darkAlpha = 0.90f,
        lightAlpha = 0.95f,
        modifier = modifier
            .height(pillHeightDp)
            .graphicsLayer {
                val offsetPx = contentOffsetDp.value * density.density
                val pillHeightPx = pillHeightDp.toPx()
                val minGapPx = minGapDp.toPx()
                val topOffsetPx = indicatorTopOffset.toPx()
                translationY = topOffsetPx + resolvePullIndicatorTranslationYPx(
                    contentOffsetPx = offsetPx,
                    pillHeightPx = pillHeightPx,
                    minGapPx = minGapPx
                )
                val visibleProgress = (offsetPx / (pillHeightPx * 0.95f)).coerceIn(0f, 1f)
                alpha = visibleProgress
                val scale = resolvePullIndicatorScale(
                    distanceFraction = state.distanceFraction,
                    isRefreshing = isRefreshing,
                    showingCompleted = showingCompleted
                )
                scaleX = scale
                scaleY = scale
            }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
        ) {
            // 单一绘制节点：下拉弧线 -> 松手旋转 -> 完成勾选无缝衔接，彻底消除组件切换闪跳
            Spacer(
                modifier = Modifier
                    .size(18.dp)
                    .drawBehind {
                        val strokeWidth = 2.2.dp.toPx()
                        val diameter = size.minDimension - strokeWidth
                        val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                        val arcSize = Size(diameter, diameter)
                        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)

                        if (renderCompletedIcon && checkProgress > 0f) {
                            // 薄荷绿柔光圆环 + 动态手绘勾选路径
                            drawArc(
                                color = MintGreen.copy(alpha = 0.22f),
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = stroke
                            )
                            val w = size.width
                            val h = size.height
                            fullCheckPath.reset()
                            fullCheckPath.moveTo(w * 0.24f, h * 0.52f)
                            fullCheckPath.lineTo(w * 0.44f, h * 0.72f)
                            fullCheckPath.lineTo(w * 0.78f, h * 0.32f)
                            checkPathMeasure.setPath(fullCheckPath, false)
                            partialCheckPath.reset()
                            checkPathMeasure.getSegment(0f, checkPathMeasure.length * checkProgress, partialCheckPath, true)
                            drawPath(
                                path = partialCheckPath,
                                color = MintGreen,
                                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        } else {
                            val currentFraction = state.distanceFraction
                            if (!isRefreshing && currentFraction <= 0.01f) return@drawBehind

                            // 底轨淡环
                            drawArc(
                                color = accentColor.copy(alpha = 0.16f),
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = stroke
                            )
                            val sweep = resolvePullArcSweepDegrees(currentFraction, isRefreshing)
                            val startAngle = if (isRefreshing) {
                                -90f + (spinAngleState?.value ?: 0f)
                            } else {
                                -90f + currentFraction.coerceAtLeast(0f) * 125f
                            }
                            drawArc(
                                color = accentColor,
                                startAngle = startAngle,
                                sweepAngle = sweep,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = stroke
                            )
                        }
                    }
            )

            AnimatedContent(
                targetState = labelText,
                transitionSpec = {
                    (fadeIn(tween(150)) + slideInVertically(tween(170)) { it / 3 })
                        .togetherWith(fadeOut(tween(110)) + slideOutVertically(tween(130)) { -it / 3 })
                },
                label = "pullHintText"
            ) { text ->
                if (text.isNotEmpty()) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (phase == PullPhase.READY || phase == PullPhase.COMPLETED) {
                            FontWeight.SemiBold
                        } else {
                            FontWeight.Medium
                        },
                        color = labelColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
