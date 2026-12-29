package com.xtulaw.assistant.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Dock
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.xtulaw.assistant.BuildConfig
import com.xtulaw.assistant.R
import com.xtulaw.assistant.data.local.AppSettings
import com.xtulaw.assistant.ui.common.GlassCard
import com.xtulaw.assistant.ui.common.GlassCircleIconButton
import com.xtulaw.assistant.ui.common.IosPillSwitch
import com.xtulaw.assistant.ui.common.LiquidSegmentedTabs
import com.xtulaw.assistant.ui.common.SmoothOverlayPage
import com.xtulaw.assistant.ui.common.SoftPillBadge
import com.xtulaw.assistant.ui.common.SystemIntents
import com.xtulaw.assistant.ui.common.bounceClickable
import com.xtulaw.assistant.ui.theme.MintGreen
import com.xtulaw.assistant.ui.theme.SoftAmber
import com.xtulaw.assistant.ui.theme.SoftCoral
import com.xtulaw.assistant.widget.Widget1x4Provider
import com.xtulaw.assistant.widget.Widget2x2Provider
import com.xtulaw.assistant.widget.Widget2x4Provider
import com.xtulaw.assistant.widget.WidgetUpdater

private enum class SettingsSubPage { NONE, API_HUB, ADVANCED_SYNC }

