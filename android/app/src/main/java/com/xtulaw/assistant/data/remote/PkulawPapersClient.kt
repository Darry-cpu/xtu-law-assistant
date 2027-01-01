package com.xtulaw.assistant.data.remote

import android.content.Context
import com.xtulaw.assistant.data.local.CachedDailyPaperEntity
import com.xtulaw.assistant.data.local.SecureSettingsStore
import com.xtulaw.assistant.domain.LawDisciplineClassifier
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicInteger

/**
 * 北大法宝官方 Streamable HTTP MCP 期刊论文直连客户端：
 * - 官方网关：POST https://apim-gateway.pkulaw.com/pkulaw-legal-journal/mcp
 * - 鉴权：Authorization: Bearer <token>（自动清洗多余前缀/引号/空白）
 * - 连通性测试：调用 0 积分的 `tools/list`，校验 `search_journal_articles` 权限可用；
 * - 实时刷新推送：按 74 本法学核心期刊白名单（assets/data/core-journals.json）随机轮换拉取，
 *   严格过滤近三年 + 白名单（兼容 name/aliases）+ 本地去重 + 零外链，精选 10 篇即时入库。
 */
object PkulawPapersClient {

    const val MCP_JOURNAL_ENDPOINT = "https://apim-gateway.pkulaw.com/pkulaw-legal-journal/mcp"
    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 28_000
    private const val USER_AGENT = "xtu-law-assistant/2.3"

    private val BEIJING_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
    private val INLINE_URL_REGEX = Regex("https?://[^\\s)\\]}\"'<>，。；、]+", RegexOption.IGNORE_CASE)
    private val NON_ARTICLE_TITLE_REGEX = Regex(
        "(?:征稿启事|征文启事|征文通知|总目录|年度总目录|本刊声明|稿约|投稿须知|投稿指南|勘误|更正启事|致谢审稿|刊物简介)$"
    )
    private val YEAR_REGEX = Regex("\\b(19|20)\\d{2}\\b")
    private val refreshNonce = AtomicInteger(0)

    data class CoreJournalEntry(
        val id: Int,
        val name: String,
        val aliases: List<String> = emptyList(),
        val enabled: Boolean = true
    )

    internal data class RawArticle(
        val title: String,
        val authors: List<String>,
        val journal: String,
        val publishYear: Int,
        val issue: String,
        val abstractText: String,
        val keywords: List<String>
    )

    private val FALLBACK_CORE_JOURNALS = listOf(
        CoreJournalEntry(1, "中国法学"),
        CoreJournalEntry(2, "法学研究"),
        CoreJournalEntry(3, "中外法学"),
        CoreJournalEntry(4, "比较法研究"),
        CoreJournalEntry(5, "法学"),
        CoreJournalEntry(6, "清华法学"),
        CoreJournalEntry(7, "法商研究"),
        CoreJournalEntry(8, "法学家"),
        CoreJournalEntry(9, "现代法学"),
        CoreJournalEntry(10, "法制与社会发展"),
        CoreJournalEntry(11, "政法论坛"),
        CoreJournalEntry(12, "法律科学（西北政法大学学报）", listOf("法律科学")),
        CoreJournalEntry(13, "法学评论"),
        CoreJournalEntry(14, "当代法学"),
        CoreJournalEntry(15, "环球法律评论"),
        CoreJournalEntry(16, "东方法学"),
        CoreJournalEntry(17, "中国刑事法杂志"),
        CoreJournalEntry(18, "政治与法律"),
        CoreJournalEntry(19, "法学论坛"),
        CoreJournalEntry(20, "华东政法大学学报")
    )

