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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.ui.draw.alpha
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
import androidx.compose.ui.unit.sp
import com.xtulaw.assistant.R
import com.xtulaw.assistant.ui.common.GlassCard
import com.xtulaw.assistant.ui.common.SoftPillBadge
import com.xtulaw.assistant.ui.common.SystemIntents
import com.xtulaw.assistant.ui.common.bounceClickable
import com.xtulaw.assistant.ui.theme.MintGreen
import com.xtulaw.assistant.ui.theme.SoftAmber
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 4 页沉浸式新手引导动画（全屏平滑呈现，可随时在「设置」中重看）：
 * 第 1 页：底部「讲座 / 院务 / 征文」三大频道与湘大讲座雷达
 * 第 2 页：讲座页右上角进入「学年 8 次集章拍照打卡」与一键导出材料包
 * 第 3 页：全网法学征文追踪 + 微信复制一键录入演示动画
 * 第 4 页：零配置开箱即用 + 进阶专属密钥/室友口令引导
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
        val isLastPage = pagerState.currentPage == 3

        val bgBrush = if (isDark) {
            Brush.verticalGradient(listOf(Color(0xFF0C1220), Color(0xFF0A0B0E)))
        } else {
            Brush.verticalGradient(listOf(Color(0xFFEAF5FF), Color(0xFFF6F8FC)))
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
                            2 -> SlideWechatCfpMagic()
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
                        // 弹性伸缩指示器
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
                                        Text("进阶：去配专属密钥 / 导入室友口令", style = MaterialTheme.typography.labelLarge)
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
 * 第 1 页：湘大法学讲座雷达动画演示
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
        // 动画舞台：脉冲雷达 + 湘大三拱门徽标
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(210.dp)) {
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
                    .size(106.dp)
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
            text = "底部「讲座 · 院务 · 征文」三大频道，一站聚合湘大法学讲座预告、学院通知公告与离线规章制度。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(22.dp))

        GlassCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                GuideFeatureLine(Icons.Default.Search, "讲座与院务双轨同步", "启动自动同步最新讲座与学院通知，院务页内全量规章制度支持离线检索与附件下载")
                GuideFeatureLine(Icons.Default.CalendarMonth, "免权限加系统日历", "开讲前由手机原生系统日历准点闹钟提醒，不怕杀后台")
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
        // 动画舞台：自动累加的 0/8 → 8/8 渐变进度环 + 4 格微缩集章墙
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
                GuideFeatureLine(Icons.Default.FileDownload, "期末一键导出 ZIP", "内含 Excel 汇总表、图文可打印页、JPG 照片及换机备份")
            }
        }
    }
}

/**
 * 第 3 页：全网征文追踪 + 微信复制一键录入动态演练
 */
@Composable
private fun SlideWechatCfpMagic() {
    var phase by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1800L)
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
        // 3 步循环模拟动效舞台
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
                    label = "wechatDemoPhase"
                ) { step ->
                    when (step) {
                        0 -> DemoStageBox(
                            badge = "第 1 步 · 在微信看到征文",
                            badgeColor = MintGreen,
                            title = "长按复制征文文字（或截张屏）",
                            desc = "“2027 年民法学研究会年会征文，截稿 4 月 30 日，邮箱 law@...”"
                        )
                        1 -> DemoStageBox(
                            badge = "第 2 步 · 切回本 App",
                            badgeColor = MaterialTheme.colorScheme.primary,
                            title = "顶部自动弹出「一键录入」",
                            desc = "智能识别剪贴板内容，轻点即可自动填好标题、截稿日与邮箱"
                        )
                        else -> DemoStageBox(
                            badge = "第 3 步 · 开启倒计时追踪",
                            badgeColor = SoftAmber,
                            title = "还剩 55 天 · 拟写中",
                            desc = "截稿前 7/3/1 天提醒，支持一键复制投稿邮箱和加系统日历"
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(22.dp))

        Text(
            text = "法学征文与微信秒录",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "会议、期刊、论文比赛按截稿日期自动倒计时排列；刷到公众号征文复制文字或传截图即可轻松归档。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(18.dp))

        GlassCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                GuideFeatureLine(Icons.Default.ContentPaste, "零门槛离线提取", "不配任何 API Key，粘贴微信征文文字也能自动抽截稿日与邮箱")
                GuideFeatureLine(Icons.Default.AutoAwesome, "免 Key 离线长图识字", "内置端侧中文 OCR，点 + 号「传截图」或海报识图均无需配 Key 直接可用")
            }
        }
    }
}

/**
 * 第 4 页：零配置开箱即用 + 进阶专属密钥/口令说明
 */
@Composable
private fun SlideApiSetupGuide() {
    val context = LocalContext.current

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 6.dp)
    ) {
        Text(
            text = "零配置开箱即用 · 进阶可选",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "普通同学完全不用折腾 API，直接点下方按钮即可开始使用全部核心功能。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(14.dp))

        // 零配置自带能力卡
        GlassCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    SoftPillBadge("默认自带", MintGreen, Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("不注册、不实名、免填密钥直接用", style = MaterialTheme.typography.titleSmall)
                }
                Text(
                    text = "✓ 自动同步湘大法学官网最新讲座、学院通知公告与离线规章制度\n✓ 内置本地离线中文 OCR，免 Key 识别讲座海报与微信征文长图\n✓ 讲座页右上角一键进入 8 次集章打卡，防伪校验并导出 ZIP 证明包",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // 进阶增强卡
        GlassCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    SoftPillBadge("进阶选配", MaterialTheme.colorScheme.primary.copy(alpha = 0.16f), MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("专属搜索 / 大模型精读 / 室友口令", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                }
                Text(
                    text = "如需随时直连元宝搜最新征文或启用大模型高精度识图，可随时点主页左上角「设置」填写免费密钥，或直接导入同学分享的一键配置口令（复制密钥切回软件会自动识别填入）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f))
                            .bounceClickable(haptic = true) {
                                SystemIntents.openUrl(context, "https://console.cloud.tencent.com/wsapi/index")
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.OpenInBrowser, null, Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(4.dp))
                        Text("元宝搜索免费额度", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f))
                            .bounceClickable(haptic = true) {
                                SystemIntents.openUrl(context, "https://bigmodel.cn/usercenter/proj-mgmt/apikeys")
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.OpenInBrowser, null, Modifier.size(13.dp), tint = MintGreen)
                        Spacer(Modifier.width(4.dp))
                        Text("智谱 Flash 免费 Key", style = MaterialTheme.typography.labelSmall, color = MintGreen)
                    }
                }
            }
        }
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
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f))
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