@Composable
fun SettingsScreen(
    settings: AppSettings,
    isTestingYuanbao: Boolean,
    yuanbaoTestFeedback: Pair<Boolean, String>?,
    isTestingByok: Boolean,
    byokTestFeedback: Pair<Boolean, String>?,
    isCheckingUpdate: Boolean,
    openApiConfigOnEnter: Boolean,
    onConsumedApiConfigJump: () -> Unit,
    onBack: () -> Unit,
    onSaveYuanbao: (String, String) -> Unit,
    onTestYuanbao: (String, String) -> Unit,
    onSaveByok: (String, String, String, String) -> Unit,
    onTestByok: (String, String, String, String) -> Unit,
    onToggleDockIconOnly: (Boolean) -> Unit,
    onSaveSync: (String, Boolean) -> Unit,
    onSaveCheckinPrefs: (Int, Boolean) -> Unit,
    onToggleClipboardPrompt: (Boolean) -> Unit,
    onRestoreBackupZip: (Uri) -> Unit,
    onReplayOnboarding: () -> Unit,
    onCheckUpdate: () -> Unit,
    onToast: (String) -> Unit
) {
    var subPage by remember { mutableStateOf(SettingsSubPage.NONE) }

    LaunchedEffect(openApiConfigOnEnter) {
        if (openApiConfigOnEnter) {
            subPage = SettingsSubPage.API_HUB
            onConsumedApiConfigJump()
        }
    }

    BackHandler {
        if (subPage != SettingsSubPage.NONE) subPage = SettingsSubPage.NONE else onBack()
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var targetCount by remember(settings.defaultTargetCount) { mutableIntStateOf(settings.defaultTargetCount) }
    var permRefreshTick by remember { mutableIntStateOf(0) }

    // 从系统设置（通知/电池优化）返回 App 时自动刷新权限状态显示
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permRefreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permRefreshTick++
        onToast(if (granted) "通知已开启" else "可在系统设置中开启通知")
    }
    val zipPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onRestoreBackupZip(uri)
    }

    val notifGranted = remember(permRefreshTick) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
    }
    val batteryIgnored = remember(permRefreshTick) {
        SystemIntents.isIgnoringBatteryOptimizations(context)
    }

    val hasYuanbao = settings.yuanbaoApiKey.isNotBlank()
    val hasAi = settings.byokApiKey.isNotBlank()

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                GlassCircleIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                    onClick = onBack,
                    modifier = Modifier.align(Alignment.CenterStart)
                )
                Text(
                    text = "设置",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                // 品牌小卡
                GlassCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.brand_avatar),
                            contentDescription = "湘大法学助手",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(16.dp))
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("湘大法学助手", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "湘潭大学法学学部 · 讲座、打卡与征文",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // 分组 1：最显眼的「搜索与 AI 接口配置」（人人一眼找到，直接可填元宝搜索 Key 与 AI 接口）
                SettingsGroup(title = "搜索与 AI 密钥配置") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .bounceClickable(pressedScale = 0.975f, haptic = true) { subPage = SettingsSubPage.API_HUB }
                            .padding(horizontal = 16.dp, vertical = 15.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer)
                        ) {
                            Icon(Icons.Default.Key, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("元宝搜索 & AI 识图接口", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "填入 API Key 即可手机直连搜全网征文与识图",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                SoftPillBadge(
                                    text = if (hasYuanbao) "元宝搜索 已配置" else "元宝搜索 未填写",
                                    containerColor = if (hasYuanbao) MintGreen.copy(alpha = 0.16f) else SoftAmber.copy(alpha = 0.16f),
                                    contentColor = if (hasYuanbao) MintGreen else SoftAmber
                                )
                                SoftPillBadge(
                                    text = if (hasAi) "AI 模型 已配置" else "AI 模型 未填写",
                                    containerColor = if (hasAi) MintGreen.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (hasAi) MintGreen else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // 分组 2：桌面小组件（1×4 · 2×2 · 2×4 一键固定到桌面，速览且防杀后台）
                SettingsGroup(title = "桌面小组件（速览 · 防杀后台）") {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.secondaryContainer)
                            ) {
                                Icon(Icons.Default.Widgets, null, tint = MintGreen, modifier = Modifier.size(18.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("添加桌面小部件", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "点下方尺寸一键固定到桌面，每 30 分钟自动刷新并大幅降低系统杀后台概率",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            WidgetPinChip(
                                sizeText = "1×4",
                                descText = "极简横条",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    val ok = WidgetUpdater.requestPinWidget(context, Widget1x4Provider::class.java)
                                    if (ok) onToast("请在系统弹窗中确认添加 1×4 小部件")
                                    else onToast("长按桌面空白处 → 小组件 → 搜索「湘大法学助手」即可添加")
                                }
                            )
                            WidgetPinChip(
                                sizeText = "2×2",
                                descText = "打卡方卡",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    val ok = WidgetUpdater.requestPinWidget(context, Widget2x2Provider::class.java)
                                    if (ok) onToast("请在系统弹窗中确认添加 2×2 小部件")
                                    else onToast("长按桌面空白处 → 小组件 → 搜索「湘大法学助手」即可添加")
                                }
                            )
                            WidgetPinChip(
                                sizeText = "2×4",
                                descText = "全景看板",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    val ok = WidgetUpdater.requestPinWidget(context, Widget2x4Provider::class.java)
                                    if (ok) onToast("请在系统弹窗中确认添加 2×4 小部件")
                                    else onToast("长按桌面空白处 → 小组件 → 搜索「湘大法学助手」即可添加")
                                }
                            )
                        }
                    }
                }

                // 分组 3：外观与日常习惯
                SettingsGroup(title = "外观与习惯") {
                    SettingsSwitchItem(
                        icon = Icons.Default.Dock,
                        title = "导航栏仅显示图标",
                        subtitle = "隐藏 Dock 栏文字标签，呈现更极简纯粹的液态胶囊",
                        checked = settings.dockIconOnly,
                        onCheckedChange = onToggleDockIconOnly
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = 52.dp))
                    SettingsSwitchItem(
                        icon = Icons.Default.ContentPaste,
                        title = "自动识别微信征文",
                        subtitle = "在微信复制征文文字切回软件时弹出快捷录入",
                        checked = settings.enableClipboardPrompt,
                        onCheckedChange = onToggleClipboardPrompt
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = 52.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Icon(Icons.Default.Flag, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("每学年听讲目标", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text("默认 9 月至次年 6 月共 8 场", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StepCircleButton("-") {
                                if (targetCount > 1) {
                                    targetCount--
                                    onSaveCheckinPrefs(targetCount, settings.countVerifiedOnly)
                                }
                            }
                            Text("$targetCount", style = MaterialTheme.typography.titleMedium)
                            StepCircleButton("+") {
                                if (targetCount < 30) {
                                    targetCount++
                                    onSaveCheckinPrefs(targetCount, settings.countVerifiedOnly)
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = 52.dp))
                    SettingsSwitchItem(
                        icon = Icons.Default.VerifiedUser,
                        title = "只统计已确认打卡",
                        subtitle = "关闭时待核对的照片也计入本学年进度",
                        checked = settings.countVerifiedOnly,
                        onCheckedChange = { onSaveCheckinPrefs(targetCount, it) }
                    )
                }

                // 分组 3：提醒与备份
                SettingsGroup(title = "提醒与数据") {
                    SettingsNavItem(
                        icon = Icons.Default.Notifications,
                        title = "系统通知提醒",
                        subtitle = "截稿倒计时与开讲提醒",
                        trailingText = if (notifGranted) "已开启" else "去开启",
                        trailingAccent = notifGranted,
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifGranted) {
                                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                SystemIntents.openAppNotificationSettings(context)
                            }
                        }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = 52.dp))
                    SettingsNavItem(
                        icon = Icons.Default.BatteryChargingFull,
                        title = "防止后台被系统清理",
                        subtitle = "小米/OPPO 等机型建议放行电池优化",
                        trailingText = if (batteryIgnored) "已放行" else "去设置",
                        trailingAccent = batteryIgnored,
                        onClick = { SystemIntents.openBatteryOptimizationSettings(context) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = 52.dp))
                    SettingsNavItem(
                        icon = Icons.Default.Restore,
                        title = "导入备份材料包",
                        subtitle = "换手机时选择之前导出的 ZIP 恢复全部打卡",
                        trailingText = "选择文件",
                        onClick = { zipPickerLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = 52.dp))
                    SettingsNavItem(
                        icon = Icons.Default.SystemUpdate,
                        title = "检查应用更新",
                        subtitle = "检测 GitHub 新版本并支持应用内一键自动下载安装",
                        trailingText = if (isCheckingUpdate) "检测中…" else "v${BuildConfig.VERSION_NAME}",
                        onClick = { if (!isCheckingUpdate) onCheckUpdate() }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = 52.dp))
                    SettingsNavItem(
                        icon = Icons.AutoMirrored.Filled.HelpOutline,
                        title = "查看新手引导与 API 教程",
                        subtitle = "重新浏览功能演示与免费 API 申请步骤",
                        trailingText = "去查看",
                        onClick = onReplayOnboarding
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = 52.dp))
                    SettingsNavItem(
                        icon = Icons.Default.CloudSync,
                        title = "云端同步镜像（选填）",
                        subtitle = "默认直连湘大官网，也可绑定个人 GitHub 仓库",
                        trailingText = if (settings.dataRepoSlug.isNotBlank()) "已绑定" else "官网直连",
                        onClick = { subPage = SettingsSubPage.ADVANCED_SYNC }
                    )
                }

                Text(
                    text = "湘大法学助手 v1.0 · 个人开发的非官方学习辅助工具\n所有打卡照片与 API 密钥均仅在本机加密保存，绝不上传第三方服务器。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                )

                Spacer(Modifier.height(24.dp))
            }
        }

        // 二级子页 1：统一直观的「元宝搜索 & AI 识图密钥配置」中心
        SmoothOverlayPage(visible = subPage == SettingsSubPage.API_HUB) {
            ApiConfigHubSubPage(
                settings = settings,
                isTestingYuanbao = isTestingYuanbao,
                yuanbaoTestFeedback = yuanbaoTestFeedback,
                isTestingByok = isTestingByok,
                byokTestFeedback = byokTestFeedback,
                onBack = { subPage = SettingsSubPage.NONE },
                onSaveYuanbao = onSaveYuanbao,
                onTestYuanbao = onTestYuanbao,
                onSaveByok = onSaveByok,
                onTestByok = onTestByok
            )
        }

        // 二级子页 2：高级云端镜像设置
        SmoothOverlayPage(visible = subPage == SettingsSubPage.ADVANCED_SYNC) {
            AdvancedSyncSubPage(
                settings = settings,
                onBack = { subPage = SettingsSubPage.NONE },
                onSave = onSaveSync
            )
        }
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp)
        )
        GlassCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) { content() }
        }
    }
}

