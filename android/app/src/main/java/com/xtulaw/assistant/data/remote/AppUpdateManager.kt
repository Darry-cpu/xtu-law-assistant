package com.xtulaw.assistant.data.remote

import android.content.Context
import com.xtulaw.assistant.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class AppUpdateInfo(
    val versionName: String,
    val tagName: String,
    val title: String,
    val changelog: String,
    val downloadUrl: String,
    val releasePageUrl: String,
    val apkSizeBytes: Long = 0L,
    val publishedAt: String = ""
)

data class DownloadProgress(
    val downloadedBytes: Long,
    val totalBytes: Long,
    val sourceLabel: String = "",
    val speedBytesPerSec: Long = 0L
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else -1f

    val percent: Int
        get() = if (fraction >= 0f) (fraction * 100).toInt().coerceIn(0, 100) else -1
}

/**
 * 应用内自动检查更新与 APK 高速下载引擎（专为中国大陆网络深度优化）：
 * 1. 版本检测优先查 GitHub Releases API，校园网 NAT 限流或直连超时时自动切国内镜像拉取 data/latest-release.json；
 * 2. 下载链路优先走实测通畅的国内高速镜像（gh-proxy.org → hk.gh-proxy.org → gh-proxy.com → wget.la → ghproxy.net → GitHub 官方兜底）；
 * 3. 内置低速自动熔断切线（预热 4.5 秒后若连续低于 60 KB/s 自动无缝切换下一高速节点）；
 * 4. 落盘前强制校验 APK (ZIP) 魔数 `PK\x03\x04`，杜绝镜像返回异常网页导致解析包失败。
 */
object AppUpdateManager {

    private val userAgent: String get() = "XTU-Law-Assistant-Updater/${BuildConfig.VERSION_NAME}"
    private const val MIN_VALID_APK_BYTES = 256 * 1024L
    private const val SLOW_SPEED_WARMUP_MS = 4_500L
    private const val SLOW_SPEED_THRESHOLD_BPS = 60 * 1024L // 60 KB/s 低速熔断阈值

    fun normalizeVersion(raw: String): String =
        raw.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+').trim()

    fun isNewerVersion(remoteRaw: String, currentRaw: String): Boolean {
        val remoteParts = normalizeVersion(remoteRaw).split('.').mapNotNull { it.toIntOrNull() }
        val currentParts = normalizeVersion(currentRaw).split('.').mapNotNull { it.toIntOrNull() }
        if (remoteParts.isEmpty()) return false
        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }

