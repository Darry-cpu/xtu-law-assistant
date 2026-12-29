package com.xtulaw.assistant.domain

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.xtulaw.assistant.data.local.VerifyStatus
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs

data class ProcessedPhotoResult(
    val savedFile: File,
    val ahashHex: String,
    val exifTimeMs: Long?,
    val verifyStatus: String,
    val verifyNote: String,
    val similarCheckinIndex: Int? = null,
    val similarCheckinTitle: String? = null
)

data class ExistingPhotoFingerprint(
    val indexInYear: Int,
    val title: String,
    val ahashHex: String
)

/**
 * L1 离线照片校验与压缩引擎：
 * 1. 压缩前先从原始 Uri 读取 ExifInterface 拍摄时间与方向旋转（兜底 MediaStore.DATE_TAKEN）；
 * 2. 旋转校正 + 最大边 1600px、质量 80% 压为 WebP 存入应用私有目录；
 * 3. 计算 64-bit 感知哈希 aHash，与本学年已有打卡比对汉明距离（阈值 <= 6）；
 * 4. 异常永不阻塞提交，自动降级为 PENDING_REVIEW 并记录原因。
 */
object PhotoVerifier {

    const val MAX_SIDE_PX = 1600
    const val WEBP_QUALITY = 80
    const val AHASH_DUPLICATE_THRESHOLD = 6
    const val FRESHNESS_WINDOW_HOURS = 24L

    /**
     * 纯 JVM 可测的 64-bit aHash 计算（输入 8x8 = 64 个亮度值 0..255）
     */
    fun computeAhashFromLuma64(luma64: IntArray): String {
        require(luma64.size == 64) { "Expected 64 grayscale samples" }
        var sum = 0L
        for (v in luma64) sum += v
        val avg = sum / 64.0
        var bits = 0UL
        for (i in 0 until 64) {
            if (luma64[i] >= avg) {
                bits = bits or (1UL shl (63 - i))
            }
        }
        return bits.toString(16).padStart(16, '0')
    }

    /**
     * 计算两个 16 位十六进制 64-bit aHash 的汉明距离
     */
    fun hammingDistance(hexA: String, hexB: String): Int {
        if (hexA.length != 16 || hexB.length != 16) return 64
        val a = hexA.toULongOrNull(16) ?: return 64
        val b = hexB.toULongOrNull(16) ?: return 64
        return (a xor b).countOneBits()
    }

