package com.xtulaw.assistant.data.remote

import com.xtulaw.assistant.data.local.AppSettings
import com.xtulaw.assistant.data.local.CachedCfpEntity
import com.xtulaw.assistant.data.local.SecureSettingsStore
import com.xtulaw.assistant.domain.CfpAudienceFilter
import com.xtulaw.assistant.domain.LawDisciplineClassifier
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.security.MessageDigest
import java.time.LocalDate

/**
 * 严格对齐腾讯云元宝搜索（TencentYuanbaoSearch / WSA）官方协议：
 * - 官方 HTTP API：POST https://api.wsa.cloud.tencent.com/SearchPro
 * - 官方 MCP 兼容：POST https://api.wsa.cloud.tencent.com/Mcp（Streamable HTTP JSON-RPC 2.0）
 * - 鉴权：Header `Authorization: Bearer sk-xxxxxxxx`
 * - 参数：`Query`、`Cnt`（严格为 10/20/30/40/50）、`Freshness`（如 d7）、`NeedContent: true`
 * - 响应：`Response.Error` 表达业务错误；`Response.Pages` 为 JSON 字符串数组，每项需二次 JSON 解析。
 */
object YuanbaoSearchClient {

    private data class QueryPreset(
        val category: String,
        val query: String,
        val defaultTags: String
    )

    private val MOBILE_QUERIES = listOf(
        QueryPreset("会议", "中国 法学院 法学研究生论坛 硕博 征文启事 截稿", "法学综合"),
        QueryPreset("会议", "中国法学会 民商法学 刑法学 学术年会 征文启事 截稿", "民商法,刑法"),
        QueryPreset("会议", "数字法学 人工智能法治 涉外法治 法学院 征文启事", "数字法,国际法"),
        QueryPreset("期刊", "法律评论 法学集刊 法学核心 征稿启事 截稿", "法学综合"),
        QueryPreset("比赛", "高校 法学院 香港 澳门 法学 征文大赛 征文启事", "法学综合")
    )

    fun testConnection(endpoint: String, apiKey: String): String {
        val cleanKey = SecureSettingsStore.sanitizeApiKey(apiKey)
        require(cleanKey.isNotBlank()) { "请先填写元宝搜索 API Key（从腾讯云元宝搜索控制台复制）" }
        val url = endpoint.trim().ifBlank { SecureSettingsStore.DEFAULT_YUANBAO_URL }
        val hits = executeSearch(
            endpoint = url,
            apiKey = cleanKey,
            query = "法学 征文启事",
            freshness = "d30",
            cnt = 10,
            needContent = false
        )
        return "元宝搜索连通成功！测试返回 ${hits.size} 条公开结果"
    }

