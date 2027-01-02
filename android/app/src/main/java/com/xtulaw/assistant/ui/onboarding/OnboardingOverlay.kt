package com.xtulaw.assistant.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Swipe
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.xtulaw.assistant.R
import com.xtulaw.assistant.ui.common.GlassCard
import com.xtulaw.assistant.ui.common.SoftPillBadge
import com.xtulaw.assistant.ui.common.SystemIntents
import com.xtulaw.assistant.ui.common.bounceClickable
import com.xtulaw.assistant.ui.theme.LocalThemeAccent
import com.xtulaw.assistant.ui.theme.MintGreen
import com.xtulaw.assistant.ui.theme.SoftAmber
import com.xtulaw.assistant.ui.theme.ThemeAccent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 4 页沉浸式新手引导动画（自动适配「湘水蓝 / 湘大红」双主题配色，可随时在「设置」中重看）：
 * 第 1 页：三栏左右横滑切换 + 湘水蓝/湘大红双主题 + 讲座/院务同步
 * 第 2 页：讲座页右上角「学年 8 次集章拍照打卡」与一键导出证明材料包
 * 第 3 页：法学征文微信秒录 + 74 本核心期刊「每日论文」纯阅读与引注复制
 * 第 4 页：普通免配置版 vs 进阶 API 增强（同步北大法宝 MCP 实时论文推送 + 元宝搜索 + 智谱 AI + 室友口令）
 */
