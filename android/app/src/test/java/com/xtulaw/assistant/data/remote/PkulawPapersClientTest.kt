package com.xtulaw.assistant.data.remote

import com.xtulaw.assistant.data.local.SecureSettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PkulawPapersClientTest {

    @Test
    fun parsesSseAndJsonMcpResponses() {
        val sse = """
            event: message
            data: {"jsonrpc":"2.0","id":1,"result":{"tools":[{"name":"search_journal_articles"}]}}
        """.trimIndent()
        val parsed = PkulawPapersClient.parseMcpResponseJson(sse)
        assertNotNull(parsed)
        val tools = parsed!!.optJSONObject("result")?.optJSONArray("tools")
        assertEquals("search_journal_articles", tools?.optJSONObject(0)?.optString("name"))

        val plain = """{"jsonrpc":"2.0","id":2,"result":{"content":[{"type":"text","text":"[]"}]}}"""
        assertNotNull(PkulawPapersClient.parseMcpResponseJson(plain))
    }

    @Test
    fun matchesJournalWhitelistAliasesAndSanitizesToken() {
        val whitelist = PkulawPapersClient.JournalWhitelist(
            listOf(
                PkulawPapersClient.CoreJournalEntry(12, "法律科学（西北政法大学学报）", listOf("法律科学")),
                PkulawPapersClient.CoreJournalEntry(1, "中国法学")
            )
        )
        assertEquals("法律科学（西北政法大学学报）", whitelist.match("法律科学")?.name)
        assertEquals("法律科学（西北政法大学学报）", whitelist.match("《法律科学(西北政法大学学报)》")?.name)
        assertTrue(PkulawPapersClient.isWithinRecentThreeYears(2025, 2027))
        assertFalse(PkulawPapersClient.isWithinRecentThreeYears(2023, 2027))

        assertEquals(
            "abc123token",
            SecureSettingsStore.sanitizeApiKey("PKULAW_MCP_AUTHORIZATION=\"Bearer abc123token\"")
        )
    }

    @Test
    fun parsesArticlesPayloadFromJsonAndTextWithoutUrls() {
        val json = """
            {
              "items": [
                {
                  "title": "论行政诉讼实质性化解争议",
                  "authors": ["江必新"],
                  "journal": "中国法学",
                  "publish_year": 2026,
                  "issue": "5",
                  "abstract": "围绕行政争议化解展开系统论证。",
                  "keywords": ["行政诉讼", "实质性化解"]
                }
              ]
            }
        """.trimIndent()
        val list = PkulawPapersClient.parseArticlesPayload(json, "中国法学")
        assertEquals(1, list.size)
        assertEquals("第5期", list[0].issue)
        assertEquals(2026, list[0].publishYear)
    }
}
