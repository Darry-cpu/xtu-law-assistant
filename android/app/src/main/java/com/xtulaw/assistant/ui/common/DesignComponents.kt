package com.xtulaw.assistant.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xtulaw.assistant.ui.theme.LocalThemeAccent
import com.xtulaw.assistant.ui.theme.MintGreen
import com.xtulaw.assistant.ui.theme.ThemeAccent
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 澎湃 OS / iOS / BiliPai 级丝滑物理弹簧点击修饰符：
 * 按下时柔和缩进 + 轻微透明度呼应 + 细腻水波纹，松手瞬间物理弹簧回弹 + 轻触震动反馈。
 */
fun Modifier.bounceClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.94f,
    haptic: Boolean = false,
    showRipple: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hapticFeedback = LocalHapticFeedback.current

    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.56f,
            stiffness = 520f
        ),
        label = "bounceScale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.90f else 1f,
        animationSpec = tween(110),
        label = "bounceAlpha"
    )

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            this.alpha = alpha
        }
        .clickable(
            interactionSource = interactionSource,
            indication = if (showRipple) ripple(bounded = true) else null,
            enabled = enabled
        ) {
            if (haptic) hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }
}

/**
 * BiliPai 风格液态玻璃胶囊容器：
 * 注入正确的 LocalContentColor 确保深/浅色模式下文字永不变黑；
 * 半透明磨砂渐变底层 + 顶部柔光高光描边 + 轻弥散阴影。
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    shadowElevation: Dp = 14.dp,
    darkAlpha: Float = 0.88f,
    lightAlpha: Float = 0.94f,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val isXtuRed = LocalThemeAccent.current == ThemeAccent.XTU_RED
    val bgBrush = when {
        isDark && isXtuRed -> Brush.verticalGradient(
            listOf(
                Color(0xFF312226).copy(alpha = darkAlpha),
                Color(0xFF1D1417).copy(alpha = (darkAlpha + 0.06f).coerceAtMost(0.96f))
            )
        )
        isDark -> Brush.verticalGradient(
            listOf(
                Color(0xFF282D3B).copy(alpha = darkAlpha),
                Color(0xFF161922).copy(alpha = (darkAlpha + 0.06f).coerceAtMost(0.96f))
            )
        )
        isXtuRed -> Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = lightAlpha),
                Color(0xFFFBF3F2).copy(alpha = lightAlpha)
            )
        )
        else -> Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = lightAlpha),
                Color(0xFFF3F6FB).copy(alpha = lightAlpha)
            )
        )
    }
    val borderBrush = when {
        isDark && isXtuRed -> Brush.verticalGradient(
            listOf(
                Color(0xFFFFD8DC).copy(alpha = 0.22f),
                Color(0xFFFFD8DC).copy(alpha = 0.06f)
            )
        )
        isDark -> Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.22f),
                Color.White.copy(alpha = 0.06f)
            )
        )
        isXtuRed -> Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.98f),
                Color(0xFFE5D2D0).copy(alpha = 0.65f)
            )
        )
        else -> Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.98f),
                Color(0xFFCBD5E1).copy(alpha = 0.55f)
            )
        )
    }
    val shadowTint = if (isDark) {
        Color.Black.copy(alpha = 0.55f)
    } else if (isXtuRed) {
        Color(0xFF4A1016).copy(alpha = 0.12f)
    } else {
        Color.Black.copy(alpha = 0.14f)
    }

    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Box(
            modifier = modifier
                .shadow(
                    elevation = shadowElevation,
                    shape = shape,
                    ambientColor = shadowTint,
                    spotColor = shadowTint
                )
                .clip(shape)
                .background(bgBrush)
                .border(width = 0.8.dp, brush = borderBrush, shape = shape),
            content = content
        )
    }
}

/**
 * 极简圆润柔和卡片（内置正确深浅色文字继承 + 丝滑弹簧微动效）
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val isXtuRed = LocalThemeAccent.current == ThemeAccent.XTU_RED
    val shape = RoundedCornerShape(cornerRadius)
    val bgColor = MaterialTheme.colorScheme.surface
    val borderColor = when {
        isDark && isXtuRed -> Color(0xFFFFD8DC).copy(alpha = 0.09f)
        isDark -> Color.White.copy(alpha = 0.08f)
        isXtuRed -> Color(0xFF7A0812).copy(alpha = 0.07f)
        else -> Color.Black.copy(alpha = 0.045f)
    }
    val cardShadow = if (isXtuRed) Color(0xFF5A141A).copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.06f)

    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Box(
            modifier = modifier
                .shadow(
                    elevation = if (isDark) 0.dp else 4.dp,
                    shape = shape,
                    ambientColor = cardShadow,
                    spotColor = cardShadow
                )
                .clip(shape)
                .background(bgColor)
                .border(0.75.dp, borderColor, shape)
                .then(
                    if (onClick != null) Modifier.bounceClickable(pressedScale = 0.965f, haptic = true, onClick = onClick) else Modifier
                ),
            content = content
        )
    }
}

/**
 * BiliPai 首页同款「真实物理弹簧滑动的液态玻璃分段胶囊」：
 * 点击任意分段时，选中高亮胶囊会真实地以弹簧物理曲线丝滑滑行到目标槽位！
 */