    /**
     * 纯逻辑判定 L1 核验状态（供单测直接验证）
     */
    fun evaluateL1Verification(
        exifTimeMs: Long?,
        eventDateIso: String,
        nowMs: Long,
        newAhash: String,
        existingFingerprints: List<ExistingPhotoFingerprint>
    ): Triple<String, String, ExistingPhotoFingerprint?> {
        val reasons = mutableListOf<String>()
        var matchedDuplicate: ExistingPhotoFingerprint? = null

        // 1) aHash 感知哈希去重
        for (fp in existingFingerprints) {
            if (fp.ahashHex.length == 16) {
                val dist = hammingDistance(newAhash, fp.ahashHex)
                if (dist <= AHASH_DUPLICATE_THRESHOLD) {
                    matchedDuplicate = fp
                    reasons.add("与本学年已有打卡《${fp.title}》照片高度相似（汉明距离 $dist）")
                    break
                }
            }
        }

        // 2) EXIF 时间新鲜度校验（对照讲座日与当前时间）
        if (exifTimeMs == null || exifTimeMs <= 0L) {
            reasons.add("未读取到照片拍摄时间（可能经相册/微信剥离 EXIF）")
        } else {
            val eventStartMs = runCatching {
                LocalDate.parse(eventDateIso.take(10))
                    .atTime(12, 0)
                    .atZone(ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli()
            }.getOrNull()

            val diffNowHours = abs(nowMs - exifTimeMs) / (3600_000L)
            val diffEventHours = if (eventStartMs != null) abs(eventStartMs - exifTimeMs) / (3600_000L) else Long.MAX_VALUE
            if (diffNowHours > FRESHNESS_WINDOW_HOURS && diffEventHours > FRESHNESS_WINDOW_HOURS + 12L) {
                reasons.add("照片拍摄时间与讲座日期偏差超过 24 小时")
            }
        }

        return if (reasons.isEmpty()) {
            Triple(VerifyStatus.VERIFIED, "已通过 L1 离线时间与去重核验", null)
        } else {
            Triple(VerifyStatus.PENDING_REVIEW, reasons.joinToString("；"), matchedDuplicate)
        }
    }

    /**
     * 完整处理入口：读原始 EXIF -> 解码并按方向旋转 -> 计算 aHash -> 压 WebP 落盘 -> L1 判定
     */
    fun processAndSavePhoto(
        context: Context,
        sourceUri: Uri,
        eventDateIso: String,
        existingFingerprints: List<ExistingPhotoFingerprint>
    ): ProcessedPhotoResult {
        val (exifTimeMs, orientation) = readExifBeforeCompress(context, sourceUri)
        val bitmap = decodeScaledAndRotatedBitmap(context, sourceUri, orientation, MAX_SIDE_PX)
            ?: throw IllegalStateException("无法解码所选图片，请重新拍照或换一张图片")

        val ahash = computeAhashFromBitmap(bitmap)

        val outDir = File(context.filesDir, "checkin_photos").apply { mkdirs() }
        val outFile = File(outDir, "checkin_${System.currentTimeMillis()}.webp")
        val saved = saveAsWebpOrJpeg(bitmap, outFile)
        bitmap.recycle()

        val (status, note, dup) = evaluateL1Verification(
            exifTimeMs = exifTimeMs,
            eventDateIso = eventDateIso,
            nowMs = System.currentTimeMillis(),
            newAhash = ahash,
            existingFingerprints = existingFingerprints
        )

        return ProcessedPhotoResult(
            savedFile = saved,
            ahashHex = ahash,
            exifTimeMs = exifTimeMs,
            verifyStatus = status,
            verifyNote = note,
            similarCheckinIndex = dup?.indexInYear,
            similarCheckinTitle = dup?.title
        )
    }

    private fun readExifBeforeCompress(context: Context, uri: Uri): Pair<Long?, Int> {
        var exifTime: Long? = null
        var orientation = ExifInterface.ORIENTATION_NORMAL

        runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val exif = ExifInterface(input)
                orientation = exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
                val dtStr = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                if (!dtStr.isNullOrBlank()) {
                    val fmt = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US)
                    exifTime = runCatching { fmt.parse(dtStr)?.time }.getOrNull()
                }
            }
        }

        // Photo Picker 剥离 EXIF 时，回退查 MediaStore.Images.Media.DATE_TAKEN
        if (exifTime == null) {
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(MediaStore.Images.Media.DATE_TAKEN, MediaStore.Images.Media.DATE_ADDED),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val takenIdx = cursor.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
                        val taken = if (takenIdx >= 0) cursor.getLong(takenIdx) else 0L
                        if (taken > 0L) {
                            exifTime = taken
                        } else {
                            val addedIdx = cursor.getColumnIndex(MediaStore.Images.Media.DATE_ADDED)
                            val added = if (addedIdx >= 0) cursor.getLong(addedIdx) else 0L
                            if (added > 0L) exifTime = added * 1000L
                        }
                    }
                }
            }
        }

        return exifTime to orientation
    }

    private fun decodeScaledAndRotatedBitmap(
        context: Context,
        uri: Uri,
        orientation: Int,
        maxSide: Int
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        val longer = maxOf(bounds.outWidth, bounds.outHeight)
        while (longer / sample > maxSide * 2) sample *= 2

        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        var bmp = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        } ?: return null

        // EXIF 方向校正
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
        }
        if (!matrix.isIdentity) {
            val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
            if (rotated != bmp) bmp.recycle()
            bmp = rotated
        }

        val scale = maxSide.toFloat() / maxOf(bmp.width, bmp.height)
        if (scale < 1f) {
            val w = (bmp.width * scale).toInt().coerceAtLeast(1)
            val h = (bmp.height * scale).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(bmp, w, h, true)
            if (scaled != bmp) bmp.recycle()
            bmp = scaled
        }
        return bmp
    }

    fun computeAhashFromBitmap(bitmap: Bitmap): String {
        val small = Bitmap.createScaledBitmap(bitmap, 8, 8, true)
        val luma = IntArray(64)
        var idx = 0
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                val pixel = small.getPixel(x, y)
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                luma[idx++] = ((299 * r + 587 * g + 114 * b) / 1000)
            }
        }
        if (small != bitmap) small.recycle()
        return computeAhashFromLuma64(luma)
    }

    @Suppress("DEPRECATION")
    private fun saveAsWebpOrJpeg(bitmap: Bitmap, webpTarget: File): File {
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            Bitmap.CompressFormat.WEBP
        }
        val ok = runCatching {
            FileOutputStream(webpTarget).use { fos ->
                bitmap.compress(format, WEBP_QUALITY, fos)
            }
        }.getOrDefault(false)

        if (ok && webpTarget.exists() && webpTarget.length() > 0L) {
            return webpTarget
        }
        val jpgFallback = File(webpTarget.parentFile, webpTarget.nameWithoutExtension + ".jpg")
        FileOutputStream(jpgFallback).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, WEBP_QUALITY, fos)
        }
        return jpgFallback
    }
}
