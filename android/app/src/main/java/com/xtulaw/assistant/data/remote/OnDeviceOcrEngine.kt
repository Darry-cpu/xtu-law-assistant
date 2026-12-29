package com.xtulaw.assistant.data.remote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.time.LocalDate
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 端侧免费离线中文 OCR 引擎（基于 Google ML Kit Bundled Chinese 模型）：
 * - 模型随 APK 打包，纯本地端侧推理，零网络请求、零 API Key、不依赖 GMS；
 * - 针对微信征文超长截图自动做重叠分片识别，避免缩放压糊文字；
 * - 针对湘大法学学部讲座海报内置时间（含上下午/晚上换算）、地点与腾讯会议号结构化抽取。
 */
object OnDeviceOcrEngine {

    /**
     * 从相册/分享 Uri 离线提取全部中文与英文文本（支持超长微信截图自动分片）
     */
    suspend fun recognizeFromUri(context: Context, imageUri: Uri): String {
        val bitmap = decodeOrientedBitmap(context, imageUri)
            ?: throw IllegalStateException("无法读取所选图片，请重新选择截图")
        return try {
            recognizeBitmapWithTiling(bitmap)
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    /**
     * 对已解码的 Bitmap 执行离线中文 OCR（供湘大官网讲座海报免 Key 识图使用）
     */
    suspend fun recognizeBitmap(bitmap: Bitmap): String = recognizeBitmapWithTiling(bitmap)

    /**
     * 安全按需缩放解码海报字节数组，避免 5000px+ 超大高清海报直接全量解码触发 OOM
     */
    fun decodeScaledBitmap(rawBytes: ByteArray, maxWidth: Int = 2000): Bitmap? {
        if (rawBytes.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxWidth) sample *= 2
        while ((bounds.outWidth.toLong() / sample) * (bounds.outHeight.toLong() / sample) > 16_000_000L) {
            sample *= 2
        }
        return BitmapFactory.decodeByteArray(
            rawBytes,
            0,
            rawBytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample }
        )
    }

    private suspend fun recognizeBitmapWithTiling(bitmap: Bitmap): String {
        val recognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
        try {
            val h = bitmap.height
            val w = bitmap.width
            // 普通海报/单屏截图直接识别；超长微信截图按 2200px 高度分片（带 160px 重叠防止文字被切半）
            if (h <= 2600 || w <= 0) {
                return runRecognizer(recognizer, InputImage.fromBitmap(bitmap, 0)).trim()
            }
            val tileHeight = 2200
            val overlap = 160
            val step = (tileHeight - overlap).coerceAtLeast(800)
            val lines = LinkedHashSet<String>()
            var y = 0
            var slices = 0
            while (y < h && slices < 6) {
                val sliceH = (h - y).coerceAtMost(tileHeight)
                if (sliceH < 32) break
                val slice = Bitmap.createBitmap(bitmap, 0, y, w, sliceH)
                try {
                    val partText = runRecognizer(recognizer, InputImage.fromBitmap(slice, 0))
                    partText.lineSequence()
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .forEach { lines.add(it) }
                } finally {
                    if (!slice.isRecycled) slice.recycle()
                }
                if (y + sliceH >= h) break
                y += step
                slices++
            }
            return lines.joinToString("\n").trim()
        } finally {
            runCatching { recognizer.close() }
        }
    }

    private suspend fun runRecognizer(
        recognizer: com.google.mlkit.vision.text.TextRecognizer,
        image: InputImage
    ): String = suspendCancellableCoroutine { cont ->
        recognizer.process(image)
            .addOnSuccessListener { result ->
                if (cont.isActive) cont.resume(result.text.orEmpty())
            }
            .addOnFailureListener { err ->
                if (cont.isActive) cont.resumeWithException(err)
            }
    }

    private fun decodeOrientedBitmap(context: Context, imageUri: Uri): Bitmap? {
        val rotation = runCatching {
            context.contentResolver.openInputStream(imageUri)?.use { ins ->
                when (ExifInterface(ins).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        }.getOrDefault(0f)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(imageUri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        // 按宽度限制到 <= 1800px（保留微信长图清晰字号，避免按长边缩放压糊）
        var sample = 1
        while (bounds.outWidth / sample > 2200) sample *= 2
        // 极端超高长图保护内存不 OOM
        while ((bounds.outWidth.toLong() / sample) * (bounds.outHeight.toLong() / sample) > 16_000_000L) {
            sample *= 2
        }

        val raw = context.contentResolver.openInputStream(imageUri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null

        return if (rotation != 0f) {
            val matrix = Matrix().apply { postRotate(rotation) }
            val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
            if (rotated != raw) raw.recycle()
            rotated
        } else {
            raw
        }
    }

    /**
     * 从离线 OCR 识别出的讲座海报纯文本中，精准提取开讲时间、地点与腾讯会议号。
     * 针对湘潭大学法学学部经典海报版式（如「时 间：2026年12月27日晚上19:00」「地 点：法学楼主楼202会议室」）做了专门增强。
     */
    fun extractLectureScheduleFromOcrText(
        ocrText: String,
        publishDate: String = ""
    ): PosterAiExtract {
        if (ocrText.isBlank()) return PosterAiExtract("", "", "")
        val normalized = ocrText
            .replace("\u00a0", " ")
            .replace('：', ':')
            .replace(Regex("[\\r]+"), "\n")
            .trim()

        val eventTime = extractPosterEventTime(normalized, publishDate)
        val location = extractPosterLocation(normalized)
        val meetingId = extractPosterMeetingId(normalized)

        return PosterAiExtract(
            eventTime = eventTime,
            location = location,
            meetingId = meetingId
        )
    }

    private fun extractPosterEventTime(text: String, publishDate: String): String {
        val fullDateRegex = Regex("(20\\d{2})\\s*[年\\-/.]\\s*(\\d{1,2})\\s*[月\\-/.]\\s*(\\d{1,2})\\s*日?")
        val fullMatch = fullDateRegex.find(text)
        if (fullMatch != null) {
            val y = fullMatch.groupValues[1].toIntOrNull()
            val m = fullMatch.groupValues[2].toIntOrNull()
            val d = fullMatch.groupValues[3].toIntOrNull()
            val date = if (y != null && m != null && d != null) {
                runCatching { LocalDate.of(y, m, d).toString() }.getOrNull()
            } else null
            if (date != null) {
                val tail = text.substring((fullMatch.range.last + 1).coerceAtMost(text.length))
                    .substringBefore('\n')
                    .take(28)
                val timePart = extractClockFromTail(tail)
                return if (timePart.isNotEmpty()) "$date $timePart" else date
            }
        }

        // 兜底：无年份「12月27日晚上19:00」结合发布日期推算年份
        val mdRegex = Regex("(?<!\\d)(\\d{1,2})\\s*月\\s*(\\d{1,2})\\s*日?")
        val mdMatch = mdRegex.find(text)
        if (mdMatch != null) {
            val pub = runCatching { LocalDate.parse(publishDate) }.getOrNull() ?: LocalDate.now()
            val mo = mdMatch.groupValues[1].toIntOrNull()
            val d = mdMatch.groupValues[2].toIntOrNull()
            if (mo != null && d != null && mo in 1..12 && d in 1..31) {
                var target = runCatching { LocalDate.of(pub.year, mo, d) }.getOrNull()
                if (target != null) {
                    if (pub.toEpochDay() - target.toEpochDay() > 180) {
                        target = target.plusYears(1)
                    }
                    val tail = text.substring((mdMatch.range.last + 1).coerceAtMost(text.length))
                        .substringBefore('\n')
                        .take(28)
                    val timePart = extractClockFromTail(tail)
                    return if (timePart.isNotEmpty()) "$target $timePart" else target.toString()
                }
            }
        }
        return ""
    }

    private fun extractClockFromTail(tail: String): String {
        val period = Regex("(上午|中午|下午|晚上|晚间|晚)").find(tail)?.groupValues?.get(1).orEmpty()
        val hm = Regex("(\\d{1,2})\\s*[:点时]\\s*(\\d{2}|半)?").find(tail) ?: return ""
        return formatHourMinute(
            period = period,
            hourRaw = hm.groupValues[1],
            minRaw = hm.groupValues[2]
        )
    }

    private fun formatHourMinute(period: String, hourRaw: String, minRaw: String): String {
        var hour = hourRaw.toIntOrNull() ?: return ""
        val min = when {
            minRaw == "半" -> 30
            minRaw.isBlank() -> 0
            else -> minRaw.toIntOrNull() ?: 0
        }
        if (min !in 0..59) return ""
        if ((period == "下午" || period == "晚上" || period == "晚间" || period == "晚") && hour in 1..11) {
            hour += 12
        }
        if (hour !in 0..23) return ""
        return "${hour.toString().padStart(2, '0')}:${min.toString().padStart(2, '0')}"
    }

    private fun extractPosterLocation(text: String): String {
        val locRegex = Regex(
            "(?:讲\\s*座\\s*地\\s*点|活\\s*动\\s*地\\s*点|会\\s*议\\s*地\\s*点|地\\s*点)\\s*:\\s*([^\\n]{2,42})"
        )
        val raw = locRegex.find(text)?.groupValues?.get(1)?.trim().orEmpty()
        if (raw.isNotEmpty()) {
            // 防止同一行误吞后面带冒号的字段标签（如「主办：」「主讲人：」「腾讯会议号：」），但保留「线上腾讯会议」完整地点名
            val cut = raw.split(Regex("\\s*(?:主\\s*办|主\\s*讲|主\\s*持|承\\s*办|腾\\s*讯\\s*会\\s*议\\s*(?:号|ID)?)\\s*[:#]")).firstOrNull().orEmpty().trim()
            return cut.trimEnd('。', '；', ';', ',')
        }
        // 兜底直接匹配湘潭大学法学楼常见教室/会议室名
        val xtuRoom = Regex("(法学楼[^\\n，。,；;]{2,20}(?:会议室|报告厅|模拟法庭|教室|\\d{3}))").find(text)
        return xtuRoom?.groupValues?.get(1)?.trim().orEmpty()
    }

    private fun extractPosterMeetingId(text: String): String {
        val m = Regex("(?:腾\\s*讯\\s*会\\s*议|会\\s*议\\s*号|会\\s*议\\s*ID)\\s*[:#]?\\s*([\\d\\-\\s]{8,15})").find(text)
        return m?.groupValues?.get(1)?.replace(Regex("[^\\d]"), "").orEmpty()
            .takeIf { it.length in 8..12 }.orEmpty()
    }
}
