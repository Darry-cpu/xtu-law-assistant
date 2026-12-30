package com.xtulaw.assistant.data.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.xtulaw.assistant.data.local.AcademicYearGoalEntity
import com.xtulaw.assistant.data.local.LectureCheckinEntity
import com.xtulaw.assistant.data.local.VerifyStatus
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ExportResult(
    val zipFile: File,
    val checkinCount: Int,
    val photoCount: Int
)

data class BackupRestoreResult(
    val importedGoals: Int,
    val importedCheckins: Int,
    val restoredPhotos: Int
)

/**
 * 学年听讲证明材料包导出 + 换机完整备份恢复：
 * ZIP 内含：
 * 1. summary.csv（UTF-8 BOM，Excel 双击无乱码）
 * 2. report.html（单文件内嵌 Base64 缩略图，电脑/手机双击或微信预览直接打印 PDF）
 * 3. photos/01_<安全标题>.jpg（内部 WebP 自动转 JPG，兼容教务系统与旧版 Word/WPS）
 * 4. backup.json（完整结构化备份，支持换机或重装后一键导入恢复）
 */
object CheckinArchiveManager {

    fun sanitizeFileName(raw: String, maxLen: Int = 28): String {
        val cleaned = raw
            .replace(Regex("[\\\\/:*?\"<>|\\r\\n\\t]"), "_")
            .replace(Regex("\\s+"), "_")
            .trim('_', '.')
        return cleaned.take(maxLen).ifBlank { "学术讲座" }
    }

