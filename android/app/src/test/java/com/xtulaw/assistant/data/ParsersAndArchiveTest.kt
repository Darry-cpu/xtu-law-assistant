package com.xtulaw.assistant.data

import com.xtulaw.assistant.data.export.CheckinArchiveManager
import com.xtulaw.assistant.data.remote.JsonSyncClient
import com.xtulaw.assistant.data.remote.WechatCfpParser
import com.xtulaw.assistant.data.remote.YuanbaoSearchClient
import com.xtulaw.assistant.domain.CfpAudienceFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ParsersAndArchiveTest {

    @Test
    fun offlineWechatCfpRegexExtractsDeadlineEmailAndDisciplines() {
        val sample = """
            关于举办2027年中国法学会民法学研究会年会的征文启事
            主办单位：中国法学会民法学研究会
            截稿日期：2027年4月30日
            请将论文发送至投稿邮箱：minfaxue2027@law.org.cn
            要求：围绕民法典侵权责任编与人工智能数据治理，字数8000-15000字，遵循《法学引注手册》。
        """.trimIndent()

        assertTrue(WechatCfpParser.looksLikeCfpClipboard(sample))
        assertFalse(WechatCfpParser.looksLikeCfpClipboard("中午吃什么"))

        val draft = WechatCfpParser.parseOfflineRegex(sample)
        assertTrue(draft.title.contains("民法学研究会年会"))
        assertEquals("2027-04-30", draft.deadline)
        assertEquals("minfaxue2027@law.org.cn", draft.email)
        assertEquals("中国法学会民法学研究会", draft.organizer)
        assertTrue(draft.disciplineTags.contains("民商法"))
        assertTrue(draft.disciplineTags.contains("数字法"))
    }

    @Test
    fun sanitizeFileNameRemovesIllegalCharacters() {
        val clean = CheckinArchiveManager.sanitizeFileName("Ai与仲裁：仲裁参与者的责任/界定*<测试>")
        assertFalse(clean.contains('/'))
        assertFalse(clean.contains(':'))
        assertFalse(clean.contains('*'))
        assertFalse(clean.contains('<'))
    }

    @Test
    fun mirrorUrlsPreserveFreshnessOrder() {
        val urls = JsonSyncClient.buildMirrorUrls("demo/xtu-law-assistant", "data/lectures.json")
        assertEquals(5, urls.size)
        assertTrue(urls[0].contains("gh-proxy.org"))
        assertTrue(urls[1].contains("hk.gh-proxy.org"))
        assertTrue(urls[2].contains("cdn.jsdelivr.net"))
        assertTrue(urls[3].contains("gh-proxy.com"))
        assertTrue(urls[4].contains("raw.githubusercontent.com"))
    }

    @Test
    fun yuanbaoOfficialResponseParsesDoubleEncodedPagesAndErrors() {
        val pageJson = """{"title":"2027年民法学研究会年会征文启事","url":"https://law.example.cn/1","passage":"截稿2027年4月30日","content":"详细正文内容","date":"2026/12/28 09:00:00","site":"中国法学网"}"""
        val escaped = pageJson.replace("\\", "\\\\").replace("\"", "\\\"")
        val okPayload = """{"Response":{"Pages":["$escaped"]}}"""

        val hits = YuanbaoSearchClient.parseOfficialResponse(okPayload, isMcp = false)
        assertEquals(1, hits.size)
        assertEquals("2027年民法学研究会年会征文启事", hits[0].title)
        assertEquals("详细正文内容", hits[0].content)
        assertEquals("中国法学网", hits[0].site)

        val errPayload = """{"Response":{"Error":{"Code":"AuthFailure","Message":"Invalid API Key"}}}"""
        var caught = ""
        try {
            YuanbaoSearchClient.parseOfficialResponse(errPayload, isMcp = false)
        } catch (e: Exception) {
            caught = e.message.orEmpty()
        }
        assertTrue(caught.contains("AuthFailure"))
    }

    @Test
    fun wechatUrlAndDeadlineAndEndpointNormalizationHandleRealWorldInputs() {
        // 1. 微信消息末尾常带中文括号/逗号，不应混入 URL
        assertEquals(
            "https://mp.weixin.qq.com/s/AbC123_xy",
            WechatCfpParser.extractFirstUrl("推荐征文（https://mp.weixin.qq.com/s/AbC123_xy），请查收！")
        )

        // 2. 拒绝非法日历日期（如 2 月 31 日），并支持无年份月日跨年补全
        assertEquals(
            "",
            WechatCfpParser.extractDeadlineIso("截稿日期：2026年2月31日", java.time.LocalDate.of(2026, 12, 29))
        )
        assertEquals(
            "2027-04-30",
            WechatCfpParser.extractDeadlineIso("本次年会截稿日期：4月30日，欢迎投稿", java.time.LocalDate.of(2026, 12, 29))
        )

        // 3. 避免重复拼接 /chat/completions
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            JsonSyncClient.resolveChatCompletionsEndpoint("https://api.deepseek.com/v1/chat/completions")
        )
        assertEquals(
            "https://open.bigmodel.cn/api/paas/v4/chat/completions",
            JsonSyncClient.resolveChatCompletionsEndpoint("open.bigmodel.cn/api/paas/v4/")
        )

        // 4. API Key 清洗：去除复制时附带的 Authorization / Bearer / API_KEY= / 引号 / 换行空格
        assertEquals(
            "sk-abc123.xyz",
            com.xtulaw.assistant.data.local.SecureSettingsStore.sanitizeApiKey("  Authorization: Bearer \"sk-abc123.xyz\"\n")
        )
        assertEquals(
            "sk-99887766",
            com.xtulaw.assistant.data.local.SecureSettingsStore.sanitizeApiKey("API_KEY=sk-9988 7766")
        )

        // 5. 思考模型带 <think> 和围栏 JSON 的安全抽取
        val thinkingResp = "<think>先分析一下 {\"draft\":1}</think>\n```json\n{\"event_time\":\"2027-01-10 19:00\",\"location\":\"法学楼202\"}\n```"
        val extractedJson = JsonSyncClient.extractJsonObjectText(thinkingResp)
        assertTrue(extractedJson != null && extractedJson.contains("法学楼202") && !extractedJson.contains("draft"))

        // 6. MCP Streamable HTTP SSE 格式响应解析
        val ssePayload = """
            event: message
            data: {"jsonrpc":"2.0","id":1,"result":{"content":[{"type":"text","text":"{\"Response\":{\"Pages\":[{\"title\":\"2027法学征文\",\"url\":\"https://law.cn/1\",\"passage\":\"截稿\"}]}}"}]}}
        """.trimIndent()
        val mcpHits = YuanbaoSearchClient.parseOfficialResponse(ssePayload, isMcp = true)
        assertEquals(1, mcpHits.size)
        assertEquals("2027法学征文", mcpHits[0].title)
    }

    @Test
    fun offlineRegexSkipsWechatStatusBarAndDateLinesFromOcrScreenshot() {
        val ocrDump = """
            21:35 5G 87%
            微信 公众号
            2026年12月28日 19:00
            关于举办2027年数字法学青年学者论坛征文启事
            主办单位：湘潭大学法学学部
            截稿日期：2027年5月20日
            投稿邮箱：digital2027@xtu.edu.cn
        """.trimIndent()
        val draft = WechatCfpParser.parseOfflineRegex(ocrDump)
        assertEquals("关于举办2027年数字法学青年学者论坛征文启事", draft.title)
        assertEquals("2027-05-20", draft.deadline)
        assertEquals("digital2027@xtu.edu.cn", draft.email)
    }

    @Test
    fun cfpAudienceFilterEnforcesMasterStudentOpenRulesAndBackwardCompatJson() {
        val grad = CfpAudienceFilter.evaluate(
            title = "全国法学研究生学术论坛征文启事",
            requirements = "面向全国在读硕士研究生与博士研究生征稿"
        )
        assertTrue(grad.eligible)
        assertEquals(CfpAudienceFilter.GRADUATE, grad.targetAudience)

        val open = CfpAudienceFilter.evaluate(
            title = "2027中国法学会民法学研究会年会征文",
            requirements = "面向法学理论界与实务界公开征文，不限职称与身份"
        )
        assertTrue(open.eligible)
        assertEquals(CfpAudienceFilter.OPEN, open.targetAudience)

        val unspecified = CfpAudienceFilter.evaluate(
            title = "《现代法学》2027重点选题征稿",
            requirements = "字数1.5万-2万字，遵循《法学引注手册》。"
        )
        assertTrue(unspecified.eligible)
        assertEquals(CfpAudienceFilter.UNCONFIRMED, unspecified.targetAudience)

        assertFalse(
            CfpAudienceFilter.evaluate(
                title = "全国法学博士生论坛征文",
                requirements = "本次论坛仅限在读博士研究生投稿"
            ).eligible
        )
        assertFalse(
            CfpAudienceFilter.evaluate(
                title = "专项课题申报通知",
                requirements = "须具有高级以上职称或处级以上行政职务"
            ).eligible
        )
        assertFalse(
            CfpAudienceFilter.evaluate(
                title = "仲裁实务研讨征文",
                requirements = "面向全市律师仲裁员和律师征集稿件"
            ).eligible
        )
        assertFalse(
            CfpAudienceFilter.evaluate(
                title = "本科生法治主题征文",
                requirements = "面向全校本科生举办主题征文活动"
            ).eligible
        )

        // 向后兼容：旧版 JSON 无 target_audience 字段可正常解析并自动过滤排除受众
        val legacyJson = """
            {
              "updated_at": "2026-12-29",
              "items": [
                {
                  "id": "cfp_ok",
                  "title": "第三届法学硕博论坛征文",
                  "category": "会议",
                  "organizer": "某法学院",
                  "discipline_tags": ["民商法"],
                  "deadline": "2027-05-01",
                  "email": "a@law.cn",
                  "requirements": "面向全国硕博研究生征稿",
                  "source_url": "https://example.edu.cn/1",
                  "publish_date": "2026-12-29"
                },
                {
                  "id": "cfp_drop",
                  "title": "全市执业律师征文",
                  "category": "会议",
                  "organizer": "律协",
                  "discipline_tags": ["民商法"],
                  "deadline": "2027-05-01",
                  "email": "b@law.cn",
                  "requirements": "面向全市执业律师征文",
                  "source_url": "https://example.edu.cn/2",
                  "publish_date": "2026-12-29"
                }
              ]
            }
        """.trimIndent()
        val parsed = JsonSyncClient.parseCfpsJson(legacyJson, "test")
        assertEquals(1, parsed.items.size)
        assertEquals("cfp_ok", parsed.items[0].id)
        assertEquals(CfpAudienceFilter.GRADUATE, parsed.items[0].targetAudience)
    }
}