@Composable
fun <T> LiquidSegmentedTabs(
    items: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    tabMinWidth: Dp = 68.dp
) {
    if (items.isEmpty()) return
    val isDark = isSystemInDarkTheme()
    val isXtuRed = LocalThemeAccent.current == ThemeAccent.XTU_RED
    val containerColor = when {
        isDark && isXtuRed -> Color(0xFF21171A)
        isDark -> Color(0xFF171A23)
        isXtuRed -> Color(0xFFF1E6E5)
        else -> Color(0xFFE8ECF3)
    }
    val borderColor = if (isDark) Color.White.copy(alpha = 0.09f) else Color.White.copy(alpha = 0.85f)
    val thumbColor = when {
        isDark && isXtuRed -> Color(0xFF3A252B)
        isDark -> Color(0xFF2B3142)
        else -> Color.White
    }
    val selectedIndex = items.indexOf(selected).coerceAtLeast(0)

    val totalWidth = tabMinWidth * items.size + 8.dp

    BoxWithConstraints(
        modifier = modifier
            .width(totalWidth)
            .height(40.dp)
            .clip(CircleShape)
            .background(containerColor)
            .border(0.75.dp, borderColor, CircleShape)
            .padding(4.dp)
    ) {
        val segmentWidth = maxWidth / items.size
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * selectedIndex,
            animationSpec = spring(
                dampingRatio = 0.72f,
                stiffness = 420f
            ),
            label = "liquidSegSlide"
        )

        // 真实滑行的液态高亮胶囊（lambda offset 仅触发布局阶段，杜绝逐帧重组）
        Box(
            modifier = Modifier
                .offset { IntOffset(indicatorOffset.roundToPx(), 0) }
                .width(segmentWidth)
                .fillMaxHeight()
                .shadow(
                    elevation = if (isDark) 4.dp else 3.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.16f),
                    spotColor = Color.Black.copy(alpha = 0.16f)
                )
                .clip(CircleShape)
                .background(thumbColor)
        )

        // 文字层
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxSize()
        ) {
            items.forEach { item ->
                val isSelected = item == selected
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = tween(220),
                    label = "segText"
                )
                val textScale by animateFloatAsState(
                    targetValue = if (isSelected) 1.03f else 0.98f,
                    animationSpec = spring(dampingRatio = 0.65f, stiffness = 450f),
                    label = "segScale"
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .bounceClickable(pressedScale = 0.93f, haptic = true, showRipple = false) { onSelect(item) }
                ) {
                    Text(
                        text = labelOf(item),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = textColor,
                        maxLines = 1,
                        modifier = Modifier.graphicsLayer(scaleX = textScale, scaleY = textScale)
                    )
                }
            }
        }
    }
}

/**
 * 与「法学征文」二级分段胶囊完全同源的可横向滚动液态玻璃筛选轨道：
 * - 单一常驻悬浮滑块（真实弹簧位移动画 + 宽度平滑过渡），杜绝条件挂载 shadow 导致的闪动；
 * - 固定字重避免切换时文字宽度跳变引发邻近按钮抖动；
 * - 选中边缘项时自动柔和滚入视野。
 */
