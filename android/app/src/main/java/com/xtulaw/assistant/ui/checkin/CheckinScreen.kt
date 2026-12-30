package com.xtulaw.assistant.ui.checkin

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.xtulaw.assistant.data.local.AcademicYearGoalEntity
import com.xtulaw.assistant.data.local.AppSettings
import com.xtulaw.assistant.data.local.LectureCheckinEntity
import com.xtulaw.assistant.data.local.VerifyStatus
import com.xtulaw.assistant.domain.AcademicYearRule
import com.xtulaw.assistant.domain.ProcessedPhotoResult
import com.xtulaw.assistant.ui.PendingCheckinPrefill
import com.xtulaw.assistant.ui.common.GlassCard
import com.xtulaw.assistant.ui.common.GlassCircleIconButton
import com.xtulaw.assistant.ui.common.LiquidGlassSurface
import com.xtulaw.assistant.ui.common.LocalIsTabletSheet
import com.xtulaw.assistant.ui.common.SoftPillBadge
import com.xtulaw.assistant.ui.common.SystemIntents
import com.xtulaw.assistant.ui.common.adaptiveNavigationBarsPadding
import com.xtulaw.assistant.ui.common.adaptiveStatusBarsPadding
import com.xtulaw.assistant.ui.common.bounceClickable
import com.xtulaw.assistant.ui.theme.MintGreen
import com.xtulaw.assistant.ui.theme.SoftAmber
import com.xtulaw.assistant.ui.theme.SoftCoral
import com.xtulaw.assistant.ui.theme.StatusAmberBgDark
import com.xtulaw.assistant.ui.theme.StatusAmberBgLight
import com.xtulaw.assistant.ui.theme.StatusGreenBgDark
import com.xtulaw.assistant.ui.theme.StatusGreenBgLight
import java.io.File
import java.time.LocalDate