    fun exportAcademicYearZip(
        context: Context,
        yearCode: String,
        goal: AcademicYearGoalEntity,
        checkins: List<LectureCheckinEntity>
    ): ExportResult {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val zipFile = File(exportDir, "XTU_Law_Lectures_${yearCode}.zip")

        val csvBuilder = StringBuilder()
        // UTF-8 BOM 防止 Windows Excel 打开中文乱码
        csvBuilder.append('\uFEFF')
        csvBuilder.appendLine("序号,学年,讲座日期,讲座题目,主讲人,地点,核验状态,核验说明,听讲心得,对应照片文件")

        val htmlCards = StringBuilder()
        val backupRecords = JSONArray()
        var photoCount = 0

        ZipOutputStream(FileOutputStream(zipFile).buffered()).use { zos ->
            checkins.forEachIndexed { idx, item ->
                val seq = (idx + 1).toString().padStart(2, '0')
                val safeTitle = sanitizeFileName(item.title)
                val jpgEntryName = "photos/${seq}_${safeTitle}.jpg"

                val srcFile = File(item.photoPath)
                var photoBase64ForHtml = ""
                var hasPhoto = false

                if (srcFile.exists() && srcFile.isFile) {
                    val jpgBytes = transcodeToJpgBytes(srcFile, maxSide = 1400, quality = 85)
                    if (jpgBytes != null) {
                        zos.putNextEntry(ZipEntry(jpgEntryName))
                        zos.write(jpgBytes)
                        zos.closeEntry()
                        photoCount++
                        hasPhoto = true

                        val thumbBytes = transcodeToJpgBytes(srcFile, maxSide = 840, quality = 76) ?: jpgBytes
                        photoBase64ForHtml = Base64.encodeToString(thumbBytes, Base64.NO_WRAP)
                    }
                }

                val statusLabel = if (item.verifyStatus == VerifyStatus.VERIFIED) "已核验" else "待复核"
                csvBuilder.appendLine(
                    listOf(
                        seq,
                        item.yearCode,
                        item.eventDate,
                        item.title,
                        item.speaker,
                        item.location,
                        statusLabel,
                        item.verifyNote,
                        item.reflectionNote,
                        if (hasPhoto) jpgEntryName else ""
                    ).joinToString(",") { csvEscape(it) }
                )

                val badgeClass = if (item.verifyStatus == VerifyStatus.VERIFIED) "badge-ok" else "badge-warn"
                htmlCards.append(
                    """
                    <section class="card">
                      <div class="card-head">
                        <span class="seq">第 $seq 次</span>
                        <span class="badge $badgeClass">$statusLabel</span>
                        <span class="date">${htmlEscape(item.eventDate)}</span>
                      </div>
                      <h3>${htmlEscape(item.title)}</h3>
                      <p class="meta">主讲人：${htmlEscape(item.speaker.ifBlank { "见现场记录" })} &nbsp;|&nbsp; 地点：${htmlEscape(item.location.ifBlank { "湘潭大学法学学部" })}</p>
                      ${if (item.reflectionNote.isNotBlank()) "<p class=\"note\"><strong>听讲心得：</strong>${htmlEscape(item.reflectionNote)}</p>" else ""}
                      ${if (photoBase64ForHtml.isNotEmpty()) "<div class=\"photo-wrap\"><img src=\"data:image/jpeg;base64,$photoBase64ForHtml\" alt=\"现场留影\" /></div>" else "<p class=\"missing\">（无现场照片）</p>"}
                    </section>
                    """.trimIndent()
                )

                backupRecords.put(
                    JSONObject().apply {
                        put("yearCode", item.yearCode)
                        put("lectureId", item.lectureId ?: JSONObject.NULL)
                        put("title", item.title)
                        put("speaker", item.speaker)
                        put("eventDate", item.eventDate)
                        put("location", item.location)
                        put("zipPhotoEntry", if (hasPhoto) jpgEntryName else "")
                        put("photoAhash", item.photoAhash)
                        put("exifTime", item.exifTime ?: JSONObject.NULL)
                        put("verifyStatus", item.verifyStatus)
                        put("verifyNote", item.verifyNote)
                        put("reflectionNote", item.reflectionNote)
                        put("createdAt", item.createdAt)
                    }
                )
            }

            // 1. 写入 summary.csv
            zos.putNextEntry(ZipEntry("summary.csv"))
            zos.write(csvBuilder.toString().toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            // 2. 写入自包含可打印 report.html
            val exportTime = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date())
            val fullHtml = buildPrintableReportHtml(
                yearCode = yearCode,
                goal = goal,
                completedCount = checkins.size,
                exportTime = exportTime,
                cardsHtml = htmlCards.toString()
            )
            zos.putNextEntry(ZipEntry("report.html"))
            zos.write(fullHtml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            // 3. 写入 backup.json（支持换机/重装后一键恢复）
            val backupRoot = JSONObject().apply {
                put("schemaVersion", 1)
                put("app", "xtu-law-assistant")
                put("exportedAt", exportTime)
                put(
                    "goal",
                    JSONObject()
                        .put("yearCode", goal.yearCode)
                        .put("startDate", goal.startDate)
                        .put("endDate", goal.endDate)
                        .put("targetCount", goal.targetCount)
                )
                put("checkins", backupRecords)
            }
            zos.putNextEntry(ZipEntry("backup.json"))
            zos.write(backupRoot.toString(2).toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }

        return ExportResult(zipFile = zipFile, checkinCount = checkins.size, photoCount = photoCount)
    }

    /**
     * 从导出的材料 ZIP 包恢复学年目标、打卡记录与现场照片（按 createdAt + title 防重复导入）
     */
    fun parseBackupZip(
        context: Context,
        zipUri: Uri
    ): Pair<AcademicYearGoalEntity?, List<LectureCheckinEntity>> {
        val photoBytesByEntry = mutableMapOf<String, ByteArray>()
        var backupJsonText: String? = null

        val maxEntryBytes = 20 * 1024 * 1024 // 单文件上限 20MB，防范恶意超大压缩包导致 OOM
        val maxTotalBytes = 80 * 1024 * 1024 // 总解包上限 80MB，防范多文件 ZIP 炸弹
        val maxPhotoEntries = 100
        var grandTotalBytes = 0L
        context.contentResolver.openInputStream(zipUri)?.use { input ->
            ZipInputStream(input.buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = entry.name
                    val isSafeEntry = !entry.isDirectory &&
                        !name.contains("..") &&
                        !name.contains('\\') &&
                        !name.startsWith("/") &&
                        (name == "backup.json" || (name.startsWith("photos/") && photoBytesByEntry.size < maxPhotoEntries))
                    if (isSafeEntry) {
                        val baos = ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        var total = 0
                        var overflow = false
                        while (true) {
                            val n = zis.read(buf)
                            if (n <= 0) break
                            total += n
                            grandTotalBytes += n
                            if (total > maxEntryBytes || grandTotalBytes > maxTotalBytes) {
                                overflow = true
                                break
                            }
                            baos.write(buf, 0, n)
                        }
                        if (!overflow) {
                            val bytes = baos.toByteArray()
                            if (name == "backup.json") {
                                backupJsonText = String(bytes, Charsets.UTF_8)
                            } else {
                                photoBytesByEntry[name] = bytes
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }

        val jsonText = backupJsonText ?: throw IllegalArgumentException("所选 ZIP 中未找到 backup.json，无法恢复")
        val root = JSONObject(jsonText)
        val goalObj = root.optJSONObject("goal")
        val goal = goalObj?.let {
            AcademicYearGoalEntity(
                yearCode = it.optString("yearCode"),
                startDate = it.optString("startDate"),
                endDate = it.optString("endDate"),
                targetCount = it.optInt("targetCount", 8)
            )
        }?.takeIf { it.yearCode.isNotBlank() }

        val photoDir = File(context.filesDir, "checkin_photos").apply { mkdirs() }
        val arr = root.optJSONArray("checkins") ?: JSONArray()
        val restoredList = mutableListOf<LectureCheckinEntity>()

        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val entryName = o.optString("zipPhotoEntry", "")
            var savedPath = ""
            val bytes = photoBytesByEntry[entryName]
            if (bytes != null && bytes.isNotEmpty()) {
                val outFile = File(photoDir, "restored_${System.currentTimeMillis()}_$i.jpg")
                FileOutputStream(outFile).use { it.write(bytes) }
                savedPath = outFile.absolutePath
            }
            val lectureId = o.optString("lectureId").takeIf { it.isNotEmpty() && it != "null" }
            val exifTime = if (o.isNull("exifTime")) null else o.optLong("exifTime")

            restoredList.add(
                LectureCheckinEntity(
                    yearCode = o.optString("yearCode", goal?.yearCode ?: "2026-2027"),
                    lectureId = lectureId,
                    title = o.optString("title", "学术讲座"),
                    speaker = o.optString("speaker", ""),
                    eventDate = o.optString("eventDate", ""),
                    location = o.optString("location", ""),
                    photoPath = savedPath,
                    photoAhash = o.optString("photoAhash", ""),
                    exifTime = exifTime,
                    verifyStatus = o.optString("verifyStatus", VerifyStatus.PENDING_REVIEW),
                    verifyNote = o.optString("verifyNote", "来自备份包恢复"),
                    reflectionNote = o.optString("reflectionNote", ""),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis() + i)
                )
            )
        }

        return goal to restoredList
    }

    private fun transcodeToJpgBytes(file: File, maxSide: Int, quality: Int): ByteArray? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            val longer = maxOf(bounds.outWidth, bounds.outHeight)
            while (longer / sample > maxSide * 2) sample *= 2
            val bmp = BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sample }
            ) ?: return null
            val scale = maxSide.toFloat() / maxOf(bmp.width, bmp.height)
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    bmp,
                    (bmp.width * scale).toInt().coerceAtLeast(1),
                    (bmp.height * scale).toInt().coerceAtLeast(1),
                    true
                ).also { if (it != bmp) bmp.recycle() }
            } else bmp
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            scaled.recycle()
            baos.toByteArray()
        }.getOrNull()
    }

    private fun csvEscape(value: String): String {
        val raw = value.replace("\r", " ").replace("\n", " ")
        // 防范 Excel 公式注入（以 = + - @ 开头的单元格加前置单引号）
        val safe = if (raw.isNotEmpty() && raw[0] in charArrayOf('=', '+', '-', '@', '\t')) "'$raw" else raw
        return if (safe.contains(',') || safe.contains('"')) "\"${safe.replace("\"", "\"\"")}\"" else safe
    }

    private fun htmlEscape(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun buildPrintableReportHtml(
        yearCode: String,
        goal: AcademicYearGoalEntity,
        completedCount: Int,
        exportTime: String,
        cardsHtml: String
    ): String = """
        <!DOCTYPE html>
        <html lang="zh-CN">
        <head>
          <meta charset="UTF-8" />
          <meta name="viewport" content="width=device-width, initial-scale=1.0" />
          <title>湘潭大学法学学部 ${htmlEscape(yearCode)} 学年学术讲座听讲证明</title>
          <style>
            body { font-family: "Microsoft YaHei", "PingFang SC", sans-serif; color: #1b2436; background: #f4f6fb; margin: 0; padding: 24px; }
            .sheet { max-width: 860px; margin: 0 auto; background: #fff; padding: 32px 36px; border-radius: 12px; box-shadow: 0 4px 20px rgba(22,56,138,0.08); }
            header { border-bottom: 2px solid #16388A; padding-bottom: 16px; margin-bottom: 24px; }
            h1 { margin: 0 0 8px 0; font-size: 22px; color: #16388A; }
            .sub { margin: 0; color: #52607a; font-size: 13px; }
            .grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(340px, 1fr)); gap: 18px; }
            .card { border: 1px solid #dde4f2; border-radius: 10px; padding: 14px 16px; break-inside: avoid; background: #fbfcff; }
            .card-head { display: flex; align-items: center; gap: 8px; margin-bottom: 8px; font-size: 12px; }
            .seq { background: #16388A; color: #fff; padding: 2px 8px; border-radius: 99px; font-weight: 600; }
            .badge { padding: 2px 8px; border-radius: 99px; font-weight: 600; }
            .badge-ok { background: #e6f4ea; color: #137333; }
            .badge-warn { background: #fef7e0; color: #b06000; }
            .date { margin-left: auto; color: #5f6b82; }
            .card h3 { margin: 4px 0 6px; font-size: 15px; line-height: 1.4; }
            .meta { margin: 0 0 8px; font-size: 12px; color: #52607a; }
            .note { margin: 0 0 10px; font-size: 12px; background: #f0f4ff; padding: 8px 10px; border-radius: 6px; }
            .photo-wrap img { width: 100%; max-height: 280px; object-fit: cover; border-radius: 8px; border: 1px solid #e1e6f0; }
            footer { margin-top: 24px; padding-top: 12px; border-top: 1px dashed #d3dbea; font-size: 12px; color: #6f7c94; text-align: center; }
            @media print {
              body { background: #fff; padding: 0; }
              .sheet { box-shadow: none; padding: 0; }
            }
          </style>
        </head>
        <body>
          <div class="sheet">
            <header>
              <h1>湘潭大学法学学部学术讲座听讲记录表（${htmlEscape(yearCode)} 学年）</h1>
              <p class="sub">统计周期：${htmlEscape(goal.startDate)} 至 ${htmlEscape(goal.endDate)} &nbsp;|&nbsp; 完成进度：$completedCount / ${goal.targetCount} 次 &nbsp;|&nbsp; 生成时间：${htmlEscape(exportTime)}</p>
            </header>
            <div class="grid">$cardsHtml</div>
            <footer>本材料由「湘大法学助手」（个人离线学习辅助工具）自动整理生成，浏览器按 Ctrl+P 可直接另存为 PDF。</footer>
          </div>
        </body>
        </html>
    """.trimIndent()
}