    fun fetchLatestLawCfps(settings: AppSettings): List<CachedCfpEntity> {
        val cleanKey = SecureSettingsStore.sanitizeApiKey(settings.yuanbaoApiKey)
        require(cleanKey.isNotBlank()) {
            "请先在「设置 → 搜索与 AI 密钥配置」填入腾讯云元宝搜索 API Key"
        }
        val endpoint = settings.yuanbaoApiUrl.trim().ifBlank { SecureSettingsStore.DEFAULT_YUANBAO_URL }
        val now = System.currentTimeMillis()
        val today = LocalDate.now().toString()
        val seenUrls = mutableSetOf<String>()
        val results = mutableListOf<CachedCfpEntity>()
        var lastError: String? = null
        var fallbackWebFetches = 0
        var aiRefineCalls = 0
        val maxFallbackWebFetches = 8
        val maxAiRefineCalls = 8

        for (preset in MOBILE_QUERIES) {
            val pages = try {
                executeSearch(
                    endpoint = endpoint,
                    apiKey = cleanKey,
                    query = preset.query,
                    freshness = "d30",
                    cnt = 10,
                    needContent = true
                )
            } catch (e: Exception) {
                lastError = e.message
                continue
            }

            for (page in pages) {
                val cleanUrl = page.url.trim().substringBefore('#').trimEnd('/')
                if (cleanUrl.isBlank() || !seenUrls.add(cleanUrl)) continue

                // 先快速过滤非征文噪声与不符目标受众（如仅限博士/仅限高级职称/仅限实务界/仅限本科生）
                if (!Regex("(?:征文|征稿|约稿|选题|论文|年会|论坛|大赛)").containsMatchIn(page.title + page.snippet)) {
                    continue
                }
                val preEval = CfpAudienceFilter.evaluate(
                    title = page.title,
                    organizer = page.site,
                    requirements = page.snippet,
                    fullText = page.content,
                    sourceUrl = cleanUrl
                )
                if (!preEval.eligible) {
                    continue
                }

                // 优先直接复用元宝搜索原生返回的完整正文 content；为空时限量兜底轻抓网页，防止移动端刷新卡顿
                val detailBody = page.content.take(3200).ifBlank {
                    if (fallbackWebFetches < maxFallbackWebFetches) {
                        fallbackWebFetches++
                        fetchPageExcerpt(cleanUrl)
                    } else ""
                }
                val combined = buildString {
                    appendLine("标题：${page.title}")
                    if (page.snippet.isNotBlank()) appendLine("摘要：${page.snippet}")
                    if (detailBody.isNotBlank()) appendLine("正文：$detailBody")
                }

                // 先毫秒级离线正则抽取；若配置了 BYOK AI 且正文较完整，限量调用六维准入裁判（最多 8 条/次刷新）进行语义精审与字段净化
                val regexDraft = WechatCfpParser.parseOfflineRegex(combined, cleanUrl, page.title)
                val draft = if (
                    settings.byokApiKey.isNotBlank() &&
                    detailBody.length >= 60 &&
                    aiRefineCalls < maxAiRefineCalls
                ) {
                    aiRefineCalls++
                    val judged = runCatching {
                        WechatCfpParser.judgeYuanbaoCfpWithByok(combined, cleanUrl, settings)
                    }.getOrNull()
                    if (judged != null && !judged.eligible) {
                        continue
                    }
                    judged?.draft?.takeIf { it.title.isNotBlank() } ?: regexDraft
                } else {
                    regexDraft
                }

                val finalTitle = CfpAudienceFilter.sanitizeDisplayText(draft.title.ifBlank { page.title })
                if (finalTitle.length < 5) continue

                val validDeadline = draft.deadline.takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) }
                val finalReq = CfpAudienceFilter.sanitizeRequirements(draft.requirements)
                    .ifBlank { CfpAudienceFilter.sanitizeDisplayText(page.snippet).take(160) }
                val finalOrg = CfpAudienceFilter.sanitizeDisplayText(draft.organizer.ifBlank { page.site }).take(50)
                val cleanEmail = CfpAudienceFilter.sanitizeEmail(draft.email)
                val postEval = CfpAudienceFilter.evaluate(
                    title = finalTitle,
                    organizer = finalOrg,
                    requirements = finalReq,
                    fullText = detailBody,
                    sourceUrl = cleanUrl,
                    deadline = validDeadline,
                    email = cleanEmail,
                    llmAudience = draft.targetAudience
                )
                if (!postEval.eligible) continue

                val verifiedTags = LawDisciplineClassifier.classifyAsCsv(
                    title = finalTitle,
                    organizer = finalOrg,
                    requirements = finalReq,
                    fullText = detailBody,
                    candidateTagsCsv = draft.disciplineTags
                )

                results.add(
                    CachedCfpEntity(
                        id = makeStableId(cleanUrl, finalTitle),
                        title = finalTitle,
                        category = draft.category.ifBlank { preset.category },
                        organizer = finalOrg,
                        disciplineTags = verifiedTags,
                        deadline = validDeadline,
                        email = cleanEmail,
                        requirements = finalReq,
                        sourceUrl = cleanUrl,
                        publishDate = normalizeDate(page.publishDate).ifBlank { today },
                        isManualWechat = false,
                        syncedAt = now,
                        targetAudience = postEval.targetAudience
                    )
                )
            }
        }

        if (results.isEmpty() && lastError != null) {
            throw IllegalStateException(lastError)
        }
        return CfpAudienceFilter.dedupeEntities(results)
    }

    internal data class RawHit(
        val title: String,
        val url: String,
        val snippet: String,
        val content: String,
        val publishDate: String,
        val site: String
    )

    private fun executeSearch(
        endpoint: String,
        apiKey: String,
        query: String,
        freshness: String,
        cnt: Int,
        needContent: Boolean
    ): List<RawHit> {
        val validCnt = when {
            cnt <= 10 -> 10
            cnt <= 20 -> 20
            cnt <= 30 -> 30
            cnt <= 40 -> 40
            else -> 50
        }

        // 如果用户填的是 MCP 端点（/Mcp），自动走官方 Streamable HTTP JSON-RPC 2.0 协议调用 SearchPro
        val isMcp = endpoint.trimEnd('/').endsWith("/Mcp", ignoreCase = true)
        val reqBody = if (isMcp) {
            val args = JSONObject()
                .put("Query", query)
                .put("Cnt", validCnt)
                .put("Freshness", freshness)
                .put("NeedContent", needContent)
            JSONObject()
                .put("jsonrpc", "2.0")
                .put("id", 1)
                .put("method", "tools/call")
                .put(
                    "params",
                    JSONObject()
                        .put("name", "SearchPro")
                        .put("arguments", args)
                )
        } else {
            JSONObject()
                .put("Query", query)
                .put("Cnt", validCnt)
                .put("Freshness", freshness)
                .put("NeedContent", needContent)
        }

        val acceptHeader = if (isMcp) "application/json, text/event-stream" else "application/json"
        val respText = JsonSyncClient.httpPostJson(
            endpoint = endpoint,
            apiKey = apiKey,
            jsonBody = reqBody.toString(),
            timeoutMs = 25_000,
            acceptHeader = acceptHeader
        )
        return parseOfficialResponse(respText, isMcp = isMcp)
    }

    internal fun parseOfficialResponse(respText: String, isMcp: Boolean = false): List<RawHit> {
        // 兼容 MCP Streamable HTTP 返回 SSE (`event: message\ndata: {...}`) 的格式
        val payloadText = if (isMcp && !respText.trimStart().startsWith("{")) {
            respText.lineSequence()
                .map { it.trim() }
                .filter { it.startsWith("data:") }
                .map { it.removePrefix("data:").trim() }
                .lastOrNull { it.startsWith("{") }
                ?: respText
        } else {
            respText
        }
        val root = runCatching { JSONObject(payloadText) }.getOrElse {
            throw IllegalStateException("元宝接口返回了非 JSON 内容，请确认接口地址为 https://api.wsa.cloud.tencent.com/SearchPro")
        }

        if (isMcp) {
            val rpcErr = root.optJSONObject("error")
            if (rpcErr != null) {
                throw IllegalStateException("MCP 错误：${rpcErr.optString("message")}")
            }
            val result = root.optJSONObject("result")
            if (result?.optBoolean("isError", false) == true) {
                val errText = result.optJSONArray("content")?.optJSONObject(0)?.optString("text").orEmpty()
                throw IllegalStateException("元宝搜索返回错误：$errText")
            }
            val innerText = result?.optJSONArray("content")?.optJSONObject(0)?.optString("text").orEmpty()
            if (innerText.isBlank()) return emptyList()
            val innerJson = runCatching { JSONObject(innerText) }.getOrNull() ?: return emptyList()
            return parseSearchProRoot(innerJson)
        }

        return parseSearchProRoot(root)
    }

    private fun parseSearchProRoot(root: JSONObject): List<RawHit> {
        val resObj = root.optJSONObject("Response") ?: root
        val error = resObj.optJSONObject("Error")
        if (error != null) {
            val code = error.optString("Code")
            val msg = error.optString("Message")
            throw IllegalStateException("元宝 API 报错（$code）：$msg")
        }

        val pagesArr: JSONArray = resObj.optJSONArray("Pages") ?: return emptyList()
        val out = mutableListOf<RawHit>()
        for (i in 0 until pagesArr.length()) {
            val rawItem = pagesArr.opt(i) ?: continue
            val obj = when (rawItem) {
                is JSONObject -> rawItem
                is String -> runCatching { JSONObject(rawItem) }.getOrNull()
                else -> null
            } ?: continue

            val display = obj.optJSONObject("display")
            val title = (display?.optString("title").orEmpty().ifBlank { obj.optString("title") }).trim()
            val url = (display?.optString("url").orEmpty().ifBlank { obj.optString("url") }).trim()
            val snippet = obj.optString("passage").ifBlank { obj.optString("snippet") }.trim()
            val content = obj.optString("content").trim()
            val date = (display?.optString("date").orEmpty().ifBlank { obj.optString("date") }).trim()
            val site = obj.optString("site").trim()

            if (title.isNotEmpty() && url.isNotEmpty()) {
                out.add(RawHit(title, url, snippet, content, date, site))
            }
        }
        return out
    }

    private fun normalizeDate(raw: String): String {
        val m = Regex("(20\\d{2})[-/.](\\d{1,2})[-/.](\\d{1,2})").find(raw) ?: return ""
        return "${m.groupValues[1]}-${m.groupValues[2].padStart(2, '0')}-${m.groupValues[3].padStart(2, '0')}"
    }

    private fun fetchPageExcerpt(url: String): String {
        val html = JsonSyncClient.httpGetText(url, timeoutMs = 8_000) ?: return ""
        return runCatching {
            val doc = Jsoup.parse(html, url)
            doc.select("script, style, nav, footer, header").remove()
            doc.body().text().replace(Regex("\\s+"), " ").trim().take(2800)
        }.getOrDefault("")
    }

    private fun makeStableId(url: String, title: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest("$url|$title".toByteArray(Charsets.UTF_8))
        val hex = bytes.take(4).joinToString("") { "%02x".format(it) }
        return "cfp_yb_$hex"
    }
}
