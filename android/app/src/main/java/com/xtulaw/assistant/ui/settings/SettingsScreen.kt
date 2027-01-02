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
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Dock
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.xtulaw.assistant.data.local.ApiConfigShareCodec
import com.xtulaw.assistant.data.local.AppSettings
import com.xtulaw.assistant.data.local.ClipboardKeyCandidate
import com.xtulaw.assistant.data.local.SharedApiConfig
import com.xtulaw.assistant.ui.common.GlassCard
import com.xtulaw.assistant.ui.common.GlassCircleIconButton
import com.xtulaw.assistant.ui.common.IosPillSwitch
import com.xtulaw.assistant.ui.common.LiquidSegmentedTabs
import com.xtulaw.assistant.ui.common.SmoothOverlayPage
import com.xtulaw.assistant.ui.common.SoftPillBadge
import com.xtulaw.assistant.ui.common.SystemIntents
import com.xtulaw.assistant.ui.common.adaptiveNavigationBarsPadding
import com.xtulaw.assistant.ui.common.adaptiveStatusBarsPadding
import com.xtulaw.assistant.ui.common.bounceClickable
import com.xtulaw.assistant.ui.theme.BrandBlueLight
import com.xtulaw.assistant.ui.theme.MintGreen
import com.xtulaw.assistant.ui.theme.SoftAmber
import com.xtulaw.assistant.ui.theme.SoftCoral
import com.xtulaw.assistant.ui.theme.ThemeAccent
import com.xtulaw.assistant.ui.theme.XtuRedLight
import com.xtulaw.assistant.widget.Widget1x4Provider
import com.xtulaw.assistant.widget.Widget2x2Provider
import com.xtulaw.assistant.widget.Widget2x4Provider
import com.xtulaw.assistant.widget.WidgetUpdater