@Composable
fun CheckinScreen(
    selectedYearCode: String,
    goals: List<AcademicYearGoalEntity>,
    yearCheckins: List<LectureCheckinEntity>,
    allCheckins: List<LectureCheckinEntity>,
    settings: AppSettings,
    pendingPrefill: PendingCheckinPrefill?,
    isBusy: Boolean,
    isWideScreen: Boolean,
    onBack: () -> Unit,
    onSelectYear: (String) -> Unit,
    onClearPrefill: () -> Unit,
    onOpenCheckinDetail: (LectureCheckinEntity) -> Unit,
    onPreparePhoto: (Uri, String, String, (ProcessedPhotoResult) -> Unit, (String) -> Unit) -> Unit,
    onCommitCheckin: (String, String?, String, String, String, String, String, ProcessedPhotoResult, () -> Unit) -> Unit,
    onExportZip: (String) -> Unit,
    onToast: (String) -> Unit
) {
    BackHandler(onBack = onBack)
    val currentGoal = remember(goals, selectedYearCode, settings.defaultTargetCount) {
        goals.firstOrNull { it.yearCode == selectedYearCode }
            ?: AcademicYearRule.parseYearCode(selectedYearCode).let {
                AcademicYearGoalEntity(it.yearCode, it.startIso, it.endIso, settings.defaultTargetCount)
            }
    }

    val yearOptions = remember(goals, allCheckins) {
        val codes = buildSet {
            goals.forEach { add(it.yearCode) }
            allCheckins.forEach { add(it.yearCode) }
        }
        AcademicYearRule.availableYearCodes(existingCodes = codes)
    }

    val countedCheckins = remember(yearCheckins, settings.countVerifiedOnly) {
        if (settings.countVerifiedOnly) yearCheckins.filter { it.verifyStatus == VerifyStatus.VERIFIED } else yearCheckins
    }
    val completedCount = countedCheckins.size
    val targetCount = currentGoal.targetCount.coerceAtLeast(1)
    val slotCount = maxOf(targetCount, yearCheckins.size)
    val daysLeft = AcademicYearRule.daysRemaining(selectedYearCode)
    val defaultInfo = AcademicYearRule.defaultYearForDate()

    var showYearMenu by remember { mutableStateOf(false) }
    var activeSheetPrefill by remember { mutableStateOf<PendingCheckinPrefill?>(null) }

    LaunchedEffect(pendingPrefill) {
        if (pendingPrefill != null) {
            activeSheetPrefill = pendingPrefill
            onClearPrefill()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .adaptiveStatusBarsPadding(sheetTopPadding = 8.dp)
            .adaptiveNavigationBarsPadding(sheetBottomPadding = 8.dp)
    ) {
        // 二级拍照打卡页顶栏：返回按钮 + 学年选择胶囊 + 新增打卡按钮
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

            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                LiquidGlassSurface(
                    shape = CircleShape,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .height(40.dp)
                        .bounceClickable(pressedScale = 0.95f, haptic = true) { showYearMenu = true }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "$selectedYearCode 学年",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Icon(Icons.Default.ArrowDropDown, null, Modifier.size(18.dp))
                    }
                }
                DropdownMenu(
                    expanded = showYearMenu,
                    onDismissRequest = { showYearMenu = false }
                ) {
                    yearOptions.forEach { code ->
                        DropdownMenuItem(
                            text = { Text("$code 学年（9月–次年6月）") },
                            onClick = {
                                showYearMenu = false
                                onSelectYear(code)
                            }
                        )
                    }
                }
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .bounceClickable(pressedScale = 0.88f, haptic = true) {
                        activeSheetPrefill = PendingCheckinPrefill(eventDate = LocalDate.now().toString())
                    }
            ) {
                Icon(Icons.Default.Add, contentDescription = "新增打卡", tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }

        LazyVerticalGrid(
            columns = if (isWideScreen) GridCells.Fixed(4) else GridCells.Fixed(2),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 32.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // 1. 年度进度极简大卡
            item(span = { GridItemSpan(maxLineSpan) }) {
                GlassCard(cornerRadius = 24.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp)
                    ) {
                        SmoothProgressRing(
                            completed = completedCount,
                            target = targetCount,
                            modifier = Modifier.size(104.dp)
                        )

                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = if (completedCount >= targetCount) "本学年听讲已达标" else "还差 ${targetCount - completedCount} 场达标",
                                style = MaterialTheme.typography.titleLarge,
                                color = if (completedCount >= targetCount) MintGreen else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (defaultInfo.isSummerBreak && selectedYearCode == defaultInfo.yearCode) {
                                    "暑假归档期 · 可直接导出期末听讲证明"
                                } else {
                                    "距 6 月 30 日还有 $daysLeft 天"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(Modifier.height(4.dp))

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(
                                            if (yearCheckins.isNotEmpty()) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.surfaceVariant
                                        )
                                        .bounceClickable(
                                            enabled = !isBusy && yearCheckins.isNotEmpty(),
                                            pressedScale = 0.94f,
                                            haptic = true
                                        ) { onExportZip(selectedYearCode) }
                                        .padding(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Default.FileDownload,
                                            contentDescription = null,
                                            tint = if (yearCheckins.isNotEmpty()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = "导出证明包",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (yearCheckins.isNotEmpty()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. 8 格极简集章相框墙
            val orderedAsc = yearCheckins.sortedBy { it.eventDate }
            items(slotCount) { index ->
                val record = orderedAsc.getOrNull(index)
                if (record != null) {
                    StampPhotoCard(
                        slotNumber = index + 1,
                        record = record,
                        onClick = { onOpenCheckinDetail(record) }
                    )
                } else {
                    EmptyStampSlot(
                        slotNumber = index + 1,
                        onClick = {
                            activeSheetPrefill = PendingCheckinPrefill(eventDate = LocalDate.now().toString())
                        }
                    )
                }
            }
        }
    }

    if (activeSheetPrefill != null) {
        AddCheckinBottomSheet(
            prefill = activeSheetPrefill!!,
            isBusy = isBusy,
            onDismiss = { activeSheetPrefill = null },
            onPreparePhoto = onPreparePhoto,
            onCommit = { year, lectureId, title, speaker, date, location, note, processed ->
                onCommitCheckin(year, lectureId, title, speaker, date, location, note, processed) {
                    activeSheetPrefill = null
                }
            },
            onToast = onToast
        )
    }
}

@Composable
private fun SmoothProgressRing(
    completed: Int,
    target: Int,
    modifier: Modifier = Modifier
) {
    val rawProgress = (completed.toFloat() / target.coerceAtLeast(1)).coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(700, easing = FastOutSlowInEasing),
        label = "ringSweep"
    )
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val primary = MaterialTheme.colorScheme.primary
    val done = completed >= target
    val ringBrush = if (done) {
        Brush.sweepGradient(listOf(MintGreen, Color(0xFF5EEAD4), MintGreen))
    } else {
        Brush.sweepGradient(listOf(primary, Color(0xFF60A5FA), primary))
    }

    Box(contentAlignment = Alignment.Center, modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 10.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            if (animatedProgress > 0f) {
                drawArc(
                    brush = ringBrush,
                    startAngle = -90f,
                    sweepAngle = 360f * animatedProgress,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "$completed/$target",
                style = MaterialTheme.typography.headlineSmall,
                color = if (done) MintGreen else primary
            )
            Text(
                text = "已打卡",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StampPhotoCard(
    slotNumber: Int,
    record: LectureCheckinEntity,
    onClick: () -> Unit
) {
    val isVerified = record.verifyStatus == VerifyStatus.VERIFIED
    GlassCard(
        cornerRadius = 18.dp,
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.92f)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val photoFile = File(record.photoPath)
            if (photoFile.exists()) {
                AsyncImage(
                    model = photoFile,
                    contentDescription = record.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )
            }

            // 底部沉浸渐变文字层
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(92.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                        )
                    )
            )

            // 顶部极简序号与状态点
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp)
            ) {
                SoftPillBadge(
                    text = "#${slotNumber.toString().padStart(2, '0')}",
                    containerColor = Color.Black.copy(alpha = 0.52f),
                    contentColor = Color.White
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(if (isVerified) MintGreen else SoftAmber)
                ) {
                    Icon(
                        imageVector = if (isVerified) Icons.Default.CheckCircle else Icons.Default.Warning,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = record.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = record.eventDate,
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.8f)
                )
            }
        }
    }
}

@Composable
private fun EmptyStampSlot(slotNumber: Int, onClick: () -> Unit) {
    val isDark = isSystemInDarkTheme()
    val shape = RoundedCornerShape(18.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.92f)
            .bounceClickable(pressedScale = 0.96f, haptic = true, onClick = onClick)
            .clip(shape)
            .background(if (isDark) Color(0xFF13151C) else Color.White.copy(alpha = 0.72f))
            .border(
                width = 1.dp,
                color = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f),
                shape = shape
            )
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f))
            ) {
                Icon(
                    imageVector = Icons.Default.CameraAlt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = "第 $slotNumber 场",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "轻点拍照打卡",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

/**
 * 极简圆角底部抽屉：2 步完成打卡（选照片 + 核对讲座名），小白零压力
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddCheckinBottomSheet(
    prefill: PendingCheckinPrefill,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onPreparePhoto: (Uri, String, String, (ProcessedPhotoResult) -> Unit, (String) -> Unit) -> Unit,
    onCommit: (String, String?, String, String, String, String, String, ProcessedPhotoResult) -> Unit,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    val isDark = isSystemInDarkTheme()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var title by remember(prefill) { mutableStateOf(prefill.title) }
    var speaker by remember(prefill) { mutableStateOf(prefill.speaker) }
    var eventDate by remember(prefill) { mutableStateOf(prefill.eventDate.ifBlank { LocalDate.now().toString() }) }
    var location by remember(prefill) { mutableStateOf(prefill.location) }
    var reflection by remember(prefill) { mutableStateOf("") }
    var showExtraFields by remember(prefill) { mutableStateOf(prefill.lectureId == null) }
    var committing by remember(prefill) { mutableStateOf(false) }

    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var processedPhoto by remember { mutableStateOf<ProcessedPhotoResult?>(null) }
    var duplicateWarningPhoto by remember { mutableStateOf<ProcessedPhotoResult?>(null) }

    fun cleanupUncommittedPhotos() {
        processedPhoto?.let { runCatching { it.savedFile.delete() } }
        duplicateWarningPhoto?.let { runCatching { it.savedFile.delete() } }
        processedPhoto = null
        duplicateWarningPhoto = null
    }

    fun handlePickedUri(uri: Uri) {
        val targetYear = AcademicYearRule.yearCodeForEventDate(eventDate)
        onPreparePhoto(
            uri,
            targetYear,
            eventDate,
            { result ->
                if (result.similarCheckinTitle != null) {
                    duplicateWarningPhoto?.let { prev ->
                        if (prev.savedFile.absolutePath != result.savedFile.absolutePath) {
                            runCatching { prev.savedFile.delete() }
                        }
                    }
                    duplicateWarningPhoto = result
                } else {
                    processedPhoto?.let { prev ->
                        if (prev.savedFile.absolutePath != result.savedFile.absolutePath) {
                            runCatching { prev.savedFile.delete() }
                        }
                    }
                    processedPhoto = result
                }
            },
            { err -> onToast(err) }
        )
    }

    val takePictureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pendingCameraUri
        if (ok && uri != null) handlePickedUri(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val out = SystemIntents.createCameraOutputUri(context)
            pendingCameraUri = out
            takePictureLauncher.launch(out)
        } else {
            onToast("未授予相机权限，可直接点右侧从相册选图")
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) handlePickedUri(uri)
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (!committing) cleanupUncommittedPhotos()
            onDismiss()
        },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = if (prefill.lectureId != null) "现场拍照打卡" else "新增听讲打卡",
                style = MaterialTheme.typography.titleLarge
            )

            // 1. 两个大圆角直觉式拍照/选图卡片
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                PhotoActionTile(
                    icon = Icons.Default.CameraAlt,
                    title = "现场拍照",
                    subtitle = "立刻拍一张留证",
                    enabled = !isBusy,
                    onClick = {
                        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                            PackageManager.PERMISSION_GRANTED
                        if (granted) {
                            val out = SystemIntents.createCameraOutputUri(context)
                            pendingCameraUri = out
                            takePictureLauncher.launch(out)
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                PhotoActionTile(
                    icon = Icons.Default.PhotoLibrary,
                    title = "相册选图",
                    subtitle = "补传刚拍好的照片",
                    enabled = !isBusy,
                    onClick = {
                        galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            if (isBusy) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(vertical = 4.dp)
                ) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("正在压缩保存照片…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            processedPhoto?.let { res ->
                val ok = res.verifyStatus == VerifyStatus.VERIFIED
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (ok) (if (isDark) StatusGreenBgDark else StatusGreenBgLight)
                            else (if (isDark) StatusAmberBgDark else StatusAmberBgLight)
                        )
                        .padding(10.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AsyncImage(
                            model = res.savedFile,
                            contentDescription = "已选照片",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(165.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                        Text(
                            text = if (ok) "✓ 照片已确认有效" else "提示：${res.verifyNote}（不影响正常提交）",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (ok) MintGreen else SoftAmber
                        )
                    }
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("讲座名称") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = reflection,
                onValueChange = { reflection = it },
                label = { Text("一句话听讲心得（选填）") },
                minLines = 2,
                maxLines = 3,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            TextButton(onClick = { showExtraFields = !showExtraFields }) {
                Text(if (showExtraFields) "收起日期与地点" else "修改日期、主讲人或地点")
                Icon(if (showExtraFields) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
            }

            if (showExtraFields) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = eventDate,
                        onValueChange = { eventDate = it },
                        label = { Text("日期") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = speaker,
                        onValueChange = { speaker = it },
                        label = { Text("主讲人") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text("地点") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Button(
                onClick = {
                    if (committing) return@Button
                    val photo = processedPhoto ?: return@Button
                    committing = true
                    val targetYear = AcademicYearRule.yearCodeForEventDate(eventDate)
                    onCommit(targetYear, prefill.lectureId, title, speaker, eventDate, location, reflection, photo)
                },
                enabled = title.isNotBlank() && processedPhoto != null && !isBusy && !committing,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(if (committing) "正在提交…" else "完成打卡", style = MaterialTheme.typography.labelLarge)
            }
        }
    }

    duplicateWarningPhoto?.let { dup ->
        AlertDialog(
            onDismissRequest = {
                runCatching { dup.savedFile.delete() }
                duplicateWarningPhoto = null
            },
            title = { Text("这张照片好像用过了") },
            text = {
                Text("它和之前打卡《${dup.similarCheckinTitle}》的照片非常像。为免期末审核误判，建议重拍一张；如果确实没问题，也可以继续提交。")
            },
            confirmButton = {
                Button(onClick = {
                    processedPhoto?.let { prev ->
                        if (prev.savedFile.absolutePath != dup.savedFile.absolutePath) {
                            runCatching { prev.savedFile.delete() }
                        }
                    }
                    processedPhoto = dup
                    duplicateWarningPhoto = null
                }) { Text("仍然提交") }
            },
            dismissButton = {
                TextButton(onClick = {
                    runCatching { dup.savedFile.delete() }
                    duplicateWarningPhoto = null
                }) { Text("换一张") }
            }
        )
    }
}

@Composable
private fun PhotoActionTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (isDark) Color(0xFF1D202A) else Color(0xFFF1F4FA))
            .bounceClickable(enabled = enabled, pressedScale = 0.95f, haptic = true, onClick = onClick)
            .padding(16.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
            ) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            }
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * 沉浸式全屏「打卡凭证二级详情页」
 */
@Composable
fun CheckinDetailPage(
    record: LectureCheckinEntity,
    onBack: () -> Unit,
    onSave: (String, String, String, String, String) -> Unit,
    onDelete: () -> Unit
) {
    BackHandler(onBack = onBack)
    val isDark = isSystemInDarkTheme()
    val inTabletSheet = LocalIsTabletSheet.current
    var title by remember(record.id) { mutableStateOf(record.title) }
    var speaker by remember(record.id) { mutableStateOf(record.speaker) }
    var location by remember(record.id) { mutableStateOf(record.location) }
    var eventDate by remember(record.id) { mutableStateOf(record.eventDate) }
    var note by remember(record.id) { mutableStateOf(record.reflectionNote) }
    var confirmDelete by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 96.dp)
        ) {
            // 顶部沉浸式现场照（平板浮窗限高居中，下方编辑表单立即可见）
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (inTabletSheet) Modifier.heightIn(min = 220.dp, max = 340.dp) else Modifier)
                    .background(Color(0xFF0B0D13))
            ) {
                val f = File(record.photoPath)
                if (f.exists()) {
                    AsyncImage(
                        model = f,
                        contentDescription = record.title,
                        contentScale = if (inTabletSheet) ContentScale.Fit else ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (inTabletSheet) Modifier.heightIn(max = 340.dp) else Modifier)
                    )
                } else {
                    Box(modifier = Modifier.fillMaxWidth().height(200.dp))
                }
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .adaptiveStatusBarsPadding(sheetTopPadding = 8.dp)
                        .padding(16.dp)
                ) {
                    GlassCircleIconButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        onClick = onBack
                    )
                    GlassCircleIconButton(
                        icon = Icons.Default.Delete,
                        contentDescription = "删除",
                        tint = SoftCoral,
                        onClick = { confirmDelete = true }
                    )
                }
            }

            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val ok = record.verifyStatus == VerifyStatus.VERIFIED
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (ok) (if (isDark) StatusGreenBgDark else StatusGreenBgLight)
                            else (if (isDark) StatusAmberBgDark else StatusAmberBgLight)
                        )
                        .padding(12.dp)
                ) {
                    Text(
                        text = if (ok) "✓ 现场照片已通过时间与重复检查" else "待核对：${record.verifyNote}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (ok) MintGreen else SoftAmber
                    )
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("讲座名称") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = eventDate,
                        onValueChange = { eventDate = it },
                        label = { Text("日期") },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = speaker,
                        onValueChange = { speaker = it },
                        label = { Text("主讲人") },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text("地点") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("听讲心得") },
                    minLines = 3,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        LiquidGlassSurface(
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            shadowElevation = 14.dp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .adaptiveNavigationBarsPadding(sheetBottomPadding = 4.dp)
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Button(
                    onClick = { onSave(title, speaker, location, eventDate, note) },
                    enabled = title.isNotBlank(),
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("保存修改", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除这次打卡记录？") },
            text = { Text("删除后照片与记录无法恢复。") },
            confirmButton = {
                Button(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("取消") }
            }
        )
    }
}