    /**
     * 解析 GitHub Releases API JSON 或静态镜像 latest-release.json；仅当远端版本严格高于当前版本时返回 AppUpdateInfo。
     */
    fun parseReleaseJson(jsonText: String, currentVersion: String): AppUpdateInfo? {
        val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
        if (root.optBoolean("draft", false)) return null

        val tagName = root.optString("tag_name").ifBlank { root.optString("version") }.trim()
        val versionName = normalizeVersion(tagName)
        if (versionName.isBlank() || !isNewerVersion(versionName, currentVersion)) return null

        val releasePageUrl = root.optString("html_url").trim()
        var downloadUrl = root.optString("download_url").trim()
        var apkSize = root.optLong("size", 0L)

        // 从 GitHub Release assets 中优先挑选 .apk 文件
        val assets = root.optJSONArray("assets")
        if (assets != null && downloadUrl.isBlank()) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name").trim()
                val url = asset.optString("browser_download_url").trim()
                if (name.endsWith(".apk", ignoreCase = true) && url.isNotBlank()) {
                    downloadUrl = url
                    apkSize = asset.optLong("size", apkSize)
                    break
                }
            }
        }

        if (downloadUrl.isBlank()) return null

        val rawTitle = root.optString("name").trim().ifBlank { "发现新版本 v$versionName" }
        val rawBody = root.optString("body").trim()
        val cleanChangelog = cleanReleaseNotes(rawBody).ifBlank {
            "包含功能优化与体验提升，建议更新到最新版本。"
        }
        val published = root.optString("published_at").take(10)

        return AppUpdateInfo(
            versionName = versionName,
            tagName = tagName.ifBlank { "v$versionName" },
            title = rawTitle,
            changelog = cleanChangelog,
            downloadUrl = downloadUrl,
            releasePageUrl = releasePageUrl,
            apkSizeBytes = apkSize,
            publishedAt = published
        )
    }

    fun checkForUpdate(repoSlug: String, currentVersion: String): AppUpdateInfo? {
        val cleanSlug = repoSlug.trim().removePrefix("https://github.com/").trim('/')
        if (!cleanSlug.contains('/')) return null

        // 1. 优先查 GitHub Releases API（超时缩短至 7 秒，避免国内校园网久等）
        val apiUrl = "https://api.github.com/repos/$cleanSlug/releases/latest"
        val apiText = httpGetGitHubJson(apiUrl, timeoutMs = 7_000)
        if (!apiText.isNullOrBlank()) {
            return parseReleaseJson(apiText, currentVersion)
        }

        // 2. 兜底查国内高速代理与多级 CDN 镜像的 data/latest-release.json（去重防重复请求同一慢节点）
        val mirrorUrls = JsonSyncClient.buildMirrorUrls(cleanSlug, "data/latest-release.json").distinct()
        for (mirrorUrl in mirrorUrls) {
            val text = JsonSyncClient.httpGetText(JsonSyncClient.bustUrl(mirrorUrl), timeoutMs = 6_000) ?: continue
            val parsed = parseReleaseJson(text, currentVersion)
            if (parsed != null) return parsed
        }
        return null
    }

    /**
     * 中国大陆优先的 APK 下载加速路由链：
     * 对 GitHub Release 直链自动优先走实测毫秒级响应的国内加速镜像，最后保留 GitHub 官方源兜底。
     */
    fun buildDownloadCandidates(downloadUrl: String): List<Pair<String, String>> {
        val clean = downloadUrl.trim()
        if (!clean.startsWith("https://", ignoreCase = true)) return emptyList()
        if (clean.startsWith("https://github.com/", ignoreCase = true)) {
            return listOf(
                "国内高速镜像 1" to "https://gh-proxy.org/$clean",
                "国内高速镜像 2" to "https://hk.gh-proxy.org/$clean",
                "国内高速镜像 3" to "https://gh-proxy.com/$clean",
                "国内高速镜像 4" to "https://wget.la/$clean",
                "国内高速镜像 5" to "https://ghproxy.net/$clean",
                "GitHub 官方源" to clean
            )
        }
        return listOf("高速直连" to clean)
    }

    /**
     * 供「浏览器下载」按钮使用：若为 GitHub 链接自动拼上首选国内高速镜像，避免浏览器点开卡慢
     */
    fun preferredBrowserDownloadUrl(info: AppUpdateInfo): String {
        val raw = info.downloadUrl.trim()
        if (raw.startsWith("https://github.com/", ignoreCase = true)) {
            return "https://gh-proxy.org/$raw"
        }
        return raw.ifBlank { info.releasePageUrl }
    }

    /**
     * 自动流式下载 APK 至 cacheDir/updates/，自动清理历史残留包并校验 APK ZIP 文件头魔数。
     */
    suspend fun downloadApk(
        context: Context,
        updateInfo: AppUpdateInfo,
        onProgress: (DownloadProgress) -> Unit
    ): File {
        val updateDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val safeVer = updateInfo.versionName.replace(Regex("[^0-9A-Za-z._-]"), "_")
        val targetFile = File(updateDir, "xtu-law-$safeVer.apk")

        // 若本地已有同版本且校验通过的缓存包，直接复用秒装
        if (isValidApkFile(targetFile, updateInfo.apkSizeBytes)) {
            val sz = targetFile.length()
            onProgress(DownloadProgress(sz, sz, "本地已缓存", 0L))
            return targetFile
        }

        // 清理旧版本缓存包
        updateDir.listFiles()?.forEach { f ->
            if (f.name != targetFile.name) runCatching { f.delete() }
        }

        val candidates = buildDownloadCandidates(updateInfo.downloadUrl)
        var lastError: String? = null

        candidates.forEachIndexed { idx, (label, candidateUrl) ->
            currentCoroutineContext().ensureActive()
            val hasMoreMirrors = idx < candidates.lastIndex
            val tmpFile = File(updateDir, "${targetFile.name}.${System.nanoTime()}.$idx.part")
            runCatching { tmpFile.delete() }

            try {
                streamDownloadSingle(
                    urlStr = candidateUrl,
                    sourceLabel = label,
                    expectedSize = updateInfo.apkSizeBytes,
                    destFile = tmpFile,
                    enforceSpeedGuard = hasMoreMirrors,
                    onProgress = onProgress
                )
                if (!isValidApkFile(tmpFile, expectedSize = updateInfo.apkSizeBytes, expectedMinSize = MIN_VALID_APK_BYTES)) {
                    tmpFile.delete()
                    lastError = "$label 下载的文件不完整或不是有效 APK 安装包"
                    return@forEachIndexed
                }
                if (targetFile.exists()) targetFile.delete()
                if (!tmpFile.renameTo(targetFile)) {
                    tmpFile.copyTo(targetFile, overwrite = true)
                    tmpFile.delete()
                }
                return targetFile
            } catch (ce: CancellationException) {
                runCatching { tmpFile.delete() }
                throw ce
            } catch (e: Exception) {
                runCatching { tmpFile.delete() }
                lastError = "$label：${e.message ?: "连接超时"}"
            }
        }

        throw IllegalStateException(lastError ?: "安装包下载失败，请检查网络或点「浏览器加速下载」")
    }

    private suspend fun streamDownloadSingle(
        urlStr: String,
        sourceLabel: String,
        expectedSize: Long,
        destFile: File,
        enforceSpeedGuard: Boolean,
        onProgress: (DownloadProgress) -> Unit
    ) {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = if (enforceSpeedGuard) 7_000 else 12_000
            readTimeout = if (enforceSpeedGuard) 10_000 else 20_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            val headerLen = conn.contentLengthLong
            val totalBytes = if (headerLen > 0L) headerLen else expectedSize
            var downloaded = 0L
            val startMs = System.currentTimeMillis()
            var lastEmitMs = startMs
            var windowStartMs = startMs
            var windowStartBytes = 0L
            var currentSpeedBps = 0L

            onProgress(DownloadProgress(0L, totalBytes, sourceLabel, 0L))

            conn.inputStream.buffered(32 * 1024).use { input ->
                FileOutputStream(destFile).buffered(32 * 1024).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()

                        // 每 1 秒滚动测算瞬时下载速率
                        val windowElapsed = now - windowStartMs
                        if (windowElapsed >= 1_000L) {
                            currentSpeedBps = ((downloaded - windowStartBytes) * 1000L) / windowElapsed
                            windowStartMs = now
                            windowStartBytes = downloaded

                            // 低速自动熔断：若还有其他备用高速镜像，预热 4.5 秒后仍低于 60 KB/s 自动秒切下一线路
                            if (enforceSpeedGuard && (now - startMs) >= SLOW_SPEED_WARMUP_MS) {
                                val avgSpeedBps = (downloaded * 1000L) / (now - startMs).coerceAtLeast(1L)
                                if (currentSpeedBps < SLOW_SPEED_THRESHOLD_BPS && avgSpeedBps < SLOW_SPEED_THRESHOLD_BPS) {
                                    throw IllegalStateException("当前节点速率较慢（${formatSpeed(currentSpeedBps)}），自动切换下一高速镜像")
                                }
                            }
                        }

                        if (now - lastEmitMs >= 120L) {
                            lastEmitMs = now
                            onProgress(DownloadProgress(downloaded, totalBytes, sourceLabel, currentSpeedBps))
                        }
                    }
                    output.flush()
                }
            }
            if (headerLen > 0L && downloaded < headerLen) {
                throw IllegalStateException("下载中途断开（仅收到 ${formatBytes(downloaded)} / ${formatBytes(headerLen)}）")
            }
            val totalElapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            val finalSpeed = (downloaded * 1000L) / totalElapsed
            onProgress(DownloadProgress(downloaded, if (totalBytes > 0) totalBytes else downloaded, sourceLabel, finalSpeed))
        } finally {
            conn.disconnect()
        }
    }

    internal fun isValidApkFile(file: File, expectedSize: Long = 0L, expectedMinSize: Long = MIN_VALID_APK_BYTES): Boolean {
        if (!file.exists() || !file.isFile) return false
        val len = file.length()
        if (len < expectedMinSize) return false
        if (expectedSize > 0L && len < (expectedSize * 0.90).toLong()) return false
        val header = ByteArray(4)
        val n = runCatching { file.inputStream().use { it.read(header) } }.getOrDefault(0)
        return n == 4 &&
            header[0] == 0x50.toByte() && // 'P'
            header[1] == 0x4B.toByte() && // 'K'
            header[2] == 0x03.toByte() &&
            header[3] == 0x04.toByte()
    }

    private fun httpGetGitHubJson(urlStr: String, timeoutMs: Int): String? {
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", "application/vnd.github+json")
            }
            try {
                if (conn.responseCode in 200..299) {
                    conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } else null
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun cleanReleaseNotes(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            .replace("\r\n", "\n")
            .replace(Regex("^#{1,6}\\s*", RegexOption.MULTILINE), "")
            .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
            .replace(Regex("`([^`]+)`"), "$1")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
            .take(800)
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) String.format(java.util.Locale.US, "%.1f MB", mb)
        else String.format(java.util.Locale.US, "%.0f KB", bytes / 1024.0)
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return ""
        val mb = bytesPerSec / (1024.0 * 1024.0)
        return if (mb >= 1.0) String.format(java.util.Locale.US, "%.1f MB/s", mb)
        else String.format(java.util.Locale.US, "%.0f KB/s", bytesPerSec / 1024.0)
    }
}