@Composable
fun <T> LiquidScrollableFilterBar(
    items: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    val isDark = isSystemInDarkTheme()
    val isXtuRed = LocalThemeAccent.current == ThemeAccent.XTU_RED
    val density = LocalDensity.current
    val containerColor = when {
        isDark && isXtuRed -> Color(0xFF21171A)
        isDark -> Color(0xFF171A23)
        isXtuRed -> Color(0xFFF1E6E5)
        else -> Color(0xFFE8ECF3)
    }
    val borderColor = if (isDark) Color.White.copy(alpha = 0.09f) else Color.White.copy(alpha = 0.85f)
    val thumbColor = when {
        isDark && isXtuRed -> Color(0xFF3A252B)
        isDark -> Color(0xFF2B3142)
        else -> Color.White
    }
    val scrollState = rememberScrollState()
    val selectedIndex = items.indexOf(selected).coerceAtLeast(0)

    val itemBounds = remember(items.size) { mutableStateMapOf<Int, Pair<Float, Float>>() }
    var viewportWidthPx by remember { mutableStateOf(0f) }
    val thumbLeft = remember { Animatable(0f) }
    val thumbWidth = remember { Animatable(0f) }
    var hasSnappedOnce by remember { mutableStateOf(false) }

    val targetBounds = itemBounds[selectedIndex]
    LaunchedEffect(selectedIndex, targetBounds) {
        val (targetLeft, targetW) = targetBounds ?: return@LaunchedEffect
        if (targetW <= 0f) return@LaunchedEffect
        if (!hasSnappedOnce) {
            thumbLeft.snapTo(targetLeft)
            thumbWidth.snapTo(targetW)
            hasSnappedOnce = true
        } else {
            val animSpec = spring<Float>(dampingRatio = 0.76f, stiffness = 440f)
            launch { thumbLeft.animateTo(targetLeft, animSpec) }
            launch { thumbWidth.animateTo(targetW, animSpec) }
        }
        // 选中项靠近或超出视野边缘时柔和滚入居中区域
        if (viewportWidthPx > 0f && scrollState.maxValue > 0) {
            val desiredScroll = (targetLeft + targetW / 2f - viewportWidthPx / 2f)
                .roundToInt()
                .coerceIn(0, scrollState.maxValue)
            if (kotlin.math.abs(desiredScroll - scrollState.value) > 24) {
                launch {
                    scrollState.animateScrollTo(
                        desiredScroll,
                        animationSpec = tween(260, easing = FastOutSlowInEasing)
                    )
                }
            }
        }
    }

    Box(
        modifier = modifier
            .height(40.dp)
            .clip(CircleShape)
            .background(containerColor)
            .border(0.75.dp, borderColor, CircleShape)
            .onGloballyPositioned { coords ->
                viewportWidthPx = coords.size.width.toFloat()
            }
            .horizontalScroll(scrollState)
            .padding(4.dp)
    ) {
        Box(modifier = Modifier.fillMaxHeight()) {
            // 单一常驻滑行液态高亮胶囊（首帧即绘制且绝不随选中状态拆装 shadow 节点）
            val drawLeft = if (hasSnappedOnce) thumbLeft.value else (targetBounds?.first ?: 0f)
            val drawWidth = if (hasSnappedOnce) thumbWidth.value else (targetBounds?.second ?: 0f)
            if (drawWidth > 0f) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset(drawLeft.roundToInt(), 0) }
                        .width(with(density) { drawWidth.toDp() })
                        .fillMaxHeight()
                        .shadow(
                            elevation = if (isDark) 4.dp else 3.dp,
                            shape = CircleShape,
                            ambientColor = Color.Black.copy(alpha = 0.16f),
                            spotColor = Color.Black.copy(alpha = 0.16f)
                        )
                        .clip(CircleShape)
                        .background(thumbColor)
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.fillMaxHeight()
            ) {
                items.forEachIndexed { index, item ->
                    val isSelected = index == selectedIndex
                    val textColor by animateColorAsState(
                        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = tween(200),
                        label = "scrollSegText"
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxHeight()
                            .onGloballyPositioned { coords ->
                                val left = coords.positionInParent().x
                                val width = coords.size.width.toFloat()
                                val prev = itemBounds[index]
                                if (prev == null || prev.first != left || prev.second != width) {
                                    itemBounds[index] = left to width
                                }
                            }
                            .clip(CircleShape)
                            .bounceClickable(pressedScale = 0.94f, haptic = true, showRipple = false) {
                                onSelect(item)
                            }
                            .padding(horizontal = 14.dp)
                    ) {
                        Text(
                            text = labelOf(item),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = textColor,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * 与「法学征文」CleanCfpCard 完全一致的左侧圆角状态/日期方块：
 * 统一用于法学征文、每日论文、通知公告、规章制度四类二级列表卡片，形成高度一致的视觉节奏。
 */
@Composable
fun CardAccentTile(
    primaryText: String,
    secondaryText: String,
    containerColor: Color,
    contentColor: Color,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val primarySize = when {
        primaryText.length >= 5 -> if (compact) 12.5.sp else 13.5.sp
        primaryText.length >= 4 -> if (compact) 14.sp else 15.5.sp
        else -> if (compact) 15.sp else 17.sp
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .size(width = if (compact) 58.dp else 64.dp, height = if (compact) 64.dp else 68.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(containerColor)
            .padding(horizontal = 4.dp)
    ) {
        Text(
            text = primaryText,
            fontSize = primarySize,
            fontWeight = FontWeight.Bold,
            color = contentColor,
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = secondaryText,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = contentColor.copy(alpha = 0.85f),
            maxLines = 1
        )
    }
}

/**
 * 圆形液态玻璃图标按钮
 */
@Composable
fun GlassCircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    size: Dp = 40.dp
) {
    LiquidGlassSurface(
        shape = CircleShape,
        shadowElevation = 6.dp,
        modifier = modifier
            .size(size)
            .bounceClickable(pressedScale = 0.86f, haptic = true, onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier
                .size(20.dp)
                .align(Alignment.Center)
        )
    }
}

/**
 * BiliPai 详情页同款「圆形快捷动作按钮」—— 选中时带 Q 弹缩放动效
 */
@Composable
fun QuickActionCircle(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val circleBg by animateColorAsState(
        targetValue = when {
            active -> accentColor.copy(alpha = if (isDark) 0.26f else 0.14f)
            isDark -> Color(0xFF1F2330)
            else -> Color(0xFFEEF1F7)
        },
        animationSpec = tween(220),
        label = "actionBg"
    )
    val iconTint by animateColorAsState(
        targetValue = if (active) accentColor else MaterialTheme.colorScheme.onSurface,
        animationSpec = tween(220),
        label = "actionTint"
    )
    val activePop by animateFloatAsState(
        targetValue = if (active) 1.08f else 1f,
        animationSpec = spring(dampingRatio = 0.52f, stiffness = 460f),
        label = "actionPop"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.bounceClickable(pressedScale = 0.86f, haptic = true, showRipple = false, onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .graphicsLayer(scaleX = activePop, scaleY = activePop)
                .clip(CircleShape)
                .background(circleBg)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(22.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

/**
 * BiliPai 外观设置同款 iOS 丝滑绿色弹簧开关
 */
@Composable
fun IosPillSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val trackColor by animateColorAsState(
        targetValue = when {
            checked -> MintGreen
            isDark -> Color(0xFF2E3240)
            else -> Color(0xFFD5D9E2)
        },
        animationSpec = tween(220),
        label = "switchTrack"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = spring(
            dampingRatio = 0.62f,
            stiffness = 460f
        ),
        label = "switchThumb"
    )
    val haptic = LocalHapticFeedback.current

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .width(50.dp)
            .height(30.dp)
            .clip(CircleShape)
            .background(trackColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            }
    ) {
        Box(
            modifier = Modifier
                .offset { IntOffset(thumbOffset.roundToPx(), 0) }
                .size(26.dp)
                .shadow(3.dp, CircleShape)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

/**
 * 标识当前页面是否承载于平板居中悬浮玻璃浮窗（Sheet）中，用于避免二级页面叠加重复的 statusBars/navigationBars 内边距。
 */
val LocalIsTabletSheet = staticCompositionLocalOf { false }

/** 仅在非平板居中浮窗（即手机全屏页）时叠加状态栏内边距，平板浮窗内部给轻量留白 */
fun Modifier.adaptiveStatusBarsPadding(sheetTopPadding: Dp = 6.dp): Modifier = composed {
    if (LocalIsTabletSheet.current) this.padding(top = sheetTopPadding) else this.statusBarsPadding()
}

/** 仅在非平板居中浮窗时叠加底部导航栏内边距，平板浮窗内部避免底部过大空隙 */
fun Modifier.adaptiveNavigationBarsPadding(sheetBottomPadding: Dp = 6.dp): Modifier = composed {
    if (LocalIsTabletSheet.current) this.padding(bottom = sheetBottomPadding) else this.navigationBarsPadding()
}

/**
 * 澎湃 OS / iOS 级沉浸式二级页物理弹簧转场容器：
 * - 手机端：全屏侧滑推入；
 * - 平板宽屏端：居中悬浮圆角液态玻璃大浮窗（支持点击外围蒙层柔顺关闭，最佳阅读宽度比例不拉伸）。
 */
@Composable
fun SmoothOverlayPage(
    visible: Boolean,
    isWideScreen: Boolean = false,
    maxSheetWidth: Dp = 680.dp,
    onDismiss: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val isDark = isSystemInDarkTheme()
    if (!isWideScreen) {
        val springSlide = spring<IntOffset>(
            dampingRatio = 0.88f,
            stiffness = 380f
        )
        AnimatedVisibility(
            visible = visible,
            enter = slideInHorizontally(
                initialOffsetX = { it },
                animationSpec = springSlide
            ) + fadeIn(animationSpec = tween(200, easing = FastOutSlowInEasing)),
            exit = slideOutHorizontally(
                targetOffsetX = { it },
                animationSpec = spring(dampingRatio = 0.92f, stiffness = 420f)
            ) + fadeOut(animationSpec = tween(180))
        ) {
            Surface(
                color = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.onBackground,
                shadowElevation = 24.dp,
                modifier = Modifier.fillMaxSize()
            ) {
                content()
            }
        }
    } else {
        AnimatedVisibility(
            visible = visible,
            enter = scaleIn(
                initialScale = 0.93f,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f)
            ) + fadeIn(animationSpec = tween(210, easing = FastOutSlowInEasing)),
            exit = scaleOut(
                targetScale = 0.95f,
                animationSpec = tween(170, easing = FastOutSlowInEasing)
            ) + fadeOut(animationSpec = tween(160))
        ) {
            val sheetShape = RoundedCornerShape(28.dp)
            val sheetBorder = if (isDark) {
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.18f), Color.White.copy(alpha = 0.06f))
                )
            } else {
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.95f), Color(0xFFCBD5E1).copy(alpha = 0.55f))
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = onDismiss != null
                    ) { onDismiss?.invoke() }
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 18.dp)
            ) {
                Surface(
                    shape = sheetShape,
                    color = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                    shadowElevation = 28.dp,
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth()
                        .widthIn(max = maxSheetWidth)
                        .border(0.85.dp, sheetBorder, sheetShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                ) {
                    CompositionLocalProvider(LocalIsTabletSheet provides true) {
                        content()
                    }
                }
            }
        }
    }
}

/**
 * 极简柔软状态胶囊徽章
 */
@Composable
fun SoftPillBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(containerColor)
            .padding(horizontal = 9.dp, vertical = 3.5.dp)
    ) {
        Text(
            text = text,
            color = contentColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

enum class ToastTone { INFO, SUCCESS, ERROR }

data class FloatingToastData(
    val id: Long = System.nanoTime(),
    val message: String,
    val tone: ToastTone = ToastTone.INFO
)

/**
 * 彻底替代丑陋黑方框 Snackbar 的「灵动岛风格顶部液态玻璃胶囊 Toast」：
 * 物理弹簧从顶部弹落，全圆角毛玻璃 + 语义彩色状态圆标，不挡输入框、不排队卡死。
 */
@Composable
fun FloatingGlassToastHost(
    toast: FloatingToastData?,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val dotColor = when (toast?.tone) {
        ToastTone.SUCCESS -> MintGreen
        ToastTone.ERROR -> Color(0xFFFF453A)
        else -> MaterialTheme.colorScheme.primary
    }

    AnimatedVisibility(
        visible = toast != null,
        enter = androidx.compose.animation.slideInVertically(
            initialOffsetY = { -it * 2 },
            animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f)
        ) + scaleIn(
            initialScale = 0.86f,
            animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f)
        ) + fadeIn(tween(180)),
        exit = androidx.compose.animation.slideOutVertically(
            targetOffsetY = { -it * 2 },
            animationSpec = tween(220, easing = FastOutSlowInEasing)
        ) + scaleOut(
            targetScale = 0.90f,
            animationSpec = tween(200)
        ) + fadeOut(tween(160)),
        modifier = modifier
    ) {
        if (toast != null) {
            LiquidGlassSurface(
                shape = CircleShape,
                shadowElevation = 18.dp,
                darkAlpha = 0.94f,
                lightAlpha = 0.96f,
                modifier = Modifier.padding(horizontal = 24.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Text(
                        text = toast.message,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = if (isDark) Color(0xFFF3F4F6) else Color(0xFF151922),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * 豆包 / iOS / BiliPai 同款「顶部渐进式滑动毛玻璃模糊顶栏」：
 * - 列表内容全屏铺底从顶栏背后自然滑过，彻底告别生硬的水平截断线；
 * - Android 12+ 启用硬件加速 `HazeProgressive.verticalGradient` 真实高斯模糊（从顶缘 100% 平滑渐隐至底缘 0%），
 *   低版本优雅降级为同色系渐进柔雾，同时自动适配「湘水蓝 / 湘大红」及深浅色模式。
 */
@Composable
fun FloatingBlurredTopHeader(
    hazeState: HazeState,
    isScrolled: Boolean,
    onHeightMeasured: (Dp) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val density = LocalDensity.current
    val isDark = isSystemInDarkTheme()
    val bg = MaterialTheme.colorScheme.background
    val scrollProgress by animateFloatAsState(
        targetValue = if (isScrolled) 1f else 0f,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "topHeaderBlurProgress"
    )
    val topAlpha = if (isDark) 0.72f + 0.14f * scrollProgress else 0.78f + 0.12f * scrollProgress
    val midAlpha = if (isDark) 0.48f + 0.14f * scrollProgress else 0.56f + 0.14f * scrollProgress

    val hazeStyle = remember(bg, isDark, isScrolled) {
        HazeStyle(
            backgroundColor = bg,
            tint = HazeTint(bg.copy(alpha = if (isDark) 0.36f else 0.42f)),
            blurRadius = if (isScrolled) 18.dp else 10.dp,
            noiseFactor = 0f
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { size ->
                val measured = with(density) { size.height.toDp() }
                if (measured > 0.dp) onHeightMeasured(measured)
            }
            .hazeEffect(state = hazeState, style = hazeStyle) {
                progressive = HazeProgressive.verticalGradient(
                    startIntensity = 1f,
                    endIntensity = 0f,
                    preferPerformance = true
                )
            }
            .background(
                Brush.verticalGradient(
                    0.0f to bg.copy(alpha = topAlpha),
                    0.70f to bg.copy(alpha = midAlpha),
                    0.92f to bg.copy(alpha = 0.14f * scrollProgress),
                    1.0f to Color.Transparent
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(bottom = 10.dp),
            content = content
        )
    }
}

/**
 * 信息流界面「一键回到顶部」极简悬浮圆形液态玻璃按钮（复刻豆包底部居中极简圆钮）：
 * - 列表向下滚动超过阈值后弹簧弹出，悬浮于底部 Dock 正上方居中（平板端居中于底缘）；
 * - 轻点伴随细腻轻震与弹簧缩放，平滑滚回信息流顶部后自动收起隐藏。
 */
@Composable
fun ScrollToTopGlassButton(
    visible: Boolean,
    isWideScreen: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            initialOffsetY = { it / 2 },
            animationSpec = spring(dampingRatio = 0.68f, stiffness = 460f)
        ) + scaleIn(
            initialScale = 0.72f,
            animationSpec = spring(dampingRatio = 0.64f, stiffness = 460f)
        ) + fadeIn(tween(180)),
        exit = slideOutVertically(
            targetOffsetY = { it / 2 },
            animationSpec = tween(170, easing = FastOutSlowInEasing)
        ) + scaleOut(
            targetScale = 0.76f,
            animationSpec = tween(160)
        ) + fadeOut(tween(150)),
        modifier = modifier
            .navigationBarsPadding()
            .padding(bottom = if (isWideScreen) 24.dp else 92.dp)
    ) {
        LiquidGlassSurface(
            shape = CircleShape,
            shadowElevation = 12.dp,
            darkAlpha = 0.92f,
            lightAlpha = 0.96f,
            modifier = Modifier
                .size(42.dp)
                .bounceClickable(pressedScale = 0.86f, haptic = true, showRipple = false, onClick = onClick)
        ) {
            Icon(
                imageVector = Icons.Rounded.ArrowUpward,
                contentDescription = "回到顶部",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(20.dp)
            )
        }
    }
}
