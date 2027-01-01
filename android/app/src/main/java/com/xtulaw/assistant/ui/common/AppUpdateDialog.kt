package com.xtulaw.assistant.ui.common

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.xtulaw.assistant.BuildConfig
import com.xtulaw.assistant.R
import com.xtulaw.assistant.data.remote.AppUpdateInfo
import com.xtulaw.assistant.data.remote.AppUpdateManager
import com.xtulaw.assistant.ui.AppUpdateDialogState
import com.xtulaw.assistant.ui.theme.MintGreen
import com.xtulaw.assistant.ui.theme.SoftAmber
import com.xtulaw.assistant.ui.theme.SoftCoral

/**
 * 强提醒可跳过的应用更新液态玻璃弹窗：
 * - 不可误触遮罩或返回键关闭，必须明确点击「立即更新」或「跳过本次 / 忽略此版本」；
 * - 点击更新后弹窗内直接流式下载安装包并展示丝滑进度条；
 * - 下载完毕自动检测安装权限并一键拉起系统安装器（授权返回后自动续装，无需重下）。
 */
@Composable
fun AppUpdateModalDialog(
    state: AppUpdateDialogState,
    onStartDownload: (AppUpdateInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onRetryInstall: () -> Unit,
    onDismiss: (skipThisVersion: Boolean) -> Unit
) {
    if (state is AppUpdateDialogState.Hidden) return

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isDark = isSystemInDarkTheme()

    // 仅在缺少「允许安装未知来源应用」权限、从系统设置页返回后自动继续拉起安装器；避免用户点取消安装后陷入死循环
    DisposableEffect(lifecycleOwner, state) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME &&
                state is AppUpdateDialogState.ReadyToInstall &&
                state.needsPermission
            ) {
                onRetryInstall()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val info = when (state) {
        is AppUpdateDialogState.Available -> state.info
        is AppUpdateDialogState.Downloading -> state.info
        is AppUpdateDialogState.ReadyToInstall -> state.info
        is AppUpdateDialogState.Error -> state.info
        AppUpdateDialogState.Hidden -> return
    }

    Dialog(
        onDismissRequest = { /* 强制弹窗：需显式点击跳过按钮，防误触丢失更新提示 */ },
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        LiquidGlassSurface(
            shape = RoundedCornerShape(28.dp),
            shadowElevation = 24.dp,
            darkAlpha = 0.96f,
            lightAlpha = 0.98f,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .widthIn(max = 420.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                // 顶部渐变视觉横幅（自动跟随当前主题配色：经典蓝 / 湘大红）
                val bannerPrimary = MaterialTheme.colorScheme.primary
                val bannerContainer = MaterialTheme.colorScheme.primaryContainer
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                if (isDark) listOf(bannerContainer, androidx.compose.ui.graphics.lerp(bannerContainer, bannerPrimary, 0.28f))
                                else listOf(bannerPrimary, androidx.compose.ui.graphics.lerp(bannerPrimary, Color.White, 0.22f))
                            )
                        )
                        .padding(horizontal = 22.dp, vertical = 20.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.brand_avatar),
                            contentDescription = "湘大法学助手",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(16.dp))
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            SoftPillBadge(
                                text = "发现新版本 · ${info.tagName}",
                                containerColor = Color.White.copy(alpha = 0.22f),
                                contentColor = Color.White
                            )
                            Text(
                                text = info.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 2
                            )
                            val meta = buildList {
                                add("当前 v${BuildConfig.VERSION_NAME} → v${info.versionName}")
                                if (info.apkSizeBytes > 0L) add(AppUpdateManager.formatBytes(info.apkSizeBytes))
                            }.joinToString(" · ")
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.86f)
                            )
                        }
                    }
                }

                // 中间更新内容与状态区
                Column(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    // 更新日志
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp, max = 180.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "本次更新内容",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = info.changelog,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    when (state) {
                        is AppUpdateDialogState.Available -> {
                            Button(
                                onClick = { onStartDownload(info) },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Default.Download, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("立即自动下载更新", style = MaterialTheme.typography.labelLarge)
                            }

                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                TextButton(onClick = { onDismiss(false) }) {
                                    Text("暂不更新（跳过）", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                TextButton(onClick = { onDismiss(true) }) {
                                    Text("忽略此版本", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f))
                                }
                            }
                        }

                        is AppUpdateDialogState.Downloading -> {
                            val prog = state.progress
                            val animatedFraction by animateFloatAsState(
                                targetValue = prog.fraction.coerceIn(0f, 1f),
                                animationSpec = tween(180, easing = FastOutSlowInEasing),
                                label = "apkDownloadProgress"
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "正在下载安装包（${prog.sourceLabel.ifBlank { "连接中" }}）",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (prog.percent >= 0) "${prog.percent}%" else AppUpdateManager.formatBytes(prog.downloadedBytes),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                if (prog.fraction >= 0f) {
                                    LinearProgressIndicator(
                                        progress = { animatedFraction },
                                        color = MaterialTheme.colorScheme.primary,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                        strokeCap = StrokeCap.Round,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(CircleShape)
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        color = MaterialTheme.colorScheme.primary,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                        strokeCap = StrokeCap.Round,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(CircleShape)
                                    )
                                }

                                val speedStr = AppUpdateManager.formatSpeed(prog.speedBytesPerSec)
                                val detailBytes = buildString {
                                    if (prog.totalBytes > 0L) {
                                        append("${AppUpdateManager.formatBytes(prog.downloadedBytes)} / ${AppUpdateManager.formatBytes(prog.totalBytes)}")
                                    } else {
                                        append("已下载 ${AppUpdateManager.formatBytes(prog.downloadedBytes)}")
                                    }
                                    if (speedStr.isNotEmpty()) append(" · $speedStr")
                                }
                                Text(
                                    text = detailBytes,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            OutlinedButton(
                                onClick = onCancelDownload,
                                shape = CircleShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                            ) {
                                Text("取消下载")
                            }
                        }

                        is AppUpdateDialogState.ReadyToInstall -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background((if (state.needsPermission) SoftAmber else MintGreen).copy(alpha = 0.14f))
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Icon(
                                    imageVector = if (state.needsPermission) Icons.Default.Security else Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = if (state.needsPermission) SoftAmber else MintGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (state.needsPermission) {
                                        "安装包已下载完成！首次更新需允许「湘大法学助手」安装应用，授权返回后将自动安装。"
                                    } else {
                                        "安装包已校验就绪，如未自动弹出系统安装界面，请点下方按钮安装。"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (state.needsPermission) SoftAmber else MintGreen
                                )
                            }

                            Button(
                                onClick = {
                                    if (state.needsPermission) {
                                        SystemIntents.openInstallUnknownAppsSettings(context)
                                    } else {
                                        onRetryInstall()
                                    }
                                },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (state.needsPermission) SoftAmber else MintGreen
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Default.SystemUpdate, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (state.needsPermission) "去开启安装权限并继续" else "立即安装新版本",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }

                            TextButton(
                                onClick = { onDismiss(false) },
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            ) {
                                Text("稍后再装（跳过）", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }

                        is AppUpdateDialogState.Error -> {
                            Text(
                                text = "下载失败：${state.message}",
                                style = MaterialTheme.typography.bodySmall,
                                color = SoftCoral,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = { onStartDownload(info) },
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                ) {
                                    Icon(Icons.Default.Refresh, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("重试下载")
                                }
                                val browserUrl = AppUpdateManager.preferredBrowserDownloadUrl(info)
                                if (browserUrl.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = { SystemIntents.openUrl(context, browserUrl) },
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(44.dp)
                                    ) {
                                        Icon(Icons.Default.OpenInBrowser, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("浏览器加速下")
                                    }
                                }
                            }

                            TextButton(
                                onClick = { onDismiss(false) },
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            ) {
                                Text("跳过本次更新", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }

                        AppUpdateDialogState.Hidden -> Unit
                    }
                }
            }
        }
    }
}