private enum class SettingsSubPage { NONE, API_HUB, ADVANCED_SYNC }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    isTestingYuanbao: Boolean,
    yuanbaoTestFeedback: Pair<Boolean, String>?,
    isTestingByok: Boolean,
    byokTestFeedback: Pair<Boolean, String>?,
    isTestingPkulaw: Boolean,
    pkulawTestFeedback: Pair<Boolean, String>?,
    isCheckingUpdate: Boolean,
    openApiConfigOnEnter: Boolean,
    onConsumedApiConfigJump: () -> Unit,
    onBack: () -> Unit,
    onSaveYuanbao: (String, String) -> Unit,
    onTestYuanbao: (String, String) -> Unit,
    onSaveByok: (String, String, String, String) -> Unit,
    onTestByok: (String, String, String, String) -> Unit,
    onSavePkulaw: (String) -> Unit,
    onTestPkulaw: (String) -> Unit,
    onImportSharedConfig: (SharedApiConfig) -> Unit,
    onSelectThemeAccent: (String) -> Unit,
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
    val hasPkulaw = settings.pkulawApiKey.isNotBlank()

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .adaptiveStatusBarsPadding(sheetTopPadding = 8.dp)
                .adaptiveNavigationBarsPadding(sheetBottomPadding = 8.dp)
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
                                text = "湘潭大学法学学部 · 讲座、院务与征文",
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
                            Text("搜索与 AI 增强配置（选填）", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "默认免配置已支持云端征文与离线识图；此处可配个人密钥或导入同学口令",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                SoftPillBadge(
                                    text = if (hasYuanbao) "专属元宝 已配置" else "默认云端征文",
                                    containerColor = MintGreen.copy(alpha = 0.14f),
                                    contentColor = MintGreen
                                )
                                SoftPillBadge(
                                    text = if (hasAi) "AI 大模型 已配置" else "默认离线识图",
                                    containerColor = if (hasAi) MintGreen.copy(alpha = 0.14f) else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                                    contentColor = if (hasAi) MintGreen else MaterialTheme.colorScheme.primary
                                )
                                SoftPillBadge(
                                    text = if (hasPkulaw) "北大法宝 即时论文" else "定时论文推送",
                                    containerColor = if (hasPkulaw) MintGreen.copy(alpha = 0.14f) else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                                    contentColor = if (hasPkulaw) MintGreen else MaterialTheme.colorScheme.primary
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
                    ThemeAccentSelectorRow(
                        selectedAccent = settings.themeAccent,
                        onSelectAccent = onSelectThemeAccent
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = 52.dp))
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
                        subtitle = "默认同步官方云端镜像（含定时讲座与征文），也可切换自定义仓库",
                        trailingText = if (settings.dataRepoSlug.isNotBlank()) "云端镜像" else "官网直连",
                        onClick = { subPage = SettingsSubPage.ADVANCED_SYNC }
                    )
                }

                Text(
                    text = "湘大法学助手 v${BuildConfig.VERSION_NAME} · 个人开发的非官方学习辅助工具\n所有打卡照片与 API 密钥均仅在本机加密保存，绝不上传第三方服务器。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                )

                Spacer(Modifier.height(24.dp))
            }
        }

        // 二级子页 1：统一直观的「元宝搜索、AI 识图 & 北大法宝论文密钥配置」中心
        SmoothOverlayPage(visible = subPage == SettingsSubPage.API_HUB) {
            ApiConfigHubSubPage(
                settings = settings,
                isTestingYuanbao = isTestingYuanbao,
                yuanbaoTestFeedback = yuanbaoTestFeedback,
                isTestingByok = isTestingByok,
                byokTestFeedback = byokTestFeedback,
                isTestingPkulaw = isTestingPkulaw,
                pkulawTestFeedback = pkulawTestFeedback,
                onBack = { subPage = SettingsSubPage.NONE },
                onSaveYuanbao = onSaveYuanbao,
                onTestYuanbao = onTestYuanbao,
                onSaveByok = onSaveByok,
                onTestByok = onTestByok,
                onSavePkulaw = onSavePkulaw,
                onTestPkulaw = onTestPkulaw,
                onImportSharedConfig = onImportSharedConfig,
                onToast = onToast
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
private fun ThemeAccentSelectorRow(
    selectedAccent: String,
    onSelectAccent: (String) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(11.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.Palette,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("主题配色", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "支持湘潭大学校徽红「湘大红」与清透「湘水蓝」随时切换",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 36.dp)
        ) {
            ThemeAccentChip(
                label = "湘水蓝",
                subtitle = "湘江清波",
                swatchColor = BrandBlueLight,
                selected = selectedAccent != ThemeAccent.XTU_RED,
                onClick = { if (selectedAccent == ThemeAccent.XTU_RED) onSelectAccent(ThemeAccent.CLASSIC_BLUE) },
                modifier = Modifier.weight(1f)
            )
            ThemeAccentChip(
                label = "湘大红",
                subtitle = "校徽正红",
                swatchColor = XtuRedLight,
                selected = selectedAccent == ThemeAccent.XTU_RED,
                onClick = { if (selectedAccent != ThemeAccent.XTU_RED) onSelectAccent(ThemeAccent.XTU_RED) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ThemeAccentChip(
    label: String,
    subtitle: String,
    swatchColor: androidx.compose.ui.graphics.Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (selected) swatchColor.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    val borderColor = if (selected) swatchColor else MaterialTheme.colorScheme.outlineVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(width = if (selected) 1.5.dp else 1.dp, color = borderColor, shape = RoundedCornerShape(14.dp))
            .bounceClickable(pressedScale = 0.94f, haptic = true, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(swatchColor)
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = androidx.compose.ui.graphics.Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) swatchColor else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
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
 * 极简降噪版「搜索与 AI 增强配置」中心：
 * - 顶部明确告知普通同学可免配置开箱即用（云端征文 + 本地离线中文 OCR 识图）；
 * - 切回页面自动嗅探剪贴板中的 API Key 或同学分享口令，一键填入并测通；
 * - 支持「寝室/课题组一键口令导入与分享」与「复制链接发电脑端开通」；
 * - 默认折叠所有极客字段（Base URL / 模型名），只保留最清爽的密钥输入框。
 */
@Composable
private fun ApiConfigHubSubPage(
    settings: AppSettings,
    isTestingYuanbao: Boolean,
    yuanbaoTestFeedback: Pair<Boolean, String>?,
    isTestingByok: Boolean,
    byokTestFeedback: Pair<Boolean, String>?,
    isTestingPkulaw: Boolean,
    pkulawTestFeedback: Pair<Boolean, String>?,
    onBack: () -> Unit,
    onSaveYuanbao: (String, String) -> Unit,
    onTestYuanbao: (String, String) -> Unit,
    onSaveByok: (String, String, String, String) -> Unit,
    onTestByok: (String, String, String, String) -> Unit,
    onSavePkulaw: (String) -> Unit,
    onTestPkulaw: (String) -> Unit,
    onImportSharedConfig: (SharedApiConfig) -> Unit,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // 1. 腾讯云元宝搜索配置
    var yuanbaoUrl by remember(settings.yuanbaoApiUrl) { mutableStateOf(settings.yuanbaoApiUrl) }
    var yuanbaoKey by remember(settings.yuanbaoApiKey) { mutableStateOf(settings.yuanbaoApiKey) }
    var showYuanbaoKey by remember { mutableStateOf(false) }
    var showYuanbaoGuide by remember { mutableStateOf(false) }
    var showYuanbaoAdvanced by remember { mutableStateOf(false) }

    // 2. AI 大模型配置（根据已保存的 Base URL 自动高亮对应平台预设）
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
    var showAiGuide by remember { mutableStateOf(false) }
    var showAiAdvanced by remember { mutableStateOf(false) }

    // 2.5 北大法宝 MCP 论文推送接口配置
    var pkulawKey by remember(settings.pkulawApiKey) { mutableStateOf(settings.pkulawApiKey) }
    var showPkulawKey by remember { mutableStateOf(false) }
    var showPkulawGuide by remember { mutableStateOf(false) }

    // 3. 剪贴板自动嗅探状态（从浏览器/微信复制完 Key 或口令切回本页立即提示一键填入！）
    var sniffedCandidate by remember { mutableStateOf<ClipboardKeyCandidate?>(null) }
    var dismissedClipboardRaw by remember { mutableStateOf("") }
    var showImportCodeDialog by remember { mutableStateOf(false) }
    var importCodeInput by remember { mutableStateOf("") }

    fun scanClipboardNow() {
        if (!SystemIntents.hasClipboardText(context)) return
        val clip = SystemIntents.readClipboardText(context)
        if (clip.isBlank() || clip == dismissedClipboardRaw) return
        sniffedCandidate = ApiConfigShareCodec.detectClipboardCandidate(clip, settings)
    }

    LaunchedEffect(Unit) {
        scanClipboardNow()
    }
    DisposableEffect(lifecycleOwner, settings) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                scanClipboardNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun applyPreset(chosen: String) {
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .adaptiveStatusBarsPadding(sheetTopPadding = 8.dp)
            .adaptiveNavigationBarsPadding(sheetBottomPadding = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            GlassCircleIconButton(Icons.AutoMirrored.Filled.ArrowBack, "返回", onBack, Modifier.align(Alignment.CenterStart))
            Text("搜索与 AI 增强配置", style = MaterialTheme.typography.titleLarge, modifier = Modifier.align(Alignment.Center))
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 顶部零配置安心提示卡：消除普通同学焦虑
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MintGreen.copy(alpha = 0.13f))
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = MintGreen,
                        modifier = Modifier.padding(top = 2.dp).size(19.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "普通同学可直接免配置使用",
                            style = MaterialTheme.typography.titleSmall,
                            color = MintGreen,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "讲座同步、全网征文与本地离线中文识图（海报/微信截图）均已开箱即用。仅需实时搜一小时内新征文或大模型高精度润色时，再按需填下方密钥。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // 剪贴板智能嗅探卡片（从浏览器/微信复制完 Key 或口令切回瞬间自动弹出！）
            AnimatedVisibility(visible = sniffedCandidate != null) {
                sniffedCandidate?.let { candidate ->
                    GlassCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                                Text(
                                    text = when (candidate) {
                                        is ClipboardKeyCandidate.ShareCode -> "检测到同学分享的配置口令（${candidate.config.summaryLabel()}）"
                                        is ClipboardKeyCandidate.ZhipuKey -> "检测到刚复制的智谱免费 AI 密钥"
                                        is ClipboardKeyCandidate.OpenAiStyleKey -> "检测到刚复制的 API 密钥（sk-...）"
                                        is ClipboardKeyCandidate.YuanbaoHexKey -> "检测到刚复制的元宝搜索密钥"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = {
                                        dismissedClipboardRaw = SystemIntents.readClipboardText(context)
                                        sniffedCandidate = null
                                    }
                                ) { Text("忽略") }
                            }

                            when (candidate) {
                                is ClipboardKeyCandidate.ShareCode -> {
                                    Button(
                                        onClick = {
                                            dismissedClipboardRaw = SystemIntents.readClipboardText(context)
                                            sniffedCandidate = null
                                            onImportSharedConfig(candidate.config)
                                        },
                                        shape = CircleShape,
                                        modifier = Modifier.fillMaxWidth().height(42.dp)
                                    ) { Text("一键导入并自动测通") }
                                }
                                is ClipboardKeyCandidate.ZhipuKey -> {
                                    Button(
                                        onClick = {
                                            dismissedClipboardRaw = SystemIntents.readClipboardText(context)
                                            sniffedCandidate = null
                                            applyPreset("智谱免费")
                                            apiKey = candidate.key
                                            onTestByok(
                                                "https://open.bigmodel.cn/api/paas/v4",
                                                candidate.key,
                                                "glm-4-flash-250414",
                                                "glm-4v-flash"
                                            )
                                        },
                                        shape = CircleShape,
                                        modifier = Modifier.fillMaxWidth().height(42.dp)
                                    ) { Text("一键填入智谱免费并测通") }
                                }
                                is ClipboardKeyCandidate.YuanbaoHexKey -> {
                                    Button(
                                        onClick = {
                                            dismissedClipboardRaw = SystemIntents.readClipboardText(context)
                                            sniffedCandidate = null
                                            yuanbaoKey = candidate.key
                                            onTestYuanbao(yuanbaoUrl, candidate.key)
                                        },
                                        shape = CircleShape,
                                        modifier = Modifier.fillMaxWidth().height(42.dp)
                                    ) { Text("一键填入元宝搜索并测通") }
                                }
                                is ClipboardKeyCandidate.OpenAiStyleKey -> {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        Button(
                                            onClick = {
                                                dismissedClipboardRaw = SystemIntents.readClipboardText(context)
                                                sniffedCandidate = null
                                                apiKey = candidate.key
                                                onTestByok(baseUrl, candidate.key, textModel, visionModel)
                                            },
                                            shape = CircleShape,
                                            modifier = Modifier.weight(1f).height(40.dp)
                                        ) { Text("填入 AI 并测通", maxLines = 1) }
                                        OutlinedButton(
                                            onClick = {
                                                dismissedClipboardRaw = SystemIntents.readClipboardText(context)
                                                sniffedCandidate = null
                                                yuanbaoKey = candidate.key
                                                onTestYuanbao(yuanbaoUrl, candidate.key)
                                            },
                                            shape = CircleShape,
                                            modifier = Modifier.weight(1f).height(40.dp)
                                        ) { Text("填入元宝搜索", maxLines = 1) }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 同学/寝室互助快捷配置卡（1人配好，室友/课题组 1 秒口令导入）
            GlassCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f))
                        ) {
                            Icon(Icons.Default.Share, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(17.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("寝室 / 课题组一键口令互助", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "手机开通不方便？可由懂技术的同学配好后生成口令，其他人 1 秒导入",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                val clip = SystemIntents.readClipboardText(context)
                                val decoded = ApiConfigShareCodec.decode(clip)
                                if (decoded != null) {
                                    dismissedClipboardRaw = clip
                                    sniffedCandidate = null
                                    onImportSharedConfig(decoded)
                                } else {
                                    importCodeInput = ""
                                    showImportCodeDialog = true
                                }
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.weight(1f).height(42.dp)
                        ) {
                            Icon(Icons.Default.ContentPaste, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("导入口令", maxLines = 1, softWrap = false)
                        }
                        val hasAnyConfigured = settings.yuanbaoApiKey.isNotBlank() || settings.byokApiKey.isNotBlank() || settings.pkulawApiKey.isNotBlank()
                        OutlinedButton(
                            onClick = {
                                if (!hasAnyConfigured) {
                                    onToast("请先在下方至少配好一个密钥，再导出分享给室友")
                                } else {
                                    val msg = ApiConfigShareCodec.encodeShareMessage(settings)
                                    SystemIntents.copyToClipboard(context, "湘大法学助手配置口令", msg)
                                    dismissedClipboardRaw = msg
                                    onToast("已复制配置口令（含你的个人密钥，请仅发给信任的室友或同伴）")
                                }
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.weight(1f).height(42.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("分享口令", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            // 卡片 A：腾讯云元宝搜索 API（极简模式：默认折叠接口地址）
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
                            Text("腾讯云元宝搜索（选填·实时搜全网）", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "免费 2000 次/月 · 填好后下拉征文页可不经云端直接实时搜最新征文",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    ApiStepGuideAccordion(
                        title = "怎么申请免费元宝搜索 Key？（4 步教程 · 建议电脑操作）",
                        expanded = showYuanbaoGuide,
                        onToggle = { showYuanbaoGuide = !showYuanbaoGuide },
                        steps = listOf(
                            "打开「腾讯云元宝搜索控制台」（建议点下方复制链接发到电脑浏览器操作更顺手），微信扫码登录并点「开通服务」（免费 2000 次/月）。",
                            "进入左侧「API Key 管理」→ 点击「创建 API Key」，复制完整密钥。",
                            "复制后切回本页，系统会自动识别剪贴板并提示一键填入（或直接贴进下方输入框）。",
                            "点「保存并测试搜索」看到绿色成功提示即可！"
                        ),
                        links = listOf(
                            "打开控制台" to "https://console.cloud.tencent.com/wsapi/index",
                            "官方接入文档" to "https://cloud.tencent.com/document/product/1806/140541"
                        ),
                        copyDesktopLink = "复制链接发电脑打开" to "https://console.cloud.tencent.com/wsapi/index",
                        onOpenUrl = { SystemIntents.openUrl(context, it) },
                        onCopyUrl = { url ->
                            SystemIntents.copyToClipboard(context, "元宝搜索控制台", url)
                            onToast("已复制链接，发到微信文件传输助手在电脑打开更方便")
                        }
                    )

                    OutlinedTextField(
                        value = yuanbaoKey,
                        onValueChange = { yuanbaoKey = it },
                        label = { Text("粘贴元宝搜索 API Key") },
                        placeholder = { Text("直接粘贴即可（自动过滤空格与 Bearer 前缀）") },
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

                    // 默认折叠高级接口地址，不给小白制造阅读负担
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .bounceClickable(pressedScale = 0.98f) { showYuanbaoAdvanced = !showYuanbaoAdvanced }
                            .padding(vertical = 2.dp, horizontal = 4.dp)
                    ) {
                        Icon(Icons.Default.Tune, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = if (showYuanbaoAdvanced) "收起高级接口地址" else "高级接口地址（默认已填好，一般无需修改）",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Icon(
                            if (showYuanbaoAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            null,
                            Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    AnimatedVisibility(visible = showYuanbaoAdvanced) {
                        OutlinedTextField(
                            value = yuanbaoUrl,
                            onValueChange = { yuanbaoUrl = it },
                            label = { Text("元宝搜索接口地址") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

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

            // 卡片 B：AI 识图与征文解析（极简模式：默认折叠 Base URL 与模型名）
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
                            Text("AI 大模型增强（选填·高精度识图）", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "本地已内置免费离线中文 OCR；填入下方密钥可对复杂排版长图做 AI 精读",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    ApiStepGuideAccordion(
                        title = "怎么获取免费智谱 AI 密钥？（3 步搞定）",
                        expanded = showAiGuide,
                        onToggle = { showAiGuide = !showAiGuide },
                        steps = listOf(
                            "保持下方平台为「智谱免费」（文本 glm-4-flash 与识图 glm-4v-flash 均免费，接口与模型已自动填好）。",
                            "打开智谱开放平台，手机号注册登录后点击「API Keys → 添加新的 API Key」并复制（形如 xxxx.xxxx）。",
                            "切回本页即可自动识别填入，点击「保存并测试双通道」看到绿色通过即生效！"
                        ),
                        links = listOf(
                            "打开智谱开放平台" to "https://bigmodel.cn/usercenter/proj-mgmt/apikeys",
                            "硅基流动 Key" to "https://cloud.siliconflow.cn/account/ak"
                        ),
                        copyDesktopLink = "复制智谱链接发电脑打开" to "https://bigmodel.cn/usercenter/proj-mgmt/apikeys",
                        onOpenUrl = { SystemIntents.openUrl(context, it) },
                        onCopyUrl = { url ->
                            SystemIntents.copyToClipboard(context, "智谱开放平台", url)
                            onToast("已复制链接，发到微信文件传输助手在电脑打开更顺手")
                        }
                    )

                    Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        LiquidSegmentedTabs(
                            items = listOf("智谱免费", "硅基流动", "DeepSeek", "通义千问"),
                            selected = preset,
                            labelOf = { it },
                            tabMinWidth = 78.dp,
                            onSelect = ::applyPreset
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
                                text = "提示：DeepSeek 仅支持文本精读；选截图时本软件会自动用「本地离线识字 + DeepSeek 整理」，照样能精准识别！",
                                style = MaterialTheme.typography.bodySmall,
                                color = SoftAmber
                            )
                        }
                    }

                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { incoming ->
                            apiKey = incoming
                            // 若用户直接粘贴智谱格式 Key（hex.alnum），自动切回智谱免费预设省去手动选平台
                            val clean = incoming.trim()
                            if (Regex("^[0-9a-fA-F]{24,48}\\.[A-Za-z0-9]{10,32}$").matches(clean) && preset != "智谱免费") {
                                applyPreset("智谱免费")
                            }
                        },
                        label = { Text("粘贴 $preset API Key") },
                        placeholder = { Text(if (preset == "智谱免费") "粘贴智谱密钥（形如 xxxx.xxxx）" else "粘贴 API Key（sk-...）") },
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

                    // 默认折叠 Base URL 与模型名称，只给进阶中转用户按需展开
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .bounceClickable(pressedScale = 0.98f) { showAiAdvanced = !showAiAdvanced }
                            .padding(vertical = 2.dp, horizontal = 4.dp)
                    ) {
                        Icon(Icons.Default.Tune, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = if (showAiAdvanced) "收起高级参数" else "高级参数（接口地址与模型，默认已配好）",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Icon(
                            if (showAiAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            null,
                            Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    AnimatedVisibility(visible = showAiAdvanced) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                        }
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

            // 卡片 C：北大法宝 MCP 论文接口（选填·即时刷新核心法学论文）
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
                            Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("北大法宝 MCP 论文接口（选填·即时刷新）", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "普通版免配置享每日早 08:00 定时推送；填入个人 Token 可在「每日论文」随时下拉实时拉取 10 篇新核心论文",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    ApiStepGuideAccordion(
                        title = "怎么获取北大法宝 MCP Access Token？（3 步教程）",
                        expanded = showPkulawGuide,
                        onToggle = { showPkulawGuide = !showPkulawGuide },
                        steps = listOf(
                            "登录北大法宝 AI / MCP 开放平台（或法宝账户中心），开通法学期刊 MCP 服务并生成个人 Access Token。",
                            "直接粘贴 Token 到下方输入框（自动兼容带或不带 Bearer 前缀，并采用 Android Keystore 硬件级加密存储）。",
                            "点击「保存并测试接口」（0 积分连通校验），通过后到「征文 → 每日论文」下拉即可随时实时推送 10 篇新论文；清空保存可随时恢复普通定时推送模式。"
                        ),
                        links = listOf(
                            "打开北大法宝 MCP" to "https://www.pkulaw.com/"
                        ),
                        copyDesktopLink = "复制法宝链接发电脑打开" to "https://www.pkulaw.com/",
                        onOpenUrl = { SystemIntents.openUrl(context, it) },
                        onCopyUrl = { url ->
                            SystemIntents.copyToClipboard(context, "北大法宝", url)
                            onToast("已复制北大法宝链接，可在电脑浏览器打开获取 Token")
                        }
                    )

                    OutlinedTextField(
                        value = pkulawKey,
                        onValueChange = { pkulawKey = it },
                        label = { Text("粘贴北大法宝 MCP Access Token") },
                        placeholder = { Text("支持直接粘贴 Token 或 Bearer xxx（留空为普通定时版）") },
                        trailingIcon = {
                            IconButton(onClick = { showPkulawKey = !showPkulawKey }) {
                                Icon(if (showPkulawKey) Icons.Default.VisibilityOff else Icons.Default.Visibility, null)
                            }
                        },
                        visualTransformation = if (showPkulawKey) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { onSavePkulaw(pkulawKey) },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f).height(44.dp)
                        ) { Text(if (pkulawKey.isBlank()) "清空恢复定时" else "仅保存") }
                        Button(
                            onClick = { onTestPkulaw(pkulawKey) },
                            enabled = !isTestingPkulaw && pkulawKey.isNotBlank(),
                            shape = CircleShape,
                            modifier = Modifier.weight(1.25f).height(44.dp)
                        ) {
                            if (isTestingPkulaw) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            else Text("保存并测试接口")
                        }
                    }

                    pkulawTestFeedback?.let { (ok, msg) ->
                        ApiInlineFeedbackBanner(success = ok, message = msg)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (showImportCodeDialog) {
        AlertDialog(
            onDismissRequest = { showImportCodeDialog = false },
            title = { Text("粘贴同学分享的配置口令") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "直接粘贴整条微信消息或以 XTULAW_CFG_V1: 开头的口令即可，系统会自动提取并加密保存到本机。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = importCodeInput,
                        onValueChange = { importCodeInput = it },
                        placeholder = { Text("粘贴 XTULAW_CFG_V1:...") },
                        minLines = 3,
                        maxLines = 5,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val decoded = ApiConfigShareCodec.decode(importCodeInput)
                        if (decoded != null) {
                            showImportCodeDialog = false
                            onImportSharedConfig(decoded)
                        } else {
                            onToast("未识别到有效口令，请确认是否完整复制了 XTULAW_CFG_V1: 开头的内容")
                        }
                    }
                ) { Text("一键导入") }
            },
            dismissButton = {
                TextButton(onClick = { showImportCodeDialog = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun ApiStepGuideAccordion(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    steps: List<String>,
    links: List<Pair<String, String>>,
    copyDesktopLink: Pair<String, String>? = null,
    onOpenUrl: (String) -> Unit,
    onCopyUrl: (String) -> Unit = {}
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

                if (links.isNotEmpty() || copyDesktopLink != null) {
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
                        copyDesktopLink?.let { (label, url) ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f))
                                    .bounceClickable(haptic = true) { onCopyUrl(url) }
                                    .padding(horizontal = 11.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.ContentCopy, null, Modifier.size(14.dp), tint = MintGreen)
                                Text(label, style = MaterialTheme.typography.labelSmall, color = MintGreen)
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
            .adaptiveStatusBarsPadding(sheetTopPadding = 8.dp)
            .adaptiveNavigationBarsPadding(sheetBottomPadding = 8.dp)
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