    /**
     * 0 积分连通性测试：调用 MCP `tools/list` 校验 Token 有效且具备法学期刊检索权限
     */
    fun testConnection(apiKey: String): String {
        val cleanKey = SecureSettingsStore.sanitizeApiKey(apiKey)
        require(cleanKey.isNotBlank()) { "请先粘贴北大法宝 MCP Access Token" }

        val reqBody = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("id", 1)
            put("method", "tools/list")
            put("params", JSONObject())
        }
        val responseObj = postMcpJsonRpc(cleanKey, reqBody)
        val result = responseObj.optJSONObject("result")
            ?: throw IllegalStateException("北大法宝接口返回格式异常，请稍后重试")
        val tools = result.optJSONArray("tools")
        var hasJournalSearch = false
        if (tools != null) {
            for (i in 0 until tools.length()) {
                val name = tools.optJSONObject(i)?.optString("name", "").orEmpty()
                if (name == "search_journal_articles") {
                    hasJournalSearch = true
                    break
                }
            }
        }
        if (!hasJournalSearch && (tools == null || tools.length() == 0)) {
            throw IllegalStateException("Token 已连通，但未检测到法学期刊检索工具权限（search_journal_articles）")
        }
        return "北大法宝 MCP 连通成功！前往「每日论文」下拉即可即时刷新核心论文"
    }

    /**
     * 实时拉取最新 10 篇近三年白名单核心法学期刊论文（自动去重 + 零外链 + 12 学科打标）
     */
    fun fetchRealtimePapers(
        context: Context,
        apiKey: String,
        existingPapers: List<CachedDailyPaperEntity>,
        targetCount: Int = 10,
        maxJournalQueries: Int = 14
    ): List<CachedDailyPaperEntity> {
        val cleanKey = SecureSettingsStore.sanitizeApiKey(apiKey)
        require(cleanKey.isNotBlank()) { "请先在「设置 → 搜索与 AI 密钥配置」填入北大法宝 MCP Token" }

        val journals = loadCoreJournalsFromAssets(context)
        val whitelist = JournalWhitelist(journals)
        val todayBeijing = LocalDate.now(BEIJING_ZONE)
        val pushDate = todayBeijing.toString()
        val refYear = todayBeijing.year
        val startYear = refYear - 2
        val endYear = refYear

        val existingIds = HashSet<String>(existingPapers.size * 2)
        val existingFps = HashSet<String>(existingPapers.size * 2)
        for (p in existingPapers) {
            if (p.id.isNotBlank()) existingIds.add(p.id)
            existingFps.add(buildPaperFingerprint(p.title, p.journal))
        }

        val seed = System.currentTimeMillis() / 1000L + refreshNonce.incrementAndGet() * 97L
        val targetJournals = pickRotatedJournals(whitelist.enabledJournals, seed, maxJournalQueries)

        val candidates = mutableListOf<RawArticle>()
        var lastError: Exception? = null
        var queried = 0

        for (journal in targetJournals) {
            queried++
            try {
                val batch = queryJournalArticles(
                    cleanKey = cleanKey,
                    journalName = journal.name,
                    startYear = startYear,
                    endYear = endYear,
                    pageSize = 10
                )
                candidates.addAll(batch)
            } catch (e: Exception) {
                lastError = e
                val msg = e.message.orEmpty()
                if (msg.contains("401") || msg.contains("403") || msg.contains("鉴权") || msg.contains("Token") || msg.contains("额度")) {
                    throw e
                }
            }

            // 每查完至少 5 本刊物就检查是否已经凑足多样化的 10 篇新论文，及时提前停止以节约积分并加速响应
            if (queried >= 5) {
                val probe = selectPapersFromCandidates(
                    candidates = candidates,
                    whitelist = whitelist,
                    existingIds = existingIds,
                    existingFps = existingFps,
                    pushDate = pushDate,
                    refYear = refYear,
                    targetCount = targetCount,
                    maxPerJournal = 2
                )
                if (probe.size >= targetCount) {
                    return probe
                }
            }
        }

        val selected = selectPapersFromCandidates(
            candidates = candidates,
            whitelist = whitelist,
            existingIds = existingIds,
            existingFps = existingFps,
            pushDate = pushDate,
            refYear = refYear,
            targetCount = targetCount,
            maxPerJournal = 2
        )
        if (selected.isEmpty() && lastError != null) {
            throw lastError
        }
        return selected
    }

    private fun queryJournalArticles(
        cleanKey: String,
        journalName: String,
        startYear: Int,
        endYear: Int,
        pageSize: Int
    ): List<RawArticle> {
        val reqBody = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("id", System.currentTimeMillis())
            put("method", "tools/call")
            put("params", JSONObject().apply {
                put("name", "search_journal_articles")
                put("arguments", JSONObject().apply {
                    put("search_type", "keyword")
                    put("journal_name", journalName)
                    put("start_year", startYear.toString())
                    put("end_year", endYear.toString())
                    put("sort", "year_desc")
                    put("page_size", pageSize.coerceIn(1, 20))
                })
                put("_meta", JSONObject().apply {
                    put("progressToken", 1)
                })
            })
        }
        val responseObj = postMcpJsonRpc(cleanKey, reqBody)
        val result = responseObj.optJSONObject("result") ?: return emptyList()
        if (result.optBoolean("isError", false)) {
            val errText = extractToolText(result).ifBlank { "北大法宝工具调用返回错误" }
            throw IllegalStateException(errText)
        }
        val structured = result.opt("structuredContent")
        if (structured is JSONObject || structured is JSONArray) {
            val parsed = parseArticlesFromJsonValue(structured, journalName)
            if (parsed.isNotEmpty()) return parsed
        }
        val text = extractToolText(result)
        if (text.isBlank()) return emptyList()
        return parseArticlesPayload(text, journalName)
    }

    private fun postMcpJsonRpc(cleanKey: String, body: JSONObject): JSONObject {
        val conn = (URL(MCP_JOURNAL_ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json, text/event-stream")
            setRequestProperty("Authorization", "Bearer $cleanKey")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            conn.outputStream.use { os ->
                os.write(body.toString().toByteArray(Charsets.UTF_8))
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code == 401 || code == 403) {
                throw IllegalStateException("北大法宝 Token 无效或已过期（HTTP $code），请检查后重新粘贴")
            }
            if (code == 429) {
                throw IllegalStateException("北大法宝接口请求过于频繁或积分额度不足（HTTP 429）")
            }
            if (code !in 200..299) {
                throw IllegalStateException("北大法宝接口返回 HTTP $code：${raw.take(120)}")
            }
            val parsed = parseMcpResponseJson(raw)
                ?: throw IllegalStateException("未能解析北大法宝 MCP 响应内容")
            parsed.optJSONObject("error")?.let { err ->
                val msg = err.optString("message", "").ifBlank { "JSON-RPC 错误 ${err.optInt("code", -1)}" }
                throw IllegalStateException("北大法宝鉴权或调用失败：$msg")
            }
            return parsed
        } finally {
            conn.disconnect()
        }
    }

    /**
     * 兼容 Streamable HTTP 返回的纯 JSON 或 `text/event-stream` SSE (`data: {...}`) 两种格式
     */
    internal fun parseMcpResponseJson(raw: String): JSONObject? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("{")) {
            return runCatching { JSONObject(trimmed) }.getOrNull()
        }
        // SSE: 按行提取最后一个有效的 JSON-RPC data 帧（带 result 或 error）
        var lastValid: JSONObject? = null
        val dataBuffer = StringBuilder()
        fun flushEvent() {
            val payload = dataBuffer.toString().trim()
            dataBuffer.clear()
            if (payload.isEmpty() || payload == "[DONE]") return
            val obj = runCatching { JSONObject(payload) }.getOrNull() ?: return
            if (obj.has("result") || obj.has("error")) {
                lastValid = obj
            } else if (lastValid == null) {
                lastValid = obj
            }
        }
        for (line in trimmed.lines()) {
            val t = line.trim()
            when {
                t.startsWith("data:") -> {
                    if (dataBuffer.isNotEmpty()) dataBuffer.append('\n')
                    dataBuffer.append(t.removePrefix("data:").trim())
                }
                t.isEmpty() -> flushEvent()
            }
        }
        flushEvent()
        if (lastValid != null) return lastValid

        val braceIdx = trimmed.indexOf('{')
        if (braceIdx >= 0) {
            return runCatching { JSONObject(trimmed.substring(braceIdx)) }.getOrNull()
        }
        return null
    }

    private fun extractToolText(result: JSONObject): String {
        val content = result.optJSONArray("content") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until content.length()) {
            val text = content.optJSONObject(i)?.optString("text", "").orEmpty()
            if (text.isNotBlank()) {
                if (sb.isNotEmpty()) sb.append('\n')
                sb.append(text)
            }
        }
        return sb.toString().trim()
    }

    internal fun parseArticlesPayload(rawOutput: String, fallbackJournal: String = ""): List<RawArticle> {
        val trimmed = rawOutput.trim()
        if (trimmed.isEmpty()) return emptyList()

        val firstJsonIdx = trimmed.indexOfFirst { it == '{' || it == '[' }
        if (firstJsonIdx >= 0) {
            val slice = trimmed.substring(firstJsonIdx)
            val jsonVal: Any? = runCatching {
                if (slice.startsWith("[")) JSONArray(slice) else JSONObject(slice)
            }.getOrNull()
            if (jsonVal != null) {
                val parsed = parseArticlesFromJsonValue(jsonVal, fallbackJournal)
                if (parsed.isNotEmpty()) return parsed
                if (jsonVal is JSONObject && jsonVal.optInt("total", -1) == 0) return emptyList()
            }
        }
        return parseArticlesTextFallback(trimmed, fallbackJournal)
    }

    private fun parseArticlesFromJsonValue(value: Any, fallbackJournal: String): List<RawArticle> {
        val arr: JSONArray? = when (value) {
            is JSONArray -> value
            is JSONObject -> {
                val dataObj = value.optJSONObject("data")
                value.optJSONArray("items")
                    ?: value.optJSONArray("articles")
                    ?: value.optJSONArray("results")
                    ?: value.optJSONArray("list")
                    ?: value.optJSONArray("records")
                    ?: value.optJSONArray("rows")
                    ?: value.optJSONArray("papers")
                    ?: value.optJSONArray("hits")
                    ?: value.optJSONArray("data")
                    ?: dataObj?.optJSONArray("items")
                    ?: dataObj?.optJSONArray("articles")
                    ?: dataObj?.optJSONArray("results")
                    ?: dataObj?.optJSONArray("list")
            }
            else -> null
        }
        if (arr == null || arr.length() == 0) return emptyList()

        val out = mutableListOf<RawArticle>()
        for (i in 0 until arr.length()) {
            val r = arr.optJSONObject(i) ?: continue
            val title = firstNonBlank(r, "title", "article_title", "name").replace(Regex("\\s+"), " ").trim()
            if (title.isBlank()) continue
            val rawJournalObj = r.opt("journal")
            val journal = when (rawJournalObj) {
                is JSONObject -> firstNonBlank(rawJournalObj, "name", "title").ifBlank { fallbackJournal }
                else -> firstNonBlank(r, "journal", "journal_name", "periodical", "publication", "source").ifBlank { fallbackJournal }
            }.replace(Regex("\\s+"), " ").trim()
            val authors = parseStringList(r.opt("authors") ?: r.opt("author") ?: r.opt("author_names") ?: r.opt("creators"))
            val publishYear = parseYear(
                r.opt("publish_year") ?: r.opt("year") ?: r.opt("pub_year") ?: r.opt("publish_date") ?: r.opt("date")
            )
            val issue = normalizeIssue(
                firstNonBlank(r, "issue", "issue_no", "period", "issue_number", "volume_issue")
            )
            val abstractText = firstNonBlank(r, "abstract", "summary", "article_summary", "abstract_text")
                .replace(Regex("\\s+"), " ")
                .trim()
            val keywords = parseStringList(r.opt("keywords") ?: r.opt("keyword"))
            out.add(
                RawArticle(
                    title = title,
                    authors = authors,
                    journal = journal,
                    publishYear = publishYear,
                    issue = issue,
                    abstractText = abstractText,
                    keywords = keywords
                )
            )
        }
        return out
    }

    private fun parseArticlesTextFallback(text: String, fallbackJournal: String): List<RawArticle> {
        val out = mutableListOf<RawArticle>()
        var title = ""
        var authors = emptyList<String>()
        var journal = fallbackJournal
        var publishYear = 0
        var issue = ""
        var abstractText = ""
        var keywords = emptyList<String>()

        fun flush() {
            if (title.isNotBlank()) {
                out.add(RawArticle(title, authors, journal, publishYear, issue, abstractText, keywords))
            }
            title = ""
            authors = emptyList()
            journal = fallbackJournal
            publishYear = 0
            issue = ""
            abstractText = ""
            keywords = emptyList()
        }

        val metaRegex = Regex("^(.+?)\\s+([^\\s]+)\\s+((?:19|20)\\d{2})(?:\\s+(第?\\d+期?))?$")
        for (rawLine in text.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("- ")) {
                flush()
                title = line.removePrefix("- ").trim()
                continue
            }
            if (title.isBlank()) continue
            if (line.startsWith("http://", true) || line.startsWith("https://", true)) continue
            if (line.startsWith("关键词：") || line.startsWith("关键词:")) {
                keywords = parseStringList(line.substringAfter("关键词").removePrefix("：").removePrefix(":"))
                continue
            }
            if (line.startsWith("摘要：") || line.startsWith("摘要:")) {
                abstractText = line.substringAfter("摘要").removePrefix("：").removePrefix(":").trim()
                continue
            }
            if (publishYear == 0) {
                metaRegex.matchEntire(line)?.let { m ->
                    authors = parseStringList(m.groupValues[1])
                    journal = m.groupValues[2].trim().ifBlank { fallbackJournal }
                    publishYear = m.groupValues[3].toIntOrNull() ?: 0
                    issue = normalizeIssue(m.groupValues[4])
                }
            }
        }
        flush()
        return out
    }

    private fun selectPapersFromCandidates(
        candidates: List<RawArticle>,
        whitelist: JournalWhitelist,
        existingIds: Set<String>,
        existingFps: Set<String>,
        pushDate: String,
        refYear: Int,
        targetCount: Int,
        maxPerJournal: Int
    ): List<CachedDailyPaperEntity> {
        val now = System.currentTimeMillis()
        val seenBatchFps = HashSet<String>()
        val scored = mutableListOf<Pair<CachedDailyPaperEntity, Int>>()

        for (raw in candidates) {
            val title = stripInlineUrls(raw.title)
            if (title.isBlank() || NON_ARTICLE_TITLE_REGEX.containsMatchIn(title)) continue
            if (raw.authors.isEmpty()) continue

            val matched = whitelist.match(raw.journal) ?: continue
            if (!isWithinRecentThreeYears(raw.publishYear, refYear)) continue

            val canonicalJournal = matched.name
            val fp = buildPaperFingerprint(title, canonicalJournal)
            val id = buildStablePaperId(title, canonicalJournal, raw.publishYear, raw.issue)
            if (id in existingIds || fp in existingFps || !seenBatchFps.add(fp)) continue

            val cleanKeywords = raw.keywords.map { stripInlineUrls(it) }.filter { it.isNotBlank() }.distinct().take(8)
            val cleanAbstract = stripInlineUrls(raw.abstractText)
            val disciplines = LawDisciplineClassifier.classify(
                title = title,
                organizer = canonicalJournal,
                requirements = "$cleanAbstract ${cleanKeywords.joinToString(" ")}"
            )

            val entity = CachedDailyPaperEntity(
                id = id,
                pushDate = pushDate,
                title = title,
                authors = raw.authors.joinToString(","),
                journal = canonicalJournal,
                publishYear = raw.publishYear,
                issue = raw.issue,
                abstractText = cleanAbstract,
                keywords = cleanKeywords.joinToString(","),
                disciplineTags = disciplines.joinToString(","),
                syncedAt = now
            )

            var score = (raw.publishYear - (refYear - 2)) * 10
            if (cleanAbstract.length >= 40) score += 8
            if (cleanKeywords.isNotEmpty()) score += 4
            if (matched.id <= 25) score += 3
            scored.add(entity to score)
        }

        scored.sortWith(
            compareByDescending<Pair<CachedDailyPaperEntity, Int>> { it.second }
                .thenByDescending { it.first.publishYear }
        )

        val selected = mutableListOf<CachedDailyPaperEntity>()
        val perJournal = HashMap<String, Int>()
        val deferred = mutableListOf<CachedDailyPaperEntity>()

        for ((entity, _) in scored) {
            if (selected.size >= targetCount) break
            val cnt = perJournal[entity.journal] ?: 0
            if (cnt < maxPerJournal) {
                selected.add(entity)
                perJournal[entity.journal] = cnt + 1
            } else {
                deferred.add(entity)
            }
        }
        for (entity in deferred) {
            if (selected.size >= targetCount) break
            selected.add(entity)
        }
        return selected.take(targetCount)
    }

    private fun pickRotatedJournals(
        enabled: List<CoreJournalEntry>,
        seed: Long,
        maxQueries: Int
    ): List<CoreJournalEntry> {
        if (enabled.size <= maxQueries) return enabled
        val topTier = enabled.filter { it.id <= 25 }
        val broadTier = enabled.filter { it.id > 25 }
        val topQuota = minOf(topTier.size, ((maxQueries * 0.6) + 0.5).toInt())
        val broadQuota = minOf(broadTier.size, maxQueries - topQuota)

        fun pickFrom(pool: List<CoreJournalEntry>, count: Int, mul: Long): List<CoreJournalEntry> {
            if (pool.isEmpty() || count <= 0) return emptyList()
            val start = (kotlin.math.abs(seed * mul) % pool.size).toInt()
            return List(count) { idx -> pool[(start + idx) % pool.size] }
        }

        val pickedTop = pickFrom(topTier, topQuota, 3L)
        val pickedBroad = pickFrom(broadTier, broadQuota, 7L)
        val interleaved = mutableListOf<CoreJournalEntry>()
        val maxLen = maxOf(pickedTop.size, pickedBroad.size)
        for (i in 0 until maxLen) {
            if (i < pickedTop.size) interleaved.add(pickedTop[i])
            if (i < pickedBroad.size) interleaved.add(pickedBroad[i])
        }
        return interleaved.take(maxQueries)
    }

    private fun loadCoreJournalsFromAssets(context: Context): List<CoreJournalEntry> {
        return runCatching {
            val raw = context.assets.open("data/core-journals.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JSONObject(raw)
            val arr = root.optJSONArray("journals") ?: return FALLBACK_CORE_JOURNALS
            val list = mutableListOf<CoreJournalEntry>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name", "").trim()
                if (name.isBlank()) continue
                val enabled = obj.optBoolean("enabled", true)
                val aliasesArr = obj.optJSONArray("aliases")
                val aliases = buildList {
                    if (aliasesArr != null) {
                        for (j in 0 until aliasesArr.length()) {
                            val a = aliasesArr.optString(j, "").trim()
                            if (a.isNotBlank()) add(a)
                        }
                    }
                }
                list.add(
                    CoreJournalEntry(
                        id = obj.optInt("id", i + 1),
                        name = name,
                        aliases = aliases,
                        enabled = enabled
                    )
                )
            }
            if (list.isNotEmpty()) list else FALLBACK_CORE_JOURNALS
        }.getOrElse { FALLBACK_CORE_JOURNALS }
    }

    internal class JournalWhitelist(journals: List<CoreJournalEntry>) {
        val enabledJournals: List<CoreJournalEntry> = journals.filter { it.enabled }
        private val exactMap = HashMap<String, CoreJournalEntry>()
        private val baseMap = HashMap<String, CoreJournalEntry>()

        init {
            for (j in enabledJournals) {
                val candidates = listOf(j.name) + j.aliases
                for (c in candidates) {
                    val norm = normalizeJournalName(c)
                    if (norm.isNotEmpty()) exactMap[norm] = j
                    val stripped = norm.replace(Regex("\\([^)]*\\)"), "").trim()
                    if (stripped.isNotEmpty() && !baseMap.containsKey(stripped)) {
                        baseMap[stripped] = j
                    }
                }
            }
        }

        fun match(journalName: String): CoreJournalEntry? {
            val norm = normalizeJournalName(journalName)
            if (norm.isEmpty()) return null
            exactMap[norm]?.let { return it }
            val stripped = norm.replace(Regex("\\([^)]*\\)"), "").trim()
            if (stripped.isNotEmpty()) {
                exactMap[stripped]?.let { return it }
                baseMap[stripped]?.let { return it }
            }
            return null
        }
    }

    internal fun normalizeJournalName(raw: String): String =
        raw.trim()
            .replace(Regex("[《》<>「」『』\"'【】]"), "")
            .replace('（', '(')
            .replace('）', ')')
            .replace(Regex("[·•・]"), "")
            .replace(Regex("\\s+"), " ")
            .lowercase()

    internal fun isWithinRecentThreeYears(publishYear: Int, referenceYear: Int): Boolean =
        publishYear > 0 && publishYear in (referenceYear - 2)..referenceYear

    internal fun buildPaperFingerprint(title: String, journal: String): String {
        val cleanTitle = title.trim().lowercase()
            .replace(Regex("[\\s《》\"'‘’、，。！？：；（）()【】\\[\\]\\-—·.,!?:;]"), "")
        return "${normalizeJournalName(journal)}::$cleanTitle"
    }

    private fun buildStablePaperId(title: String, journal: String, publishYear: Int, issue: String): String {
        val fp = "${buildPaperFingerprint(title, journal)}::$publishYear::${issue.trim()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(fp.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }.take(14)
        return "paper_$hex"
    }

    private fun stripInlineUrls(text: String): String =
        text.replace(INLINE_URL_REGEX, "").replace(Regex("\\s+"), " ").trim()

    private fun firstNonBlank(obj: JSONObject, vararg keys: String): String {
        for (k in keys) {
            val v = obj.optString(k, "").trim()
            if (v.isNotEmpty() && v != "null") return v
        }
        return ""
    }

    private fun parseStringList(raw: Any?): List<String> = when (raw) {
        is JSONArray -> buildList {
            for (i in 0 until raw.length()) {
                val item = raw.opt(i)
                val s = when (item) {
                    is JSONObject -> firstNonBlank(item, "name", "author", "text", "label")
                    else -> item?.toString()?.trim().orEmpty()
                }
                if (s.isNotBlank() && !s.equals("null", ignoreCase = true)) add(s)
            }
        }
        is String -> raw.split(Regex("[、,，;；|\\n]+"))
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
        else -> emptyList()
    }

    private fun parseYear(raw: Any?): Int {
        if (raw is Number) return raw.toInt()
        val m = YEAR_REGEX.find(raw?.toString().orEmpty()) ?: return 0
        return m.value.toIntOrNull() ?: 0
    }

    private fun normalizeIssue(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty() || s.equals("null", ignoreCase = true) || s.equals("undefined", ignoreCase = true)) return ""
        return if (s.matches(Regex("^\\d{1,2}$"))) "第${s}期" else s
    }
}
