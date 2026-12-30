package com.xtulaw.assistant.data.remote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.xtulaw.assistant.data.local.CachedCfpEntity
import com.xtulaw.assistant.data.local.CachedDailyPaperEntity
import com.xtulaw.assistant.data.local.CachedLectureEntity
import com.xtulaw.assistant.data.local.CachedNoticeEntity
import com.xtulaw.assistant.data.local.CachedRuleEntity
import com.xtulaw.assistant.data.local.SecureSettingsStore
import com.xtulaw.assistant.domain.CfpAudienceFilter
import com.xtulaw.assistant.domain.LawDisciplineClassifier
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.time.LocalDate

data class ParsedLecturesResult(
    val updatedAt: String,
    val items: List<CachedLectureEntity>,
    val sourceLabel: String
)

data class ParsedCfpsResult(
    val updatedAt: String,
    val items: List<CachedCfpEntity>,
    val sourceLabel: String
)

data class ParsedNoticesResult(
    val updatedAt: String,
    val items: List<CachedNoticeEntity>,
    val sourceLabel: String
)

data class ParsedRulesResult(
    val updatedAt: String,
    val items: List<CachedRuleEntity>,
    val sourceLabel: String
)

data class ParsedDailyPapersResult(
    val updatedAt: String,
    val items: List<CachedDailyPaperEntity>,
    val sourceLabel: String
)

data class PosterAiExtract(
    val eventTime: String,
    val location: String,
    val meetingId: String
)

/**
 * 静态 JSON 多级镜像拉取 + 离线预置读取 + 湘大官网直连兜底抓取 + 详情页海报按需 AI 解析
 */
object JsonSyncClient {