@Composable
fun OnboardingOverlay(
    visible: Boolean,
    onFinish: (jumpToApiConfig: Boolean) -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(260)) + scaleIn(initialScale = 0.96f, animationSpec = tween(300, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(240)) + scaleOut(targetScale = 1.03f, animationSpec = tween(240))
    ) {
        BackHandler { onFinish(false) }

        val pagerState = rememberPagerState(pageCount = { 4 })
        val scope = rememberCoroutineScope()
        val isDark = isSystemInDarkTheme()
        val isXtuRed = LocalThemeAccent.current == ThemeAccent.XTU_RED
        val isLastPage = pagerState.currentPage == 3

        val bgBrush = when {
            isDark && isXtuRed -> Brush.verticalGradient(listOf(Color(0xFF241115), Color(0xFF110C0D)))
            isDark -> Brush.verticalGradient(listOf(Color(0xFF0C1220), Color(0xFF0A0B0E)))
            isXtuRed -> Brush.verticalGradient(listOf(Color(0xFFFCECED), Color(0xFFFAF6F5)))
            else -> Brush.verticalGradient(listOf(Color(0xFFEAF5FF), Color(0xFFF6F8FC)))
        }

        Surface(
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(bgBrush)
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 600.dp)
                        .align(Alignment.Center)
                ) {
                    // 顶栏：步骤编号 + 跳过按钮
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp)
                    ) {
                        SoftPillBadge(
                            text = "新手指南 ${pagerState.currentPage + 1} / 4",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        TextButton(onClick = { onFinish(false) }) {
                            Text("跳过", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    // 中间 4 页可滑动演示舞台
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) { page ->
                        when (page) {
                            0 -> SlideWelcomeLectures()
                            1 -> SlideAcademicCheckin()
                            2 -> SlideCfpAndDailyPapers()
                            else -> SlideApiSetupGuide()
                        }
                    }

                    // 底部伸缩胶囊指示点 + 操作按钮
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 20.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            repeat(4) { idx ->
                                val selected = pagerState.currentPage == idx
                                val dotWidth by animateDpAsState(
                                    targetValue = if (selected) 26.dp else 8.dp,
                                    animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f),
                                    label = "dotWidth"
                                )
                                val dotColor by animateColorAsState(
                                    targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    animationSpec = tween(220),
                                    label = "dotColor"
                                )
                                Box(
                                    modifier = Modifier
                                        .height(8.dp)
                                        .width(dotWidth)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                            }
                        }

                        AnimatedContent(
                            targetState = isLastPage,
                            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                            label = "onboardingBottomCta"
                        ) { last ->
                            if (last) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Button(
                                        onClick = { onFinish(false) },
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(50.dp)
                                    ) {
                                        Icon(Icons.Default.CheckCircle, null, Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("免配置直接开始使用（推荐）", style = MaterialTheme.typography.labelLarge)
                                    }
                                    OutlinedButton(
                                        onClick = { onFinish(true) },
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(46.dp)
                                    ) {
                                        Icon(Icons.Default.Key, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("进阶：配置北大法宝 / 元宝 / AI 密钥", style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            } else {
                                Button(
                                    onClick = {
                                        scope.launch {
                                            pagerState.animateScrollToPage((pagerState.currentPage + 1).coerceAtMost(3))
                                        }
                                    },
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                ) {
                                    Text("下一步", style = MaterialTheme.typography.labelLarge)
                                    Spacer(Modifier.width(6.dp))
                                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 第 1 页：湘大法学讲座雷达 + 左右横滑切换 & 湘水蓝/湘大红双主题
 */
@Composable
private fun SlideWelcomeLectures() {
    val infinite = rememberInfiniteTransition(label = "radarPulse")
    val pulseScale by infinite.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.65f,
        animationSpec = infiniteRepeatable(tween(2000, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "pulseScale"
    )
    val pulseAlpha by infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(2000, easing = LinearEasing), RepeatMode.Restart),
        label = "pulseAlpha"
    )
    val floatOffset by infinite.animateFloat(
        initialValue = -5f,
        targetValue = 5f,
        animationSpec = infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "floatY"
    )
    val primary = MaterialTheme.colorScheme.primary

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(200.dp)) {
            Box(
                modifier = Modifier
                    .size(110.dp)
                    .graphicsLayer(scaleX = pulseScale, scaleY = pulseScale, alpha = pulseAlpha)
                    .clip(CircleShape)
                    .background(primary.copy(alpha = 0.28f))
            )
            Image(
                painter = painterResource(id = R.drawable.brand_avatar),
                contentDescription = "湘大法学助手",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(104.dp)
                    .graphicsLayer(translationY = floatOffset)
                    .clip(RoundedCornerShape(30.dp))
            )
        }

        Spacer(Modifier.height(10.dp))

        Text(
            text = "欢迎使用湘大法学助手",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "底部「讲座 · 院务 · 征文」三大频道支持全屏左右滑动丝滑切换，一站聚合讲座、通知公告与核心法学论文。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(20.dp))

        GlassCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                GuideFeatureLine(Icons.Default.Swipe, "左右滑动无缝切栏", "屏幕左右滑动或横划底部液态胶囊即可切频道，滑块 1:1 实时跟手")
                GuideFeatureLine(Icons.Default.Search, "讲座与院务双轨同步", "启动自动同步最新讲座与学院通知，院务规章制度支持离线检索与附件下载")
                GuideFeatureLine(Icons.Default.Palette, "湘水蓝 · 湘大红双主题", "可在「设置」一键切换湘江清波「湘水蓝」或校徽正红「湘大红」配色")
            }
        }
    }
}

/**
 * 第 2 页：学年 8 次集章打卡与一键导出材料包动画演示
 */
@Composable
private fun SlideAcademicCheckin() {
    var step by remember { mutableIntStateOf(1) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(850L)
            step = if (step >= 8) 1 else step + 1
        }
    }
    val progress by animateFloatAsState(
        targetValue = step / 8f,
        animationSpec = tween(550, easing = FastOutSlowInEasing),
        label = "demoRing"
    )
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    val done = step == 8

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
    ) {
        GlassCard(cornerRadius = 26.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.padding(20.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(100.dp)) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stroke = 10.dp.toPx()
                        val inset = stroke / 2f
                        val sz = Size(size.width - stroke, size.height - stroke)
                        drawArc(track, -90f, 360f, false, Offset(inset, inset), sz, style = Stroke(stroke, cap = StrokeCap.Round))
                        drawArc(
                            color = if (done) MintGreen else primary,
                            startAngle = -90f,
                            sweepAngle = 360f * progress,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = sz,
                            style = Stroke(stroke, cap = StrokeCap.Round)
                        )
                    }
                    Text(
                        text = "$step/8",
                        style = MaterialTheme.typography.titleLarge,
                        color = if (done) MintGreen else primary
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (i in 1..4) {
                            val lit = step >= i * 2
                            val bg by animateColorAsState(
                                targetValue = if (lit) MintGreen else MaterialTheme.colorScheme.surfaceVariant,
                                animationSpec = tween(260),
                                label = "stampDot$i"
                            )
                            val sc by animateFloatAsState(
                                targetValue = if (lit) 1.06f else 0.92f,
                                animationSpec = spring(dampingRatio = 0.55f),
                                label = "stampScale$i"
                            )
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .graphicsLayer(scaleX = sc, scaleY = sc)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(bg)
                            ) {
                                Icon(
                                    imageVector = if (lit) Icons.Default.Check else Icons.Default.CameraAlt,
                                    contentDescription = null,
                                    tint = if (lit) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = if (done) "已达标！可一键导出证明包" else "每听一场拍张照，自动攒章",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (done) MintGreen else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "当年 9 月 1 日至次年 6 月 30 日自动归档",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(Modifier.height(22.dp))

        Text(
            text = "学年 8 次集章打卡",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "打卡入口就在「讲座」页右上角进度胶囊和每张讲座卡片上，已打卡讲座自动亮起「已参加」徽章。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(18.dp))

        GlassCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                GuideFeatureLine(Icons.Default.CameraAlt, "拍照或相册补传 · 桌面小部件直达", "自动校验照片 EXIF 与重复度，支持手动补录及桌面小部件一键进入集章页")
                GuideFeatureLine(Icons.Default.CalendarMonth, "免权限加系统日历", "开讲前由手机原生系统日历准点闹钟提醒，不怕杀后台")
                GuideFeatureLine(Icons.Default.FileDownload, "期末一键导出 ZIP", "内含 Excel 汇总表、图文可打印页、JPG 照片及换机备份")
            }
        }
    }
}

/**
 * 第 3 页：法学征文微信秒录 + 74 本核心法学期刊「每日论文」纯阅读动态演练
 */
@Composable
private fun SlideCfpAndDailyPapers() {
    var phase by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1900L)
            phase = (phase + 1) % 3
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
    ) {
        GlassCard(cornerRadius = 24.dp, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .padding(18.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AnimatedContent(
                    targetState = phase,
                    transitionSpec = {
                        (slideInVertically { it / 2 } + fadeIn(tween(300))) togetherWith
                            (slideOutVertically { -it / 2 } + fadeOut(tween(220)))
                    },
                    label = "cfpPaperDemoPhase"
                ) { step ->
                    when (step) {
                        0 -> DemoStageBox(
                            badge = "征文秒录 · 微信复制或截屏",
                            badgeColor = MintGreen,
                            title = "切回 App 自动弹出「一键录入」",
                            desc = "免 Key 自动提取主办方、截稿日与投稿邮箱，开启 7/3/1 天截稿提醒"
                        )
                        1 -> DemoStageBox(
                            badge = "每日核心论文 · 74 本白名单",
                            badgeColor = MaterialTheme.colorScheme.primary,
                            title = "早 08:00 精选 10 篇近三年核心刊",
                            desc = "覆盖中国法学、法学研究、中外法学等 74 本核心法学期刊，按 12 学科精准归类"
                        )
                        else -> DemoStageBox(
                            badge = "纯阅读卡片 · 批注与引注",
                            badgeColor = SoftAmber,
                            title = "一键复制标准法学引注",
                            desc = "自动生成「作者：《篇名》，载《期刊》XXXX年第X期」，随手记下个人批注"
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(22.dp))

        Text(
            text = "法学征文与每日核心论文",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "在「征文」频道顶部一键切换「法学征文 | 每日论文」，既不漏掉研博会议征稿，也每天读到核心法学新文献。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(18.dp))

        GlassCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                GuideFeatureLine(Icons.Default.ContentPaste, "零门槛离线识别征文", "内置端侧中文 OCR，复制文字或传截图都能免 Key 自动提取征文要素")
                GuideFeatureLine(Icons.AutoMirrored.Filled.MenuBook, "核心论文定时 + 即时双模式", "普通版每天早 08:00 自动定时推送；接入北大法宝 API 后支持随时下拉即时刷新")
            }
        }
    }
}

/**
 * 第 4 页：零配置开箱即用 + 进阶 API 接入动画引导（含北大法宝 MCP 实时论文接口）
 */
@Composable
private fun SlideApiSetupGuide() {
    val context = LocalContext.current
    var apiTab by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2600L)
            apiTab = (apiTab + 1) % 3
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 4.dp)
    ) {
        Text(
            text = "免配置直接用 · 进阶 API 实时刷新",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "普通版已全功能开箱即用；进阶用户可按需配置北大法宝、元宝搜索或智谱 AI 密钥。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(12.dp))

        // 零配置普通版能力卡
        GlassCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    SoftPillBadge("普通版 · 免配置", MintGreen, Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("不注册、不填 Key 直接开箱用", style = MaterialTheme.typography.titleSmall)
                }
                Text(
                    text = "✓ 自动同步湘大法学讲座、通知公告与全量离线规章制度\n✓ 云端每日早 08:00 定时推送 10 篇 74 本核心法学期刊论文与精选征文\n✓ 内置本地离线中文 OCR 识图 + 8 次集章打卡与 ZIP 材料包导出",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // 进阶三接口动态轮播引导卡（突出北大法宝 MCP 实时论文接入步骤！）
        GlassCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    val labels = listOf("北大法宝论文 API", "元宝搜征文", "智谱 AI 识图")
                    labels.forEachIndexed { idx, label ->
                        val active = apiTab == idx
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (active) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .bounceClickable(pressedScale = 0.94f) { apiTab = idx }
                                .padding(horizontal = 11.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                AnimatedContent(
                    targetState = apiTab,
                    transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(180)) },
                    label = "apiGuideCarousel"
                ) { active ->
                    when (active) {
                        0 -> Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(
                                text = "北大法宝 MCP 论文接口 · 随时下拉即时刷新 10 篇",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "① 登录北大法宝 MCP 开放平台获取个人 Access Token\n② 进入「设置 → 搜索与 AI 增强配置 → 北大法宝 MCP 论文接口」粘贴并点「保存并测试」（0 积分连通校验）\n③ 切到「征文 → 每日论文」下拉即可按 74 本白名单随时实时推送新论文（清空可恢复普通定时版）",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        1 -> Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(
                                text = "腾讯云元宝搜索 API · 每月 2000 次免费直搜",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "① 打开腾讯云元宝搜索控制台微信扫码免费开通并创建 API Key\n② 粘贴至「设置 → 搜索与 AI 增强配置」自动过滤空格与前缀\n③ 下拉「法学征文」即可不经云端直接实时检索最新研博征稿",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        else -> Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(
                                text = "智谱 Flash 免费大模型 + 寝室一键口令互通",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "① 智谱 glm-4-flash / glm-4v-flash 免费可用，对复杂排版长图做高精度 AI 精读\n② 三项密钥（北大法宝 / 元宝 / AI）均支持一键生成 XTULAW_CFG_V1 分享口令，发给室友或粘贴到 Windows 端 1 秒同步",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    QuickGuideLinkPill(
                        label = "北大法宝 MCP",
                        accent = MaterialTheme.colorScheme.primary,
                        bg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
                        onClick = { SystemIntents.openUrl(context, "https://www.pkulaw.com/") }
                    )
                    QuickGuideLinkPill(
                        label = "元宝搜索免费额度",
                        accent = MaterialTheme.colorScheme.primary,
                        bg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.62f),
                        onClick = { SystemIntents.openUrl(context, "https://console.cloud.tencent.com/wsapi/index") }
                    )
                    QuickGuideLinkPill(
                        label = "智谱 Flash 免费 Key",
                        accent = MintGreen,
                        bg = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                        onClick = { SystemIntents.openUrl(context, "https://bigmodel.cn/usercenter/proj-mgmt/apikeys") }
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickGuideLinkPill(
    label: String,
    accent: Color,
    bg: Color,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .bounceClickable(haptic = true, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Icon(Icons.Default.OpenInBrowser, null, Modifier.size(13.dp), tint = accent)
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = accent, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun DemoStageBox(badge: String, badgeColor: Color, title: String, desc: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        SoftPillBadge(
            text = badge,
            containerColor = badgeColor.copy(alpha = 0.16f),
            contentColor = badgeColor
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Text(
            text = desc,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun GuideFeatureLine(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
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
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f))
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