@Composable
private fun SettingsSwitchItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(10.dp))
        IosPillSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsNavItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    trailingText: String,
    trailingAccent: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .bounceClickable(pressedScale = 0.98f, haptic = true, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = trailingText,
            style = MaterialTheme.typography.bodySmall,
            color = if (trailingAccent) MintGreen else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium
        )
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun StepCircleButton(label: String, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .bounceClickable(pressedScale = 0.88f, haptic = true, onClick = onClick)
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun WidgetPinChip(
    sizeText: String,
    descText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f))
            .bounceClickable(pressedScale = 0.93f, haptic = true, onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 6.dp)
    ) {
        Text(
            text = sizeText,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = descText,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

/**
 * 统一且小白零障碍的「元宝搜索 & AI 识图」API 密钥配置中心：
 * - 内置详细保姆级 4 步接入说明与直达官网按钮；
 * - 实时内联展示测试结果（绿/红诊断条），AI 接口同时实测文本+识图双通道；
 * - 点「保存并测试」自动先加密保存再连通测试，绝不漏保存。
 */
@Composable
private fun ApiConfigHubSubPage(
    settings: AppSettings,
    isTestingYuanbao: Boolean,
    yuanbaoTestFeedback: Pair<Boolean, String>?,
    isTestingByok: Boolean,
    byokTestFeedback: Pair<Boolean, String>?,
    onBack: () -> Unit,
    onSaveYuanbao: (String, String) -> Unit,
    onTestYuanbao: (String, String) -> Unit,
    onSaveByok: (String, String, String, String) -> Unit,
    onTestByok: (String, String, String, String) -> Unit
) {
    val context = LocalContext.current

    // 1. 腾讯云元宝搜索配置
    var yuanbaoUrl by remember(settings.yuanbaoApiUrl) { mutableStateOf(settings.yuanbaoApiUrl) }
    var yuanbaoKey by remember(settings.yuanbaoApiKey) { mutableStateOf(settings.yuanbaoApiKey) }
    var showYuanbaoKey by remember { mutableStateOf(false) }
    var showYuanbaoGuide by remember { mutableStateOf(settings.yuanbaoApiKey.isBlank()) }

    // 2. AI 大模型配置（根据已保存的 Base URL 自动高亮对应平台预设，避免重进页时总是跳回智谱）
    val inferredPreset = remember(settings.byokBaseUrl) {
        when {
            settings.byokBaseUrl.contains("siliconflow", ignoreCase = true) -> "硅基流动"
            settings.byokBaseUrl.contains("deepseek", ignoreCase = true) -> "DeepSeek"
            settings.byokBaseUrl.contains("dashscope", ignoreCase = true) -> "通义千问"
            else -> "智谱免费"
        }
    }
    var preset by remember(inferredPreset) { mutableStateOf(inferredPreset) }
    var baseUrl by remember(settings.byokBaseUrl) { mutableStateOf(settings.byokBaseUrl) }
    var apiKey by remember(settings.byokApiKey) { mutableStateOf(settings.byokApiKey) }
    var textModel by remember(settings.byokTextModel) { mutableStateOf(settings.byokTextModel) }
    var visionModel by remember(settings.byokVisionModel) { mutableStateOf(settings.byokVisionModel) }
    var showAiKey by remember { mutableStateOf(false) }
    var showAiGuide by remember { mutableStateOf(settings.byokApiKey.isBlank()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            GlassCircleIconButton(Icons.AutoMirrored.Filled.ArrowBack, "返回", onBack, Modifier.align(Alignment.CenterStart))
            Text("搜索与 AI 密钥配置", style = MaterialTheme.typography.titleLarge, modifier = Modifier.align(Alignment.Center))
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // 卡片 A：腾讯云元宝搜索 API
            GlassCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer)
                        ) {
                            Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("腾讯云元宝搜索 API（实时搜全网征文）", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "个人享 2000 次/月免费额度 · 生效后在「征文」页点右上角刷新即可搜全网最新征文",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // 详细接入步骤折叠卡（未配置时默认展开）
                    ApiStepGuideAccordion(
                        title = "如何免费申请并接入元宝搜索？（4 步教程）",
                        expanded = showYuanbaoGuide,
                        onToggle = { showYuanbaoGuide = !showYuanbaoGuide },
                        steps = listOf(
                            "点下方按钮打开「腾讯云元宝搜索控制台」，微信扫码登录并点击「开通服务」（免费 2000 次/月，无需充值）。",
                            "进入控制台左侧「API Key 管理」→ 点击「创建 API Key」，复制完整密钥（切勿漏字）。",
                            "将密钥粘贴到下方输入框，接口地址保持默认 SearchPro 即可（也兼容官方 /Mcp 地址）。",
                            "点击「保存并测试」看到绿色成功提示后，切到「征文」页点右上角 ↻ 刷新即可搜出最新法学征文！"
                        ),
                        links = listOf(
                            "打开元宝搜索控制台" to "https://console.cloud.tencent.com/wsapi/index",
                            "查看官方接入指南" to "https://cloud.tencent.com/document/product/1806/140541"
                        ),
                        onOpenUrl = { SystemIntents.openUrl(context, it) }
                    )

                    OutlinedTextField(
                        value = yuanbaoKey,
                        onValueChange = { yuanbaoKey = it },
                        label = { Text("元宝搜索 API Key") },
                        placeholder = { Text("直接粘贴密钥（自动过滤多余空格与 Bearer 前缀）") },
                        trailingIcon = {
                            IconButton(onClick = { showYuanbaoKey = !showYuanbaoKey }) {
                                Icon(if (showYuanbaoKey) Icons.Default.VisibilityOff else Icons.Default.Visibility, null)
                            }
                        },
                        visualTransformation = if (showYuanbaoKey) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = yuanbaoUrl,
                        onValueChange = { yuanbaoUrl = it },
                        label = { Text("元宝搜索接口地址（默认已填好，一般勿改）") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { onSaveYuanbao(yuanbaoUrl, yuanbaoKey) },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f).height(44.dp)
                        ) { Text("仅保存") }
                        Button(
                            onClick = { onTestYuanbao(yuanbaoUrl, yuanbaoKey) },
                            enabled = !isTestingYuanbao && yuanbaoKey.isNotBlank(),
                            shape = CircleShape,
                            modifier = Modifier.weight(1.25f).height(44.dp)
                        ) {
                            if (isTestingYuanbao) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            else Text("保存并测试搜索")
                        }
                    }

                    yuanbaoTestFeedback?.let { (ok, msg) ->
                        ApiInlineFeedbackBanner(success = ok, message = msg)
                    }
                }
            }

            // 卡片 B：AI 识图与征文解析（OpenAI 兼容接口）
            GlassCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer)
                        ) {
                            Icon(Icons.Default.AutoAwesome, null, tint = MintGreen, modifier = Modifier.size(18.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("AI 识图与征文解析（OpenAI 兼容）", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "用于「讲座海报读时间地点」与「微信征文长图识字」，推荐下方「智谱免费」",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // 详细接入步骤折叠卡（未配置时默认展开）
                    ApiStepGuideAccordion(
                        title = "如何免费配置 AI 识图与解析？（4 步教程）",
                        expanded = showAiGuide,
                        onToggle = { showAiGuide = !showAiGuide },
                        steps = listOf(
                            "保持下方预设为「智谱免费」（官方 glm-4-flash-250414 文本 + glm-4v-flash 识图长期免费，也支持硅基流动/通义千问）。",
                            "点下方按钮进入「智谱开放平台」，手机号注册登录后打开「API Keys」页面，新建并复制密钥（形如 xxxx.xxxx）。",
                            "把密钥粘贴到下方「AI API Key」框内，点击「保存并测试双通道」，系统会同时实测文本与识图两个模型！",
                            "看到两个 ✓ 后即可使用：① 任意讲座详情页点「AI读海报 / AI重读」；② 征文页点右上角「+ → 传截图」识别长图！"
                        ),
                        links = listOf(
                            "获取智谱免费 Key" to "https://bigmodel.cn/usercenter/proj-mgmt/apikeys",
                            "获取硅基流动 Key" to "https://cloud.siliconflow.cn/account/ak"
                        ),
                        onOpenUrl = { SystemIntents.openUrl(context, it) }
                    )

                    Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        LiquidSegmentedTabs(
                            items = listOf("智谱免费", "硅基流动", "DeepSeek", "通义千问"),
                            selected = preset,
                            labelOf = { it },
                            tabMinWidth = 78.dp,
                            onSelect = { chosen ->
                                preset = chosen
                                when (chosen) {
                                    "智谱免费" -> {
                                        baseUrl = "https://open.bigmodel.cn/api/paas/v4"
                                        textModel = "glm-4-flash-250414"
                                        visionModel = "glm-4v-flash"
                                    }
                                    "硅基流动" -> {
                                        baseUrl = "https://api.siliconflow.cn/v1"
                                        textModel = "Qwen/Qwen2.5-7B-Instruct"
                                        visionModel = "Qwen/Qwen2.5-VL-7B-Instruct"
                                    }
                                    "DeepSeek" -> {
                                        baseUrl = "https://api.deepseek.com/v1"
                                        textModel = "deepseek-chat"
                                        visionModel = ""
                                    }
                                    "通义千问" -> {
                                        baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1"
                                        textModel = "qwen-plus"
                                        visionModel = "qwen-vl-plus"
                                    }
                                }
                            }
                        )
                    }

                    if (preset == "DeepSeek") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(SoftAmber.copy(alpha = 0.14f))
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "提示：DeepSeek 官方接口仅支持纯文本解析，不支持图片识别。如需海报/截图识图，请优先选择「智谱免费」或「硅基流动」。",
                                style = MaterialTheme.typography.bodySmall,
                                color = SoftAmber
                            )
                        }
                    }

                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("AI API Key") },
                        placeholder = { Text("粘贴你的模型 API Key（智谱形如 xxx.xxx）") },
                        trailingIcon = {
                            IconButton(onClick = { showAiKey = !showAiKey }) {
                                Icon(if (showAiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility, null)
                            }
                        },
                        visualTransformation = if (showAiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text("API 接口地址（Base URL）") },
                        placeholder = { Text("https://open.bigmodel.cn/api/paas/v4") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = textModel,
                            onValueChange = { textModel = it },
                            label = { Text("文本解析模型") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = visionModel,
                            onValueChange = { visionModel = it },
                            label = { Text("海报/截图识图模型") },
                            placeholder = { Text("如 glm-4v-flash") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { onSaveByok(baseUrl, apiKey, textModel, visionModel) },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f).height(44.dp)
                        ) { Text("仅保存") }
                        Button(
                            onClick = { onTestByok(baseUrl, apiKey, textModel, visionModel) },
                            enabled = !isTestingByok && apiKey.isNotBlank(),
                            shape = CircleShape,
                            modifier = Modifier.weight(1.25f).height(44.dp)
                        ) {
                            if (isTestingByok) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            else Text("保存并测试双通道")
                        }
                    }

                    byokTestFeedback?.let { (ok, msg) ->
                        ApiInlineFeedbackBanner(success = ok, message = msg)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ApiStepGuideAccordion(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    steps: List<String>,
    links: List<Pair<String, String>>,
    onOpenUrl: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .bounceClickable(pressedScale = 0.98f, onClick = onToggle)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "收起步骤" else "展开步骤",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                steps.forEachIndexed { idx, stepText ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                        ) {
                            Text(
                                text = "${idx + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = stepText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (links.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .horizontalScroll(rememberScrollState())
                    ) {
                        links.forEach { (label, url) ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f))
                                    .bounceClickable(haptic = true) { onOpenUrl(url) }
                                    .padding(horizontal = 11.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.OpenInBrowser, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ApiInlineFeedbackBanner(
    success: Boolean,
    message: String
) {
    val accent = if (success) MintGreen else SoftCoral
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.14f))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Icon(
            imageVector = if (success) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
            contentDescription = null,
            tint = accent,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(17.dp)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = accent,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun AdvancedSyncSubPage(
    settings: AppSettings,
    onBack: () -> Unit,
    onSave: (String, Boolean) -> Unit
) {
    var repoSlug by remember(settings.dataRepoSlug) { mutableStateOf(settings.dataRepoSlug) }
    var directFallback by remember(settings.directCrawlFallback) { mutableStateOf(settings.directCrawlFallback) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            GlassCircleIconButton(Icons.AutoMirrored.Filled.ArrowBack, "返回", onBack, Modifier.align(Alignment.CenterStart))
            Text("云端同步镜像", style = MaterialTheme.typography.titleLarge, modifier = Modifier.align(Alignment.Center))
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            GlassCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SettingsSwitchItem(
                        icon = Icons.Default.CloudSync,
                        title = "允许直连湘大官网刷新",
                        subtitle = "关闭云端仓库时默认直接从法学学部官网拉取最新预告",
                        checked = directFallback,
                        onCheckedChange = { directFallback = it }
                    )
                    OutlinedTextField(
                        value = repoSlug,
                        onValueChange = { repoSlug = it },
                        label = { Text("自定义 GitHub 数据仓库（选填）") },
                        placeholder = { Text("例如 yourname/xtu-law-assistant") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { onSave(repoSlug, directFallback) },
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    ) { Text("保存同步配置") }
                }
            }
        }
    }
}