    private const val XTU_LIST_URL = "https://law.xtu.edu.cn/s/xsyg.htm"
    private const val XTU_FALLBACK_LIST_URL = "https://fxxb.xtu.edu.cn/s/xsyg.htm"
    private const val XTU_NOTICES_URL = "https://fxxb.xtu.edu.cn/tzgg.htm"
    private const val XTU_NOTICES_FALLBACK_URL = "https://law.xtu.edu.cn/tzgg.htm"
    private const val XTU_RULES_URL = "https://fxxb.xtu.edu.cn/gzzd.htm"
    private const val XTU_RULES_FALLBACK_URL = "https://law.xtu.edu.cn/gzzd.htm"
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 15; Tablet) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private fun JSONObject.optClean(key: String): String =
        optString(key, "").takeIf { it.isNotEmpty() && it != "null" }.orEmpty().trim()

    fun bustUrl(url: String, slotMinutes: Int = 5): String {
        val slot = System.currentTimeMillis() / (slotMinutes * 60_000L)
        val sep = if (url.contains('?')) '&' else '?'
        return "$url${sep}v=$slot"
    }

    /**
     * 国内直连高速 GitHub 代理与多级镜像回退链（与 AppUpdateManager 同源，实测大陆 0.6-1.2s 直达）
     */
    fun buildMirrorUrls(repoSlug: String, relativeFilePath: String): List<String> {
        val cleanSlug = repoSlug.trim().removePrefix("https://github.com/").trim('/')
        if (!cleanSlug.contains('/')) return emptyList()
        val cleanPath = relativeFilePath.trimStart('/')
        val rawGithub = "https://raw.githubusercontent.com/$cleanSlug/main/$cleanPath"
        return listOf(
            "https://gh-proxy.org/$rawGithub",
            "https://hk.gh-proxy.org/$rawGithub",
            "https://cdn.jsdelivr.net/gh/$cleanSlug@main/$cleanPath",
            "https://gh-proxy.com/$rawGithub",
            rawGithub
        )
    }

    fun loadBundledLectures(context: Context): ParsedLecturesResult {
        val text = context.assets.open("data/lectures.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        return parseLecturesJson(text, "内置离线快照")
    }

    fun loadBundledCfps(context: Context): ParsedCfpsResult {
        val text = context.assets.open("data/cfps.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        return parseCfpsJson(text, "内置离线快照")
    }

    fun loadBundledNotices(context: Context): ParsedNoticesResult {
        val text = context.assets.open("data/notices.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        return parseNoticesJson(text, "内置离线快照")
    }

    fun loadBundledRules(context: Context): ParsedRulesResult {
        val text = context.assets.open("data/rules.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        return parseRulesJson(text, "内置离线快照")
    }

    fun loadBundledDailyPapers(context: Context): ParsedDailyPapersResult {
        val text = context.assets.open("data/daily-papers.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        return parseDailyPapersJson(text, "内置离线快照")
    }

    fun parseLecturesJson(jsonText: String, sourceLabel: String): ParsedLecturesResult {
        val root = JSONObject(jsonText)
        val updatedAt = root.optClean("updated_at")
        val arr = root.optJSONArray("items") ?: JSONArray()
        val now = System.currentTimeMillis()
        val list = mutableListOf<CachedLectureEntity>()

        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optClean("id")
            val title = o.optClean("title")
            if (id.isEmpty() || title.isEmpty()) continue
            val posterUrls = o.optJSONArray("poster_urls")?.toString() ?: "[]"
            list.add(
                CachedLectureEntity(
                    id = id,
                    title = title,
                    rawTitle = o.optClean("raw_title").ifEmpty { title },
                    series = o.optClean("series"),
                    speaker = o.optClean("speaker"),
                    publishDate = o.optClean("publish_date"),
                    eventTime = o.optClean("event_time"),
                    location = o.optClean("location"),
                    meetingId = o.optClean("meeting_id"),
                    posterUrl = o.optClean("poster_url"),
                    posterUrlsJson = posterUrls,
                    sourceUrl = o.optClean("source_url"),
                    isReview = o.optBoolean("is_review", false),
                    timeSource = o.optClean("time_source").ifEmpty { "UNKNOWN" },
                    parseConfidence = o.optClean("parse_confidence").ifEmpty { "low" },
                    syncedAt = now
                )
            )
        }
        return ParsedLecturesResult(updatedAt = updatedAt, items = list, sourceLabel = sourceLabel)
    }

    fun parseCfpsJson(jsonText: String, sourceLabel: String): ParsedCfpsResult {
        val root = JSONObject(jsonText)
        val updatedAt = root.optClean("updated_at")
        val arr = root.optJSONArray("items") ?: JSONArray()
        val now = System.currentTimeMillis()
        val list = mutableListOf<CachedCfpEntity>()

        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optClean("id")
            val title = o.optClean("title")
            if (id.isEmpty() || title.isEmpty()) continue
            val tagsArr = o.optJSONArray("discipline_tags")
            val tags = buildList {
                if (tagsArr != null) {
                    for (j in 0 until tagsArr.length()) {
                        val t = tagsArr.optString(j).trim()
                        if (t.isNotEmpty() && t != "null") add(t)
                    }
                }
            }.joinToString(",")

            val organizer = o.optClean("organizer")
            val requirements = o.optClean("requirements")
            val sourceUrl = o.optClean("source_url")
            val deadline = o.optClean("deadline").ifEmpty { null }
            val cleanEmail = CfpAudienceFilter.sanitizeEmail(o.optClean("email"))
            val explicitAudience = o.optClean("target_audience")
            val eval = CfpAudienceFilter.evaluate(
                title = title,
                organizer = organizer,
                requirements = requirements,
                sourceUrl = sourceUrl,
                deadline = deadline,
                email = cleanEmail,
                llmAudience = explicitAudience
            )
            if (!eval.eligible) continue

            val verifiedTags = LawDisciplineClassifier.classifyAsCsv(
                title = title,
                organizer = organizer,
                requirements = requirements,
                candidateTagsCsv = tags
            )

            list.add(
                CachedCfpEntity(
                    id = id,
                    title = title,
                    category = o.optClean("category").ifEmpty { "会议" },
                    organizer = organizer,
                    disciplineTags = verifiedTags,
                    deadline = deadline,
                    email = cleanEmail,
                    requirements = requirements,
                    sourceUrl = sourceUrl,
                    publishDate = o.optClean("publish_date"),
                    isManualWechat = false,
                    syncedAt = now,
                    targetAudience = eval.targetAudience
                )
            )
        }
        return ParsedCfpsResult(updatedAt = updatedAt, items = CfpAudienceFilter.dedupeEntities(list), sourceLabel = sourceLabel)
    }

    fun parseNoticesJson(jsonText: String, sourceLabel: String): ParsedNoticesResult {
        val root = JSONObject(jsonText)
        val updatedAt = root.optClean("updated_at")
        val arr = root.optJSONArray("items") ?: JSONArray()
        val now = System.currentTimeMillis()
        val list = mutableListOf<CachedNoticeEntity>()

        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optClean("id")
            val title = o.optClean("title")
            if (id.isEmpty() || title.isEmpty()) continue
            val tagsArr = o.optJSONArray("tags")
            val tags = buildList {
                if (tagsArr != null) {
                    for (j in 0 until tagsArr.length()) {
                        val t = tagsArr.optString(j).trim()
                        if (t.isNotEmpty() && t != "null") add(t)
                    }
                }
            }.joinToString(",").ifEmpty { tagNoticeByTitle(title).joinToString(",") }

            list.add(
                CachedNoticeEntity(
                    id = id,
                    title = title,
                    publishDate = o.optClean("publish_date"),
                    isPinned = o.optBoolean("is_pinned", false),
                    tags = tags,
                    summary = o.optClean("summary"),
                    contentHtml = o.optClean("content_html"),
                    attachmentsJson = o.optJSONArray("attachments")?.toString() ?: "[]",
                    sourceUrl = o.optClean("source_url"),
                    isExternal = o.optBoolean("is_external", false),
                    syncedAt = now
                )
            )
        }
        return ParsedNoticesResult(updatedAt = updatedAt, items = list, sourceLabel = sourceLabel)
    }

    fun parseRulesJson(jsonText: String, sourceLabel: String): ParsedRulesResult {
        val root = JSONObject(jsonText)
        val updatedAt = root.optClean("updated_at")
        val arr = root.optJSONArray("items") ?: JSONArray()
        val now = System.currentTimeMillis()
        val list = mutableListOf<CachedRuleEntity>()

        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optClean("id")
            val title = o.optClean("title")
            if (id.isEmpty() || title.isEmpty()) continue
            val tagsArr = o.optJSONArray("tags")
            val tags = buildList {
                if (tagsArr != null) {
                    for (j in 0 until tagsArr.length()) {
                        val t = tagsArr.optString(j).trim()
                        if (t.isNotEmpty() && t != "null") add(t)
                    }
                }
            }.joinToString(",").ifEmpty { tagRuleByTitle(title).joinToString(",") }

            list.add(
                CachedRuleEntity(
                    id = id,
                    title = title,
                    publishDate = o.optClean("publish_date"),
                    isPinned = o.optBoolean("is_pinned", false),
                    tags = tags,
                    summary = o.optClean("summary"),
                    contentHtml = o.optClean("content_html"),
                    attachmentsJson = o.optJSONArray("attachments")?.toString() ?: "[]",
                    sourceUrl = o.optClean("source_url"),
                    isExternal = o.optBoolean("is_external", false),
                    syncedAt = now
                )
            )
        }
        return ParsedRulesResult(updatedAt = updatedAt, items = list, sourceLabel = sourceLabel)
    }

    fun fetchNoticesFromMirrors(repoSlug: String): ParsedNoticesResult? {
        val urls = buildMirrorUrls(repoSlug, "data/notices.json")
        for (url in urls) {
            val text = httpGetText(bustUrl(url), timeoutMs = 5_000) ?: continue
            val parsed = runCatching { parseNoticesJson(text, "云端镜像 (${URL(url).host})") }.getOrNull() ?: continue
            if (parsed.items.isNotEmpty()) return parsed
        }
        return null
    }

    fun fetchRulesFromMirrors(repoSlug: String): ParsedRulesResult? {
        val urls = buildMirrorUrls(repoSlug, "data/rules.json")
        for (url in urls) {
            val text = httpGetText(bustUrl(url), timeoutMs = 6_000) ?: continue
            val parsed = runCatching { parseRulesJson(text, "云端镜像 (${URL(url).host})") }.getOrNull() ?: continue
            if (parsed.items.isNotEmpty()) return parsed
        }
        return null
    }

    fun parseDailyPapersJson(jsonText: String, sourceLabel: String): ParsedDailyPapersResult {
        val root = JSONObject(jsonText)
        val updatedAt = root.optClean("updated_at")
        val arr = root.optJSONArray("items") ?: JSONArray()
        val now = System.currentTimeMillis()
        val list = mutableListOf<CachedDailyPaperEntity>()

        fun joinJsonArrayOrString(o: JSONObject, key: String): String {
            val ja = o.optJSONArray(key)
            if (ja != null) {
                return buildList {
                    for (j in 0 until ja.length()) {
                        val s = ja.optString(j).trim()
                        if (s.isNotEmpty() && s != "null") add(s)
                    }
                }.joinToString(",")
            }
            return o.optClean(key)
        }

        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optClean("id")
            val title = o.optClean("title")
            val pushDate = o.optClean("push_date")
            if (id.isEmpty() || title.isEmpty() || pushDate.isEmpty()) continue
            val journal = o.optClean("journal")
            val abstractText = o.optClean("abstract")
            val keywords = joinJsonArrayOrString(o, "keywords")
            val rawTags = joinJsonArrayOrString(o, "discipline_tags")
            val verifiedTags = rawTags.ifBlank {
                LawDisciplineClassifier.classifyAsCsv(
                    title = title,
                    organizer = journal,
                    requirements = "$abstractText $keywords"
                )
            }

            list.add(
                CachedDailyPaperEntity(
                    id = id,
                    pushDate = pushDate,
                    title = title,
                    authors = joinJsonArrayOrString(o, "authors"),
                    journal = journal,
                    publishYear = o.optInt("publish_year", 0),
                    issue = o.optClean("issue"),
                    abstractText = abstractText,
                    keywords = keywords,
                    disciplineTags = verifiedTags,
                    syncedAt = now
                )
            )
        }
        return ParsedDailyPapersResult(updatedAt = updatedAt, items = list, sourceLabel = sourceLabel)
    }

    fun fetchDailyPapersFromMirrors(repoSlug: String): ParsedDailyPapersResult? {
        val urls = buildMirrorUrls(repoSlug, "data/daily-papers.json")
        for (url in urls) {
            val text = httpGetText(bustUrl(url), timeoutMs = 6_000) ?: continue
            val parsed = runCatching { parseDailyPapersJson(text, "云端镜像 (${URL(url).host})") }.getOrNull() ?: continue
            if (parsed.items.isNotEmpty()) return parsed
        }
        return null
    }

    internal fun tagNoticeByTitle(title: String): List<String> = buildList {
        if (Regex("(?:招生|硕博连读|申请-考核|推免|免试攻读|复试|调剂|夏令营|考研|博士生招生|硕士研究生招生)").containsMatchIn(title)) add("招生")
        if (Regex("(?:公示|获奖名单|成绩|拟录取|拟推荐|评定结果|入围名单|名单公告)").containsMatchIn(title)) add("公示")
        if (Regex("(?:奖学金|助学金|资助|奖助|评优|国家奖|学业奖|补助|补贴|先进个人)").containsMatchIn(title)) add("奖助")
        if (Regex("(?:征稿|征文|约稿|刊物|期刊|《[^》]+》.*(?:征稿|征文)|学术年会|研讨会|论坛)").containsMatchIn(title)) add("学术征稿")
        if (Regex("(?:活动|比赛|竞赛|实践|评比|宣讲|培训|辩论|返家乡|普法|志愿|沙龙|讲坛)").containsMatchIn(title)) add("活动")
        if (isEmpty()) add("通知")
    }

    internal fun tagRuleByTitle(title: String): List<String> = buildList {
        if (Regex("(?:本科|辅修|学士|大类分流)").containsMatchIn(title)) add("本科生")
        if (Regex("(?:硕士|法律专业学位|专硕|学硕|硕博)").containsMatchIn(title)) add("硕士")
        if (Regex("(?:博士|直博|硕博)").containsMatchIn(title)) add("博士")
        if (Regex("(?:学位授予|学位评定|学位标准|答辩|学位申请)").containsMatchIn(title)) add("学位授予")
        if (Regex("(?:推免|免试攻读|转专业|保研)").containsMatchIn(title)) add("推免转专业")
        if (Regex("(?:毕业论文|学位论文|论文.*手册|开题|查重|抽检|盲审)").containsMatchIn(title)) add("毕业论文")
        if (isEmpty()) add("规章制度")
    }

    private fun makeDocumentStableId(prefix: String, sourceUrl: String): String {
        val m = Regex("/info/\\d+/(\\d+)\\.htm", RegexOption.IGNORE_CASE).find(sourceUrl)
        if (m != null) return "${prefix}_${m.groupValues[1]}"
        val digest = MessageDigest.getInstance("SHA-256").digest(sourceUrl.trim().toByteArray(Charsets.UTF_8))
        val hex = digest.take(5).joinToString("") { "%02x".format(it) }
        return "${prefix}_ext_$hex"
    }

    private data class CrawledDocumentRecord(
        val id: String,
        val title: String,
        val publishDate: String,
        val isPinned: Boolean,
        val tags: String,
        val summary: String,
        val contentHtml: String,
        val attachmentsJson: String,
        val sourceUrl: String,
        val isExternal: Boolean
    )

    private fun crawlBodaDocumentsDirectly(
        primaryListUrl: String,
        fallbackListUrl: String,
        idPrefix: String,
        isNotice: Boolean,
        maxPages: Int,
        cachedIdsWithContent: Set<String>,
        maxDetailFetches: Int
    ): List<CrawledDocumentRecord> {
        val collected = mutableListOf<CrawledDocumentRecord>()
        val seenUrls = mutableSetOf<String>()
        var currentUrl: String? = primaryListUrl
        val dateRe = Regex("(20\\d{2})[-/.](\\d{1,2})[-/.](\\d{1,2})")
        val pinnedStyleRe = Regex("font-weight\\s*:\\s*(?:bold|[6-9]00)|color\\s*:\\s*(?:#(?:f[0-9a-f]|e[0-9a-f]|d[0-9a-f])[0-3][0-9a-f][0-3][0-9a-f]|red\\b)", RegexOption.IGNORE_CASE)
        val attachExtRe = Regex("\\.(pdf|docx?|xlsx?|pptx?|zip|rar|wps)(?:$|\\?|#)", RegexOption.IGNORE_CASE)
        val dlJspRe = Regex("/system/_content/download\\.jsp", RegexOption.IGNORE_CASE)
        var detailFetches = 0

        for (page in 1..maxPages) {
            val targetUrl = currentUrl ?: break
            val html = (httpGetText(targetUrl, timeoutMs = 8_000)
                ?: if (page == 1) httpGetText(fallbackListUrl, timeoutMs = 8_000) else null)
                ?: break
            val doc = Jsoup.parse(html, targetUrl)

            data class RawRow(
                val id: String,
                val title: String,
                val pubDate: String,
                val url: String,
                var isPinned: Boolean,
                val isExternal: Boolean
            )
            val rows = mutableListOf<RawRow>()
            for (li in doc.select("li")) {
                val dateText = (li.selectFirst("span.time, .time, .date")?.text() ?: li.text()).replace(Regex("\\s+"), " ")
                val dm = dateRe.find(dateText) ?: continue
                val a = li.selectFirst("a[href]") ?: continue
                val rawHref = a.attr("href").trim()
                if (rawHref.isEmpty() || rawHref.startsWith("#") || rawHref.startsWith("javascript", true)) continue
                val isInfo = Regex("info/\\d+/\\d+\\.htm", RegexOption.IGNORE_CASE).containsMatchIn(rawHref)
                val isExtLink = rawHref.startsWith("http", true) && !Regex("xtu\\.edu\\.cn/(?:tzgg|gzzd|index|s/)", RegexOption.IGNORE_CASE).containsMatchIn(rawHref)
                if (!isInfo && !isExtLink) continue
                val absUrl = a.absUrl("href").trim().ifBlank { rawHref }
                if (absUrl.isEmpty() || !seenUrls.add(absUrl)) continue
                val title = a.attr("title").ifBlank { a.text() }.replace(Regex("\\s+"), " ").trim()
                if (title.length < 4) continue
                val pubDate = "${dm.groupValues[1]}-${dm.groupValues[2].padStart(2, '0')}-${dm.groupValues[3].padStart(2, '0')}"
                val stylePinned = page == 1 && (
                    pinnedStyleRe.containsMatchIn(a.attr("style") + " " + li.attr("style")) ||
                        Regex("\\b(?:top|pin|sticky|zd)\\b", RegexOption.IGNORE_CASE).containsMatchIn(li.className() + " " + a.className()) ||
                        li.text().contains("置顶")
                    )
                val isExternal = !Regex("(?:fxxb|law)\\.xtu\\.edu\\.cn", RegexOption.IGNORE_CASE).containsMatchIn(absUrl)
                rows.add(RawRow(makeDocumentStableId(idPrefix, absUrl), title, pubDate, absUrl, stylePinned, isExternal))
            }

            // 首页日期倒挂置顶检测（防止置顶旧文章被误判为最新或中止翻页）
            if (page == 1 && rows.size >= 2) {
                var maxLater = ""
                for (i in rows.indices.reversed()) {
                    if (maxLater.isNotEmpty() && rows[i].pubDate < maxLater) {
                        rows[i].isPinned = true
                    }
                    if (maxLater.isEmpty() || rows[i].pubDate > maxLater) {
                        maxLater = rows[i].pubDate
                    }
                }
            }

            for (row in rows) {
                var finalTitle = row.title
                var summary = ""
                var contentHtml = ""
                val attsArr = JSONArray()

                val needFetch = row.id !in cachedIdsWithContent && detailFetches < maxDetailFetches
                if (needFetch) {
                    detailFetches++
                    val dHtml = httpGetText(row.url, timeoutMs = 6_000)
                    if (dHtml != null) {
                        val dDoc = Jsoup.parse(dHtml, row.url)
                        val isWechat = row.url.contains("mp.weixin.qq.com", ignoreCase = true)
                        val hTitle = (
                            (if (isWechat) dDoc.selectFirst("#activity-name")?.text() else null)
                                ?: dDoc.selectFirst("h1, .arti_title, .content_title, .news_title, title")?.text()
                            ).orEmpty().replace(Regex("\\s+"), " ").removeSuffix("-法学学部").trim()
                        if (hTitle.length >= finalTitle.length && !hTitle.contains("微信公众平台")) {
                            finalTitle = hTitle
                        }

                        // 提取全部附件链接（.pdf/.doc/.docx/.xls/.xlsx 及博达 download.jsp / showVsbpdfIframe）
                        // 兼容博达/Word 将同一附件拆为“图标<a> + 文件名<a>”或“附件：<a> + 文件名<a>”的场景
                        val genericLabelRe = Regex("^(?:附件\\s*\\d*[：:、.]?|下载|点击下载|download\\.jsp|附件下载|正文\\s*PDF\\s*文件\\.pdf|在线预览文档\\.pdf)$", RegexOption.IGNORE_CASE)
                        val iconExtRe = Regex("icon_(pdf|docx?|xlsx?|pptx?|zip|rar)\\b", RegexOption.IGNORE_CASE)
                        val attMap = linkedMapOf<String, Triple<String, String, Boolean>>() // url -> (name, ext, isGeneric)
                        for (link in dDoc.select("a[href]")) {
                            val h = link.attr("href").trim()
                            if (dlJspRe.containsMatchIn(h) || attachExtRe.containsMatchIn(h)) {
                                val absAtt = link.absUrl("href").trim().ifBlank { h }
                                if (absAtt.isEmpty()) continue
                                val rawLabel = link.attr("title").ifBlank { link.text() }.replace("\u00a0", " ").replace(Regex("\\s+"), " ").trim()
                                val iconHint = link.select("img").joinToString(" ") { it.attr("src") + " " + it.attr("orisrc") }
                                if (rawLabel.isEmpty() && iconHint.isBlank()) continue
                                val isGeneric = rawLabel.length < 2 || genericLabelRe.matches(rawLabel)
                                val fallbackName = runCatching {
                                    java.net.URLDecoder.decode(URL(absAtt).path.substringAfterLast('/'), "UTF-8")
                                }.getOrNull()?.takeIf { it.isNotBlank() && !it.equals("download.jsp", ignoreCase = true) } ?: "附件下载"
                                val attName = if (isGeneric) fallbackName else rawLabel
                                val ext = attachExtRe.find(absAtt)?.groupValues?.get(1)?.lowercase()
                                    ?: attachExtRe.find(attName)?.groupValues?.get(1)?.lowercase()
                                    ?: iconExtRe.find(iconHint)?.groupValues?.get(1)?.lowercase()
                                    ?: "file"
                                val prev = attMap[absAtt]
                                if (prev == null) {
                                    attMap[absAtt] = Triple(attName, ext, isGeneric)
                                } else {
                                    val upgradeName = prev.third && !isGeneric
                                    val bestName = if (upgradeName) attName else prev.first
                                    val bestExt = if ((upgradeName || prev.second == "file") && ext != "file") ext else prev.second
                                    attMap[absAtt] = Triple(bestName, bestExt, prev.third && isGeneric)
                                }
                            }
                        }
                        for (m in Regex("showVsbpdfIframe\\(\\s*[\"']([^\"']+\\.pdf[^\"']*)[\"']", RegexOption.IGNORE_CASE).findAll(dHtml)) {
                            val absPdf = runCatching { URL(URL(row.url), m.groupValues[1]).toString() }.getOrNull().orEmpty()
                            if (absPdf.isNotEmpty() && !attMap.containsKey(absPdf)) {
                                attMap[absPdf] = Triple("正文 PDF 文件.pdf", "pdf", true)
                            }
                        }
                        for ((attUrl, triple) in attMap) {
                            attsArr.put(JSONObject().put("name", triple.first).put("url", attUrl).put("ext", triple.second))
                        }

                        val scope = (if (isWechat) dDoc.selectFirst("#js_content") else dDoc.selectFirst(".v_news_content, #vsb_content, .wp_articlecontent")) ?: dDoc.body()
                        scope.select("script, style, iframe, nav, footer, header").remove()
                        val plain = scope.text().replace("\u00a0", " ").replace(Regex("\\s+"), " ").trim()
                        val blocked = isWechat && (plain.contains("环境异常") || plain.contains("完成验证") || plain.length < 30)
                        if (blocked) {
                            summary = "该通知为微信公众号文章，请点击原文链接查看完整正文。"
                        } else {
                            summary = plain.take(220)
                            contentHtml = scope.html().take(60_000)
                        }
                    }
                    Thread.sleep(60)
                }

                val tags = if (isNotice) tagNoticeByTitle(finalTitle) else tagRuleByTitle(finalTitle)
                collected.add(
                    CrawledDocumentRecord(
                        id = row.id,
                        title = finalTitle,
                        publishDate = row.pubDate,
                        isPinned = row.isPinned,
                        tags = tags.joinToString(","),
                        summary = summary,
                        contentHtml = contentHtml,
                        attachmentsJson = attsArr.toString(),
                        sourceUrl = row.url,
                        isExternal = row.isExternal
                    )
                )
            }

            currentUrl = doc.select("a").firstOrNull { el ->
                val t = el.text().replace(Regex("\\s+"), "")
                t == "下页" || t == "下一页"
            }?.absUrl("href")?.takeIf { it.isNotBlank() && it != targetUrl }
        }
        return collected
    }

    fun crawlNoticesDirectly(
        maxPages: Int = 2,
        cachedIdsWithContent: Set<String> = emptySet(),
        maxDetailFetches: Int = 10
    ): ParsedNoticesResult {
        val now = System.currentTimeMillis()
        val items = crawlBodaDocumentsDirectly(
            primaryListUrl = XTU_NOTICES_URL,
            fallbackListUrl = XTU_NOTICES_FALLBACK_URL,
            idPrefix = "xtu_notice",
            isNotice = true,
            maxPages = maxPages,
            cachedIdsWithContent = cachedIdsWithContent,
            maxDetailFetches = maxDetailFetches
        ).map {
            CachedNoticeEntity(
                id = it.id,
                title = it.title,
                publishDate = it.publishDate,
                isPinned = it.isPinned,
                tags = it.tags,
                summary = it.summary,
                contentHtml = it.contentHtml,
                attachmentsJson = it.attachmentsJson,
                sourceUrl = it.sourceUrl,
                isExternal = it.isExternal,
                syncedAt = now
            )
        }
        return ParsedNoticesResult(LocalDate.now().toString(), items, "湘大官网直连")
    }

    fun crawlRulesDirectly(
        maxPages: Int = 1,
        cachedIdsWithContent: Set<String> = emptySet(),
        maxDetailFetches: Int = 10
    ): ParsedRulesResult {
        val now = System.currentTimeMillis()
        val items = crawlBodaDocumentsDirectly(
            primaryListUrl = XTU_RULES_URL,
            fallbackListUrl = XTU_RULES_FALLBACK_URL,
            idPrefix = "xtu_rule",
            isNotice = false,
            maxPages = maxPages,
            cachedIdsWithContent = cachedIdsWithContent,
            maxDetailFetches = maxDetailFetches
        ).map {
            CachedRuleEntity(
                id = it.id,
                title = it.title,
                publishDate = it.publishDate,
                isPinned = it.isPinned,
                tags = it.tags,
                summary = it.summary,
                contentHtml = it.contentHtml,
                attachmentsJson = it.attachmentsJson,
                sourceUrl = it.sourceUrl,
                isExternal = it.isExternal,
                syncedAt = now
            )
        }
        return ParsedRulesResult(LocalDate.now().toString(), items, "湘大官网直连")
    }

    fun fetchLecturesFromMirrors(repoSlug: String): ParsedLecturesResult? {
        val urls = buildMirrorUrls(repoSlug, "data/lectures.json")
        for (url in urls) {
            val text = httpGetText(bustUrl(url), timeoutMs = 5_000) ?: continue
            val parsed = runCatching { parseLecturesJson(text, "云端镜像 (${URL(url).host})") }.getOrNull() ?: continue
            if (parsed.items.isNotEmpty()) {
                return parsed
            }
        }
        return null
    }

    fun fetchCfpsFromMirrors(repoSlug: String): ParsedCfpsResult? {
        val urls = buildMirrorUrls(repoSlug, "data/cfps.json")
        for (url in urls) {
            val text = httpGetText(bustUrl(url), timeoutMs = 5_000) ?: continue
            val parsed = runCatching { parseCfpsJson(text, "云端镜像 (${URL(url).host})") }.getOrNull() ?: continue
            if (parsed.items.isNotEmpty()) {
                return parsed
            }
        }
        return null
    }

    /**
     * App 端本地直连湘潭大学法学学部官网（增量抓取模式：已缓存海报的旧讲座跳过重复拉详情页，刷新仅需 1~3 秒）
     */
    fun crawlXtuLawDirectly(
        maxPages: Int = 2,
        cachedIdsWithPoster: Set<String> = emptySet(),
        maxDetailFetches: Int = 10
    ): ParsedLecturesResult {
        val collected = mutableListOf<CachedLectureEntity>()
        val seenUrls = mutableSetOf<String>()
        var currentUrl: String? = XTU_LIST_URL
        val now = System.currentTimeMillis()
        val idRegex = Regex("/info/\\d+/(\\d+)\\.htm", RegexOption.IGNORE_CASE)
        val dateRegex = Regex("(20\\d{2})[-/.](\\d{1,2})[-/.](\\d{1,2})")
        val badImgRegex = Regex("(?:/tpl/|/template/|logo|icon|banner|nav|head|footer|bg|btn|arrow|close|share|weixin|qrcode)", RegexOption.IGNORE_CASE)
        var detailFetchCount = 0

        for (page in 1..maxPages) {
            val targetUrl = currentUrl ?: break
            val html = (httpGetText(targetUrl, timeoutMs = 8_000)
                ?: if (page == 1) httpGetText(XTU_FALLBACK_LIST_URL, timeoutMs = 8_000) else null)
                ?: break

            val doc = Jsoup.parse(html, targetUrl)
            val listEntries = mutableListOf<Triple<String, String, String>>() // url, rawTitle, pubDate
            for (li in doc.select("li")) {
                val a = li.selectFirst("a[href*=info/]") ?: continue
                val absUrl = a.absUrl("href").trim()
                if (absUrl.isEmpty() || !seenUrls.add(absUrl)) continue
                val rawTitle = (a.attr("title").ifBlank { a.text() }).replace(Regex("\\s+"), " ").trim()
                if (rawTitle.length < 4) continue
                val dm = dateRegex.find(li.text())
                val pubDate = if (dm != null) {
                    "${dm.groupValues[1]}-${dm.groupValues[2].padStart(2, '0')}-${dm.groupValues[3].padStart(2, '0')}"
                } else ""
                listEntries.add(Triple(absUrl, rawTitle, pubDate))
            }

            // 增量抓取详情页海报与正文：已完整缓存的旧讲座直接复用本地海报与时间，仅拉新发布的讲座详情
            for ((index, entry) in listEntries.withIndex()) {
                val (detailUrl, listTitle, pubDate) = entry
                val idMatch = idRegex.find(detailUrl)
                val id = if (idMatch != null) "xtu_law_${idMatch.groupValues[1]}" else "xtu_law_${detailUrl.hashCode().toUInt()}"
                val alreadyCached = id in cachedIdsWithPoster
                val shouldFetchDetail = (!alreadyCached || (page == 1 && index < 2)) && detailFetchCount < maxDetailFetches

                val detailHtml = if (shouldFetchDetail) {
                    detailFetchCount++
                    httpGetText(detailUrl, timeoutMs = 6_000)
                } else {
                    null
                }

                var bestRawTitle = listTitle
                val posters = mutableListOf<String>()
                var eventTime = ""
                var location = ""
                var meetingId = ""
                var isReview = listOf("成功举办", "顺利举行", "圆满结束", "通讯员").any { listTitle.contains(it) }

                if (detailHtml != null) {
                    val dDoc = Jsoup.parse(detailHtml, detailUrl)
                    val hTitle = dDoc.selectFirst("h1, .arti_title, title")?.text()
                        ?.replace(Regex("\\s+"), " ")
                        ?.removeSuffix("-法学学部")
                        ?.trim()
                        .orEmpty()
                    if (hTitle.length >= bestRawTitle.length) bestRawTitle = hTitle

                    val scope = dDoc.selectFirst(".v_news_content, #vsb_content, .wp_articlecontent") ?: dDoc.body()
                    for (img in scope.select("img")) {
                        val src = img.absUrl("orisrc").ifBlank { img.absUrl("src") }.trim()
                        if (src.isNotEmpty() && !src.startsWith("data:") && !src.endsWith(".svg", true) && !badImgRegex.containsMatchIn(src)) {
                            if (src !in posters) posters.add(src)
                        }
                    }

                    val bodyText = scope.text().replace("\u00a0", " ").trim()
                    val mMatch = Regex("(?:腾讯会议|会议号|会议\\s*ID)\\s*[:：#]?\\s*([\\d\\-\\s]{8,15})").find(bodyText)
                    if (mMatch != null) meetingId = mMatch.groupValues[1].replace(Regex("\\s+"), "")
                    val locMatch = Regex("(?:讲座地点|活动地点|会议地点|地点)\\s*[:：]\\s*([^\\n]{2,40})").find(bodyText)
                    if (locMatch != null) location = locMatch.groupValues[1].trim()
                    eventTime = extractDateTimeFromText(bodyText, pubDate)
                    isReview = listOf("成功举办", "顺利举行", "圆满结束", "通讯员").any { bestRawTitle.contains(it) || bodyText.contains(it) }
                }

                val (series, speaker, cleanTitle) = splitXtuTitle(bestRawTitle)
                collected.add(
                    CachedLectureEntity(
                        id = id,
                        title = cleanTitle,
                        rawTitle = bestRawTitle,
                        series = series,
                        speaker = speaker,
                        publishDate = pubDate,
                        eventTime = eventTime,
                        location = location,
                        meetingId = meetingId,
                        posterUrl = posters.firstOrNull().orEmpty(),
                        posterUrlsJson = JSONArray(posters).toString(),
                        sourceUrl = detailUrl,
                        isReview = isReview,
                        timeSource = if (eventTime.isNotEmpty()) "BODY_TEXT" else "UNKNOWN",
                        parseConfidence = if (eventTime.isNotEmpty()) "high" else "low",
                        syncedAt = now
                    )
                )
                if (shouldFetchDetail) Thread.sleep(60)
            }

            // 找博达倒序“下页”
            val nextLink = doc.select("a").firstOrNull { el ->
                val t = el.text().replace(Regex("\\s+"), "")
                t == "下页" || t == "下一页"
            }?.absUrl("href")?.takeIf { it.isNotBlank() && it != targetUrl }
            currentUrl = nextLink
        }

        return ParsedLecturesResult(
            updatedAt = LocalDate.now().toString(),
            items = collected,
            sourceLabel = "湘大官网直连"
        )
    }

    /**
     * 规范化 OpenAI 兼容 Chat Completions 端点：避免用户误填结尾已含 /chat/completions 导致重复拼接 404
     */
    fun resolveChatCompletionsEndpoint(rawBaseUrl: String): String {
        val clean = rawBaseUrl.trim().trimEnd('/')
        val withScheme = when {
            clean.isBlank() -> "https://open.bigmodel.cn/api/paas/v4"
            clean.startsWith("http://", true) || clean.startsWith("https://", true) -> clean
            else -> "https://$clean"
        }
        return if (withScheme.endsWith("/chat/completions", ignoreCase = true)) {
            withScheme
        } else {
            "$withScheme/chat/completions"
        }
    }

    /**
     * 将下载的海报大图按最大边 1600px 缩放压成 JPEG，避免 5MB+ 原图触发模型接口 413 拒收或 OOM
     */
    private fun compressPosterBytesForVision(rawBytes: ByteArray, posterUrl: String): Pair<String, ByteArray> {
        val compressed = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            val maxSide = 1600
            val longer = maxOf(bounds.outWidth, bounds.outHeight)
            if (longer <= maxSide && rawBytes.size <= 900_000) return@runCatching null
            var sample = 1
            while (longer / sample > maxSide * 2) sample *= 2
            val bmp = BitmapFactory.decodeByteArray(
                rawBytes,
                0,
                rawBytes.size,
                BitmapFactory.Options().apply { inSampleSize = sample }
            ) ?: return@runCatching null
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
            scaled.compress(Bitmap.CompressFormat.JPEG, 84, baos)
            scaled.recycle()
            baos.toByteArray()
        }.getOrNull()

        if (compressed != null && compressed.isNotEmpty()) {
            return "image/jpeg" to compressed
        }
        val mime = if (posterUrl.endsWith(".png", ignoreCase = true)) "image/png" else "image/jpeg"
        return mime to rawBytes
    }

    /**
     * 安全提取模型响应中的 JSON 对象：
     * 自动剥离思考模型可能输出的 <think>...</think> 推理段与 Markdown 代码块围栏，避免误截取正文前的花括号。
     */
    fun extractJsonObjectText(rawContent: String): String? {
        val withoutThink = rawContent.replace(Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE), "").trim()
        val fenced = Regex("```(?:json)?\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE).find(withoutThink)?.groupValues?.get(1)?.trim()
        val candidate = fenced?.takeIf { it.contains('{') && it.contains('}') } ?: withoutThink
        val s = candidate.indexOf('{')
        val e = candidate.lastIndexOf('}')
        if (s == -1 || e <= s) return null
        return candidate.substring(s, e + 1)
    }

    /**
     * 解析 OpenAI 兼容响应正文（兼容 HTTP 200 体内返回 {"error": ...} 的中转服务）
     */
    fun extractChatCompletionContent(respText: String): String {
        val root = runCatching { JSONObject(respText) }.getOrElse {
            throw IllegalStateException("接口返回了非 JSON 内容，请核对 Base URL 是否正确")
        }
        val errObj = root.optJSONObject("error")
        if (errObj != null) {
            val code = errObj.optString("code")
            val msg = errObj.optString("message").ifBlank { errObj.toString() }
            throw IllegalStateException("接口报错${if (code.isNotBlank()) "($code)" else ""}：$msg")
        }
        val msgObj = root.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
        val content = msgObj?.optString("content").orEmpty()
        if (content.isNotBlank()) return content
        return msgObj?.optString("reasoning_content").orEmpty()
    }
    /**
     * 使用用户 BYOK 视觉模型按需解析单张讲座海报的开讲时间与地点（先下载并压缩转 Base64 避免防盗链与超限）
     */
    fun parsePosterOnDeviceWithByok(
        posterUrl: String,
        publishDate: String,
        baseUrl: String,
        apiKey: String,
        visionModel: String
    ): PosterAiExtract {
        val cleanKey = SecureSettingsStore.sanitizeApiKey(apiKey)
        require(cleanKey.isNotBlank()) { "请先在「设置 → 搜索与 AI 密钥配置」填入 AI API Key" }
        require(visionModel.isNotBlank()) { "请先填写海报/截图识图模型（如智谱免费 glm-4v-flash）" }
        val rawBytes = httpGetBytes(posterUrl) ?: throw IllegalStateException("下载海报图片失败，请检查网络连接")
        val (mime, uploadBytes) = compressPosterBytesForVision(rawBytes, posterUrl)
        val b64 = Base64.encodeToString(uploadBytes, Base64.NO_WRAP)
        val dataUri = "data:$mime;base64,$b64"

        val prompt = """
            你是湘潭大学法学学部讲座海报识别助手。该预告发布日期为：${publishDate.ifBlank { "未知" }}。
            请精准提取开讲时间、地点和腾讯会议号，仅输出一个合法 JSON，不要附带任何解释：
            {"event_time":"YYYY-MM-DD HH:mm 或空串","location":"地点或空串","meeting_id":"纯数字会议号或空串"}
            若海报未写明请填空串，禁止编造。
        """.trimIndent()

        val contentArr = JSONArray().apply {
            put(JSONObject().put("type", "text").put("text", prompt))
            put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", dataUri)))
        }
        val body = JSONObject()
            .put("model", visionModel.trim())
            .put("temperature", 0.1)
            .put(
                "messages",
                JSONArray().put(
                    JSONObject().put("role", "user").put("content", contentArr)
                )
            )

        val endpoint = resolveChatCompletionsEndpoint(baseUrl)
        val respText = httpPostJson(endpoint, cleanKey, body.toString(), timeoutMs = 45_000)
        val content = extractChatCompletionContent(respText)
        val jsonStr = extractJsonObjectText(content)
            ?: throw IllegalStateException("模型未返回有效 JSON：${content.take(120)}")
        val obj = JSONObject(jsonStr)
        return PosterAiExtract(
            eventTime = obj.optClean("event_time"),
            location = obj.optClean("location"),
            meetingId = obj.optClean("meeting_id")
        )
    }

    internal fun splitXtuTitle(rawTitle: String): Triple<String, String, String> {
        val clean = rawTitle.replace(Regex("\\s+"), " ").removeSuffix("-法学学部").trim()
        var series = ""
        var rest = clean
        val bMatch = Regex("^【([^】]+)】\\s*((?:20\\d{2}\\s*年)?第?\\s*\\d+\\s*期)?\\s*(.*)$").find(rest)
        if (bMatch != null) {
            series = listOf(bMatch.groupValues[1].trim(), bMatch.groupValues[2].trim()).filter { it.isNotEmpty() }.joinToString(" ")
            rest = bMatch.groupValues[3].trim()
        } else {
            val sMatch = Regex("^((?:20\\d{2}年)?[^\\s：:]{3,24}(?:讲坛|论坛|巡讲|沙龙|讲座|大讲堂)(?:\\s*第?\\d+期)?)\\s+(.*)$").find(rest)
            if (sMatch != null) {
                series = sMatch.groupValues[1].trim()
                rest = sMatch.groupValues[2].trim()
            }
        }
        var speaker = ""
        var title = rest
        val colonIdx = rest.indexOfFirst { it == '：' || it == ':' }
        if (colonIdx in 1..26) {
            val sp = rest.substring(0, colonIdx).trim()
            val t = rest.substring(colonIdx + 1).trim()
            if (t.length >= 3 && !Regex("^(?:关于|通知|预告|邀请|讲座|学术)").containsMatchIn(sp)) {
                speaker = sp
                title = t
            }
        }
        return Triple(series, speaker, title.ifEmpty { clean })
    }

    private fun extractDateTimeFromText(text: String, publishDate: String): String {
        if (text.isBlank()) return ""
        val full = Regex("(20\\d{2})\\s*[年\\-/.]\\s*(\\d{1,2})\\s*[月\\-/.]\\s*(\\d{1,2})\\s*日?(?:[^0-9]{0,12}?(\\d{1,2})\\s*[:：]\\s*(\\d{2}))?")
            .find(text.take(800))
        if (full != null) {
            val date = "${full.groupValues[1]}-${full.groupValues[2].padStart(2, '0')}-${full.groupValues[3].padStart(2, '0')}"
            return if (full.groupValues[4].isNotEmpty()) {
                "$date ${full.groupValues[4].padStart(2, '0')}:${full.groupValues[5]}"
            } else date
        }
        val md = Regex("(?<!\\d)(\\d{1,2})\\s*月\\s*(\\d{1,2})\\s*日?(?:[^0-9]{0,12}?(\\d{1,2})\\s*[:：]\\s*(\\d{2}))?")
            .find(text.take(800))
        if (md != null && publishDate.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) {
            val pub = runCatching { LocalDate.parse(publishDate) }.getOrNull() ?: return ""
            val mo = md.groupValues[1].toIntOrNull() ?: return ""
            val d = md.groupValues[2].toIntOrNull() ?: return ""
            if (mo in 1..12 && d in 1..31) {
                var target = runCatching { LocalDate.of(pub.year, mo, d) }.getOrNull() ?: return ""
                if (pub.toEpochDay() - target.toEpochDay() > 180) {
                    target = target.plusYears(1)
                }
                return if (md.groupValues[3].isNotEmpty()) {
                    "$target ${md.groupValues[3].padStart(2, '0')}:${md.groupValues[4]}"
                } else target.toString()
            }
        }
        return ""
    }

    fun httpGetText(urlStr: String, timeoutMs: Int = 12_000): String? {
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", USER_AGENT)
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

    fun httpGetBytes(urlStr: String, timeoutMs: Int = 15_000): ByteArray? {
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Referer", URL(urlStr).protocol + "://" + URL(urlStr).host + "/")
            }
            try {
                if (conn.responseCode in 200..299) {
                    conn.inputStream.use { it.readBytes() }
                } else null
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    fun httpPostJson(
        endpoint: String,
        apiKey: String,
        jsonBody: String,
        timeoutMs: Int = 35_000,
        acceptHeader: String = "application/json"
    ): String {
        val cleanKey = SecureSettingsStore.sanitizeApiKey(apiKey)
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", acceptHeader)
            setRequestProperty("Accept-Encoding", "gzip")
            setRequestProperty("Authorization", "Bearer $cleanKey")
        }
        try {
            conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            val rawStream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            val isGzip = (conn.contentEncoding ?: "").contains("gzip", ignoreCase = true)
            val decodedStream = if (rawStream != null && isGzip) java.util.zip.GZIPInputStream(rawStream) else rawStream
            val text = decodedStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (conn.responseCode !in 200..299) {
                val hint = when (conn.responseCode) {
                    401 -> "密钥无效或已过期（HTTP 401），请核对是否完整复制且无多余字符"
                    403 -> "无权限访问（HTTP 403），请确认已在控制台开通该服务"
                    404 -> "接口地址有误（HTTP 404），请检查接口 URL"
                    429 -> "请求过于频繁或额度不足（HTTP 429），请稍后重试"
                    else -> "HTTP ${conn.responseCode}：${text.take(180)}"
                }
                throw IllegalStateException(hint)
            }
            return text
        } finally {
            conn.disconnect()
        }
    }
}
