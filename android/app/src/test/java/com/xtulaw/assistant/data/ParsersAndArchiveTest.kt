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

        // 地域硬约束：仅保留中国大陆、香港、澳门；剔除台湾与海外地区
        val hk = CfpAudienceFilter.evaluate(
            title = "香港大学法律学院2027年大湾区商事仲裁研讨会征文启事",
            organizer = "香港大学法律学院",
            requirements = "面向在读硕士研究生征稿",
            sourceUrl = "https://www.law.hku.hk/cfp-2027"
        )
        assertTrue(hk.eligible)
        assertEquals(CfpAudienceFilter.GRADUATE, hk.targetAudience)

        val macau = CfpAudienceFilter.evaluate(
            title = "澳门大学法学院跨境数据法治研讨会征文",
            organizer = "澳门大学法学院",
            requirements = "面向法学理论界与实务界公开征稿",
            sourceUrl = "https://fll.um.edu.mo/cfp-2027"
        )
        assertTrue(macau.eligible)

        val tw = CfpAudienceFilter.evaluate(
            title = "2027法律研討會徵稿啟事",
            organizer = "國立臺灣大學法律學院",
            requirements = "面向碩博研究生徵稿",
            sourceUrl = "https://researcher.tw/cfp"
        )
        assertFalse(tw.eligible)
        assertEquals("region", tw.excludeKind)

        val india = CfpAudienceFilter.evaluate(
            title = "2nd National Essay Writing Competition 2.0, DNLU Jabalpur",
            organizer = "DNLU Jabalpur",
            requirements = "Essays on law and economics, fee ₹300",
            sourceUrl = "https://lawbhoomi.com/cfp"
        )
        assertFalse(india.eligible)
        assertEquals("region", india.excludeKind)

        // 纯法学学科硬约束：排除管理学、经济学、历史学及泛人文社科
        val mgmt = CfpAudienceFilter.evaluate(
            title = "改革开放以来的理论创新与实践经验总结",
            organizer = "《管理世界》编委会、北京大学光华管理学院",
            requirements = "15000字以上原创论文",
            sourceUrl = "http://www.mwm.net.cn/web/xq"
        )
        assertFalse(mgmt.eligible)
        assertEquals("discipline", mgmt.excludeKind)

        val history = CfpAudienceFilter.evaluate(
            title = "第十六届中国地方志学术年会征文通知",
            organizer = "中国地方志学会",
            requirements = "原创学术文章",
            sourceUrl = "https://www.cssn.cn/zjzg/1.shtml"
        )
        assertFalse(history.eligible)
        assertEquals("discipline", history.excludeKind)

        val panSoc = CfpAudienceFilter.evaluate(
            title = "“社文杯”粤港澳大湾区大学生(人文社科)学术征文比赛",
            organizer = "香港法治发展交流协会、《大湾区社科前沿》编辑部",
            requirements = "高校本硕博在读学生",
            sourceUrl = "https://seiguan.com/callfs/8137.html"
        )
        assertFalse(panSoc.eligible)
        assertEquals("discipline", panSoc.excludeKind)

        // 开放范围与地方律协硬约束
        val zzuForward = CfpAudienceFilter.evaluate(
            title = "郑州大学关于组织参加大学生水利普法创意大赛的通知",
            organizer = "共青团郑州大学委员会",
            requirements = "面向全日制在校硕士研究生",
            sourceUrl = "https://www5.zzu.edu.cn/tuan/info/1022/21457.htm"
        )
        assertFalse(zzuForward.eligible)
        assertEquals("scope", zzuForward.excludeKind)

        val campusOnly = CfpAudienceFilter.evaluate(
            title = "2027年法学院研究生征文比赛",
            organizer = "某外校法学院",
            requirements = "仅限本校全日制在读研究生参与",
            sourceUrl = "https://law.other.edu.cn/1"
        )
        assertFalse(campusOnly.eligible)
        assertEquals("scope", campusOnly.excludeKind)

        val barAssoc = CfpAudienceFilter.evaluate(
            title = "【刑诉专委】关于开展“刑事诉讼法修改草案专题交流会”主题征文及案例征集的通知",
            organizer = "成都市律师协会",
            requirements = "围绕刑事诉讼法修改草案提交主题征文",
            sourceUrl = "https://www.cdlawyers.org.cn/1"
        )
        assertFalse(barAssoc.eligible)
        assertEquals("audience", barAssoc.excludeKind)

        // 跨源语义去重 + 绝不删除用户已追踪/手工录入征文
        val officialCopyright = com.xtulaw.assistant.data.local.CachedCfpEntity(
            id = "cfp_copyright_15",
            title = "第十五届全国大学生版权征文活动",
            category = "比赛",
            organizer = "国家版权局指导、中国版权协会主办",
            disciplineTags = "知识产权",
            deadline = "2027-03-15",
            email = "zhengwen@csccn.org.cn",
            requirements = "面向全国高校本硕博在校生",
            sourceUrl = "https://www.ncac.gov.cn/",
            publishDate = "2026-12-15",
            syncedAt = 0L,
            targetAudience = CfpAudienceFilter.GRADUATE
        )
        val variantCopyright = officialCopyright.copy(
            id = "cfp_yb_variant",
            title = "关于开展第十五届全国大学生版权征文活动的通知",
            organizer = "国家版权局",
            email = "",
            sourceUrl = "https://news.sohu.com/a/1"
        )
        val officialWhac = com.xtulaw.assistant.data.local.CachedCfpEntity(
            id = "cfp_whac_official",
            title = "武汉仲裁委员会“新修订仲裁法实施思考”主题征文",
            category = "会议",
            organizer = "武汉仲裁委员会",
            disciplineTags = "民商法",
            deadline = "2027-03-31",
            email = "zw@whac.org.cn",
            requirements = "面向理论与实务界公开征集仲裁法实施论文",
            sourceUrl = "https://www.whac.org.cn/cfp",
            publishDate = "2026-12-24",
            syncedAt = 0L,
            targetAudience = CfpAudienceFilter.OPEN
        )
        val newsWhac = officialWhac.copy(
            id = "cfp_20f93ee7",
            title = "武仲启动“我与武仲”主题征文活动",
            organizer = "武汉仲裁委员会(武汉国际仲裁中心)",
            sourceUrl = "https://3g.cjn.cn/Detail?id=5744032"
        )
        val deduped = CfpAudienceFilter.dedupeEntities(listOf(variantCopyright, officialCopyright, newsWhac, officialWhac))
        assertEquals(2, deduped.size)
        assertTrue(deduped.any { it.id == "cfp_copyright_15" })
        assertTrue(deduped.any { it.id == "cfp_whac_official" })

        // 若用户已追踪媒体转述版，则保护已追踪条目、只清理未追踪的副本
        val pruneIds = CfpAudienceFilter.findDuplicateIdsToPrune(
            listOf(
                com.xtulaw.assistant.data.local.CfpWithState(
                    cfp = newsWhac,
                    userState = com.xtulaw.assistant.data.local.CfpUserStateEntity(
                        cfpId = newsWhac.id,
                        trackStatus = com.xtulaw.assistant.data.local.TrackStatus.WATCHING
                    )
                ),
                com.xtulaw.assistant.data.local.CfpWithState(cfp = officialWhac, userState = null)
            )
        )
        assertEquals(listOf("cfp_whac_official"), pruneIds)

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

    @Test
    fun noticesAndRulesJsonParsingPreservesPinnedTagsAndAttachments() {
        val noticesJson = """
            {
              "updated_at": "2026-12-30T07:30:00+08:00",
              "channel": "notice",
              "items": [
                {
                  "id": "xtu_notice_8338",
                  "title": "法学学部2027年博士研究生招生综合能力考核成绩公示",
                  "publish_date": "2026-12-28",
                  "is_pinned": true,
                  "tags": ["招生", "公示"],
                  "summary": "各位考生请查阅考核成绩公示。",
                  "content_html": "<p>考核成绩如下</p>",
                  "attachments": [
                    {
                      "name": "考核成绩公示.xlsx",
                      "url": "https://fxxb.xtu.edu.cn/system/_content/download.jsp?wbfileid=18658157",
                      "ext": "xlsx"
                    }
                  ],
                  "source_url": "https://fxxb.xtu.edu.cn/info/1091/8338.htm",
                  "is_external": false
                }
              ]
            }
        """.trimIndent()
        val parsedNotices = JsonSyncClient.parseNoticesJson(noticesJson, "test")
        assertEquals(1, parsedNotices.items.size)
        val n = parsedNotices.items[0]
        assertTrue(n.isPinned)
        assertEquals(listOf("招生", "公示"), n.tagList)
        assertEquals(1, n.attachmentList.size)
        assertEquals("xlsx", n.attachmentList[0].ext)

        val rulesJson = """
            {
              "updated_at": "2026-12-30T07:30:00+08:00",
              "channel": "rule",
              "items": [
                {
                  "id": "xtu_rule_8059",
                  "title": "湘潭大学法学学部本科毕业论文（含辅修）管理手册",
                  "publish_date": "2026-10-27",
                  "is_pinned": false,
                  "tags": [],
                  "summary": "本科毕业论文规范。",
                  "content_html": "<p>管理手册正文</p>",
                  "attachments": [
                    {
                      "name": "法学学部本科毕业论文管理手册及模板.zip",
                      "url": "https://fxxb.xtu.edu.cn/system/_content/download.jsp?wbfileid=18203970",
                      "ext": "zip"
                    }
                  ],
                  "source_url": "https://fxxb.xtu.edu.cn/info/1121/8059.htm",
                  "is_external": false
                }
              ]
            }
        """.trimIndent()
        val parsedRules = JsonSyncClient.parseRulesJson(rulesJson, "test")
        assertEquals(1, parsedRules.items.size)
        val r = parsedRules.items[0]
        assertTrue(r.tagList.contains("本科生"))
        assertTrue(r.tagList.contains("毕业论文"))
        assertEquals("zip", r.attachmentList[0].ext)

        // 验证显式 Room 迁移链完整（1 -> 2 -> 3 -> 4），保障覆盖升级零丢失
        assertEquals(1, com.xtulaw.assistant.data.local.AppDatabase.MIGRATION_1_2.startVersion)
        assertEquals(2, com.xtulaw.assistant.data.local.AppDatabase.MIGRATION_1_2.endVersion)
        assertEquals(2, com.xtulaw.assistant.data.local.AppDatabase.MIGRATION_2_3.startVersion)
        assertEquals(3, com.xtulaw.assistant.data.local.AppDatabase.MIGRATION_2_3.endVersion)
        assertEquals(3, com.xtulaw.assistant.data.local.AppDatabase.MIGRATION_3_4.startVersion)
        assertEquals(4, com.xtulaw.assistant.data.local.AppDatabase.MIGRATION_3_4.endVersion)
        assertEquals(4, com.xtulaw.assistant.data.local.AppDatabase.MIGRATION_4_5.startVersion)
        assertEquals(5, com.xtulaw.assistant.data.local.AppDatabase.MIGRATION_4_5.endVersion)
    }

    @Test
    fun lawDisciplineClassifierFixesHallucinatedCivilLawAndClassifiesAccurately() {
        // 真实案例：行政法学研究会年会，即使 AI 抄模板输出“民商法”，也必须精准纠偏为 宪法行政法
        assertEquals(
            listOf("宪法行政法"),
            com.xtulaw.assistant.domain.LawDisciplineClassifier.classify(
                title = "安徽省法学会行政法学研究会2027年学术年会征文通知",
                organizer = "安徽省法学会行政法学研究会",
                candidateTags = listOf("民商法")
            )
        )
        assertEquals(
            listOf("诉讼法"),
            com.xtulaw.assistant.domain.LawDisciplineClassifier.classify(
                title = "武仲启动“我与武仲”主题征文活动",
                organizer = "武汉仲裁委员会",
                requirements = "新修订仲裁法实施思考",
                candidateTags = listOf("民商法")
            )
        )
        assertEquals(
            listOf("环境资源法"),
            com.xtulaw.assistant.domain.LawDisciplineClassifier.classify(
                title = "长江保护法治研究投稿指南",
                organizer = "长江保护法治研究编辑部",
                candidateTags = listOf("民商法")
            )
        )
        assertEquals(
            listOf("法学综合"),
            com.xtulaw.assistant.domain.LawDisciplineClassifier.classify(
                title = "《法眼》征稿启事",
                organizer = "新法治报评论专栏",
                requirements = "立足法治视角，剖析社会热点",
                candidateTags = listOf("民商法")
            )
        )
        assertEquals(
            listOf("民商法"),
            com.xtulaw.assistant.domain.LawDisciplineClassifier.classify(
                title = "2027年中国法学会民法学研究会年会征文",
                organizer = "中国法学会民法学研究会",
                candidateTags = listOf("民商法")
            )
        )
    }

    @Test
    fun parseDailyPapersJsonAndMigration5To6AreValid() {
        val sampleJson = """
            {
              "updated_at": "2026-12-30T00:00:00Z",
              "total_days": 1,
              "items": [
                {
                  "id": "paper_abc123",
                  "push_date": "2026-12-30",
                  "title": "中国犯罪参与体系单一制的规范属性论证成",
                  "authors": ["黄明儒"],
                  "journal": "中国法学",
                  "publish_year": 2026,
                  "issue": "第5期",
                  "abstract": "围绕刑法规范属性与二元形式单一正犯体系展开论证。",
                  "keywords": ["犯罪参与体系", "刑法规范属性"],
                  "discipline_tags": ["刑法"]
                },
                {
                  "id": "paper_def456",
                  "push_date": "2026-12-30",
                  "title": "行政协议司法审查标准的类型化重构",
                  "authors": ["张三", "李四"],
                  "journal": "行政法学研究",
                  "publish_year": 2025,
                  "issue": "第3期",
                  "abstract": "探讨行政诉讼中行政协议的合法性与合约性审查。",
                  "keywords": ["行政协议", "行政诉讼"]
                }
              ]
            }
        """.trimIndent()

        val parsed = JsonSyncClient.parseDailyPapersJson(sampleJson, "测试快照")
        assertEquals(2, parsed.items.size)
        val first = parsed.items[0]
        assertEquals("paper_abc123", first.id)
        assertEquals("2026-12-30", first.pushDate)
        assertEquals(listOf("黄明儒"), first.authorList)
        assertEquals("中国法学", first.journal)
        assertEquals(2026, first.publishYear)
        assertEquals("第5期", first.issue)
        assertEquals(listOf("犯罪参与体系", "刑法规范属性"), first.keywordList)
        assertEquals(listOf("刑法"), first.tagList)

        val second = parsed.items[1]
        assertEquals(listOf("张三", "李四"), second.authorList)
        assertTrue(second.tagList.contains("宪法行政法"))

        assertEquals(5, com.xtulaw.assistant.data.local.AppDatabase.MIGRATION_5_6.startVersion)
        assertEquals(6, com.xtulaw.assistant.data.local.AppDatabase.MIGRATION_5_6.endVersion)

        assertEquals(
            "黄明儒：《中国犯罪参与体系单一制的规范属性论证成》，载《中国法学》2026年第5期",
            com.xtulaw.assistant.ui.cfps.formatPaperCitation(first)
        )
        assertEquals(
            "张三、李四：《行政协议司法审查标准的类型化重构》，载《行政法学研究》2025年第3期",
            com.xtulaw.assistant.ui.cfps.formatPaperCitation(second)
        )
    }
}
