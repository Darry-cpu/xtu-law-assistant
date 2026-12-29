package com.xtulaw.assistant.data.remote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.xtulaw.assistant.data.local.CachedCfpEntity
import com.xtulaw.assistant.data.local.CachedLectureEntity
import com.xtulaw.assistant.data.local.SecureSettingsStore
import com.xtulaw.assistant.domain.CfpAudienceFilter
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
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
            val explicitAudience = o.optClean("target_audience")
            val eval = CfpAudienceFilter.evaluate(
                title = title,
                organizer = organizer,
                requirements = requirements,
                sourceUrl = sourceUrl,
                deadline = deadline,
                llmAudience = explicitAudience
            )
            if (!eval.eligible) continue

            list.add(
                CachedCfpEntity(
                    id = id,
                    title = title,
                    category = o.optClean("category").ifEmpty { "会议" },
                    organizer = organizer,
                    disciplineTags = tags,
                    deadline = deadline,
                    email = o.optClean("email"),
                    requirements = requirements,
                    sourceUrl = sourceUrl,
                    publishDate = o.optClean("publish_date"),
                    isManualWechat = false,
                    syncedAt = now,
                    targetAudience = eval.targetAudience
                )
            )
        }
        return ParsedCfpsResult(updatedAt = updatedAt, items = list, sourceLabel = sourceLabel)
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
