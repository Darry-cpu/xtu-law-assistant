package com.xtulaw.assistant.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AppUpdateManagerTest {

    @Test
    fun semverComparisonHandlesPrefixAndMultiDigitVersions() {
        assertTrue(AppUpdateManager.isNewerVersion("v1.0.1", "1.0.0"))
        assertTrue(AppUpdateManager.isNewerVersion("v1.1", "1.0.0"))
        assertTrue(AppUpdateManager.isNewerVersion("1.10.0", "1.2.9"))
        assertTrue(AppUpdateManager.isNewerVersion("v2.0.0-beta.1", "1.9.9"))
        assertFalse(AppUpdateManager.isNewerVersion("v1.0.0", "1.0.0"))
        assertFalse(AppUpdateManager.isNewerVersion("v1.1", "1.1"))
        assertFalse(AppUpdateManager.isNewerVersion("0.9.9", "1.0.0"))
    }

    @Test
    fun parseReleaseJsonExtractsApkAssetAndRejectsOlderOrDraftReleases() {
        val releaseJson = """
            {
              "tag_name": "v1.1.0",
              "name": "湘大法学助手 v1.1.0",
              "draft": false,
              "html_url": "https://github.com/Darry-cpu/xtu-law-assistant/releases/tag/v1.1.0",
              "published_at": "2026-12-30T10:00:00Z",
              "body": "## 更新内容\n- 新增 **应用内自动更新** 弹窗\n- 优化 `1x4` 小部件刷新速度",
              "assets": [
                {
                  "name": "checksums.txt",
                  "size": 128,
                  "browser_download_url": "https://github.com/Darry-cpu/xtu-law-assistant/releases/download/v1.1.0/checksums.txt"
                },
                {
                  "name": "xtu-law-assistant.apk",
                  "size": 12582912,
                  "browser_download_url": "https://github.com/Darry-cpu/xtu-law-assistant/releases/download/v1.1.0/xtu-law-assistant.apk"
                }
              ]
            }
        """.trimIndent()

        val newer = AppUpdateManager.parseReleaseJson(releaseJson, "1.0.0")
        assertNotNull(newer)
        assertEquals("1.1.0", newer!!.versionName)
        assertEquals("v1.1.0", newer.tagName)
        assertTrue(newer.downloadUrl.endsWith("xtu-law-assistant.apk"))
        assertEquals(12582912L, newer.apkSizeBytes)
        assertEquals("2026-12-30", newer.publishedAt)
        assertFalse(newer.changelog.contains("**"))

        // 当前已经是 1.1.0 时不应再弹窗
        assertNull(AppUpdateManager.parseReleaseJson(releaseJson, "1.1.0"))

        // 草稿版本不应弹窗
        val draftJson = releaseJson.replace("\"draft\": false", "\"draft\": true")
        assertNull(AppUpdateManager.parseReleaseJson(draftJson, "1.0.0"))
    }

    @Test
    fun downloadCandidatesPrioritizeChinaMirrorsBeforeGithubDirect() {
        val rawUrl = "https://github.com/Darry-cpu/xtu-law-assistant/releases/download/v1.1/xtu-law-assistant.apk"
        val candidates = AppUpdateManager.buildDownloadCandidates(rawUrl)
        assertEquals(6, candidates.size)
        assertEquals("国内高速镜像 1", candidates[0].first)
        assertTrue(candidates[0].second.startsWith("https://gh-proxy.org/"))
        assertTrue(candidates[1].second.startsWith("https://hk.gh-proxy.org/"))
        assertTrue(candidates[2].second.startsWith("https://gh-proxy.com/"))
        assertTrue(candidates[3].second.startsWith("https://wget.la/"))
        assertTrue(candidates[4].second.startsWith("https://ghproxy.net/"))
        assertEquals("GitHub 官方源", candidates[5].first)
        assertEquals(rawUrl, candidates[5].second)

        val info = AppUpdateInfo("1.1", "v1.1", "v1.1", "", rawUrl, "")
        assertTrue(AppUpdateManager.preferredBrowserDownloadUrl(info).startsWith("https://gh-proxy.org/"))
        assertEquals("2.5 MB/s", AppUpdateManager.formatSpeed((2.5 * 1024 * 1024).toLong()))
        assertEquals("512 KB/s", AppUpdateManager.formatSpeed(512 * 1024L))
    }

    @Test
    fun apkMagicHeaderValidationRejectsHtmlErrorPages() {
        val fakeHtml = File.createTempFile("fake_apk", ".apk")
        val realZip = File.createTempFile("real_apk", ".apk")
        try {
            fakeHtml.writeBytes(("<html>502 Bad Gateway</html>" + "x".repeat(300_000)).toByteArray())
            assertFalse(AppUpdateManager.isValidApkFile(fakeHtml))

            val zipBytes = ByteArray(300_000)
            zipBytes[0] = 0x50 // P
            zipBytes[1] = 0x4B // K
            zipBytes[2] = 0x03
            zipBytes[3] = 0x04
            realZip.writeBytes(zipBytes)
            assertTrue(AppUpdateManager.isValidApkFile(realZip))
            // 校验中途断流导致的不完整安装包必须被拦截拒绝
            assertFalse(AppUpdateManager.isValidApkFile(realZip, expectedSize = 1_000_000L))
            assertTrue(AppUpdateManager.isValidApkFile(realZip, expectedSize = 310_000L))
        } finally {
            fakeHtml.delete()
            realZip.delete()
        }
    }
}
