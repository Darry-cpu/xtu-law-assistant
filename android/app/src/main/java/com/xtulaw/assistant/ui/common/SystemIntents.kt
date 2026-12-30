package com.xtulaw.assistant.ui.common

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.CalendarContract
import android.provider.Settings
import androidx.core.content.FileProvider
import com.xtulaw.assistant.data.local.CachedCfpEntity
import com.xtulaw.assistant.data.local.CachedLectureEntity
import com.xtulaw.assistant.domain.LectureStatusResolver
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * 系统联动工具：免权限系统日历写入、系统浏览器打开、剪贴板操作、FileProvider ZIP 分享、国产机电池白名单引导
 */
object SystemIntents {

    fun copyToClipboard(context: Context, label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    /**
     * 轻量探测剪贴板是否含文本（Android 12+ 仅读 MIME 描述，不触发系统「已读取剪贴板」弹窗）
     */
    fun hasClipboardText(context: Context): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            if (!cm.hasPrimaryClip()) return false
            val desc = cm.primaryClipDescription ?: return false
            desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) ||
                desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML)
        }.getOrDefault(false)
    }

    fun readClipboardText(context: Context): String {
        return runCatching {
            if (!hasClipboardText(context)) return ""
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cm.primaryClip ?: return ""
            if (clip.itemCount <= 0) return ""
            clip.getItemAt(0).coerceToText(context)?.toString().orEmpty().trim()
        }.getOrDefault("")
    }

    fun openUrl(context: Context, url: String) {
        openAttachment(context, url)
    }

    /**
     * 调用系统浏览器或已关联文档应用下载/打开官网附件或原文链接
     */
    fun openAttachment(context: Context, url: String): Boolean {
        val clean = url.trim()
        if (clean.isBlank() || clean.startsWith("//")) return false
        val hasScheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(clean)
        val normalized = when {
            clean.startsWith("http://", true) || clean.startsWith("https://", true) -> clean
            hasScheme -> return false // 严格拒绝 javascript: / file: / intent: 等非网页协议
            else -> "https://$clean"
        }
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalized)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /**
     * 免日历权限直接唤起系统日历新建日程（系统级日历进程在国产机上绝不被杀，开讲提醒最可靠）
     */
    fun addLectureToCalendar(context: Context, lecture: CachedLectureEntity): Boolean {
        val startLdt = LectureStatusResolver.parseEventDateTime(lecture.eventTime)
        val zone = ZoneId.systemDefault()
        val startMs = startLdt?.atZone(zone)?.toInstant()?.toEpochMilli()
            ?: System.currentTimeMillis() + 3600_000L
        val endMs = startMs + 2 * 3600_000L

        val desc = buildString {
            if (lecture.series.isNotBlank()) appendLine("系列：${lecture.series}")
            if (lecture.speaker.isNotBlank()) appendLine("主讲人：${lecture.speaker}")
            if (lecture.meetingId.isNotBlank()) appendLine("腾讯会议号：${lecture.meetingId}")
            appendLine("原文链接：${lecture.sourceUrl}")
            append("（由湘大法学助手写入）")
        }

        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, "【讲座】${lecture.title}")
            putExtra(CalendarContract.Events.EVENT_LOCATION, lecture.location.ifBlank { "湘潭大学法学学部" })
            putExtra(CalendarContract.Events.DESCRIPTION, desc)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }

    fun addCfpDeadlineToCalendar(context: Context, cfp: CachedCfpEntity): Boolean {
        val deadlineDate = cfp.deadline?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
            ?: LocalDate.now().plusDays(14)
        // Android CalendarContract 规范：ALL_DAY 事件的起止时间戳必须使用 UTC 零点，防止东八区日期偏移
        val startMs = deadlineDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val endMs = deadlineDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

        val desc = buildString {
            if (cfp.organizer.isNotBlank()) appendLine("主办方：${cfp.organizer}")
            if (cfp.email.isNotBlank()) appendLine("投稿邮箱：${cfp.email}")
            if (cfp.requirements.isNotBlank()) appendLine("投稿要求：${cfp.requirements}")
            if (cfp.sourceUrl.isNotBlank()) appendLine("原文链接：${cfp.sourceUrl}")
        }

        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, "【截稿】${cfp.title}")
            putExtra(CalendarContract.Events.DESCRIPTION, desc)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
            putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }

    fun shareZipFile(context: Context, zipFile: File, yearCode: String): Boolean {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", zipFile)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "湘大法学学部 $yearCode 学年学术讲座听讲证明材料包")
            clipData = ClipData.newRawUri("听讲证明材料包", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, "发送听讲证明材料包（可发至微信文件传输助手）").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(chooser); true }.getOrDefault(false)
    }

    fun createCameraOutputUri(context: Context): Uri {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val photo = File(dir, "capture_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photo)
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun openBatteryOptimizationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }
        }
    }

    fun openAppNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
    }

    fun openInstallUnknownAppsSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }

    /**
     * 通过 FileProvider 唤起系统原生安装包安装器（Android 8.0+ 兼容 OPPO ColorOS / 小米澎湃 OS）
     */
    fun launchApkInstaller(context: Context, apkFile: File): Boolean {
        if (!apkFile.exists()) return false
        return runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
