package com.xtulaw.assistant.data.remote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import androidx.exifinterface.media.ExifInterface
import com.xtulaw.assistant.data.local.AppSettings
import com.xtulaw.assistant.data.local.SecureSettingsStore
import com.xtulaw.assistant.domain.CfpAudienceFilter
import com.xtulaw.assistant.domain.LawDisciplineClassifier
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.io.ByteArrayOutputStream
import java.time.LocalDate

data class ParsedCfpDraft(
    val title: String = "",
    val category: String = "会议",
    val organizer: String = "",
    val disciplineTags: String = "法学综合",
    val deadline: String = "",
    val email: String = "",
    val requirements: String = "",
    val sourceUrl: String = "",
    val parseMethodNote: String = "",
    val targetAudience: String = ""
)

data class JudgedCfpResult(
    val eligible: Boolean,
    val draft: ParsedCfpDraft,
    val rejectReason: String = ""
)

/**
 * 微信征文/网页链接/纯文本/征文长图三通道智能解析器：
 * - 通道 1：复制的链接（尝试抓取标题与正文，遇微信风控自动提示粘贴正文或选截图）；
 * - 通道 2：直接粘贴的征文正文（支持离线正则即时提取 + BYOK 文本大模型精准增强）；
 * - 通道 3：征文截图/相册分享图片（压缩转 Base64 调 BYOK 多模态视觉模型提取）。
 */
object WechatCfpParser {

    private val URL_REGEX = Regex("https?://[^\\s\"'<>，。；！？、）】》”’]+")
    private val EMAIL_REGEX = Regex("[a-zA-Z0-9._%+\\-]+@[a-zA-Z0-9.\\-]+\\.[a-zA-Z]{2,}")

    internal fun extractFirstUrl(text: String): String {
        val raw = URL_REGEX.find(text)?.value.orEmpty()
        return raw.trimEnd(')', ']', '}', ',', '.', ';', '!', '?', '\'', '"')
    }

    private val DISCIPLINE_KEYWORDS = mapOf(
        "民商法" to listOf("民法", "商法", "民商", "合同", "侵权", "公司法", "破产", "婚姻家庭", "物权", "担保"),
        "刑法" to listOf("刑法", "犯罪", "刑事", "量刑", "认罪认罚", "国家安全"),
        "诉讼法" to listOf("诉讼", "仲裁", "证据", "执行", "调解", "司法制度", "检察", "枫桥"),
        "宪法行政法" to listOf("宪法", "行政法", "行政诉讼", "政府", "国家治理", "监察", "人权"),
        "数字法" to listOf("人工智能", "AI", "数据", "数字法", "算法", "网络法", "大模型", "平台", "隐私", "个人信息"),
        "经济法" to listOf("经济法", "反垄断", "金融", "财税", "营商环境", "竞争法", "消费者"),
        "知识产权" to listOf("知识产权", "版权", "著作权", "专利", "商标"),
        "国际法" to listOf("国际法", "涉外法治", "跨境", "海商", "WTO", "国际商事"),
        "法理法史" to listOf("法理", "法史", "法律文化", "法哲学", "习近平法治思想", "自主法学知识体系")
    )

    fun looksLikeCfpClipboard(text: String): Boolean {
        val clean = text.trim()
        if (clean.length < 10) return false
        if (clean.contains("mp.weixin.qq.com")) return true
        val keywords = listOf("征文", "征稿", "截稿", "投稿邮箱", "选题指南", "论文大赛", "学术年会", "法学")
        return keywords.count { clean.contains(it) } >= 2
    }

    /**
     * 解析文本或链接输入（先尝试抓网页 -> 若配了 BYOK Key 调大模型 -> 始终有离线正则兜底）
     */
    fun parseTextOrUrl(rawInput: String, settings: AppSettings): ParsedCfpDraft {
        val trimmed = rawInput.trim()
        val foundUrl = extractFirstUrl(trimmed)
        var fetchedTitle = ""
        var fetchedBody = ""
        var fetchHint = ""

        if (foundUrl.isNotEmpty() && trimmed.length < 280) {
            val html = JsonSyncClient.httpGetText(foundUrl, timeoutMs = 12_000)
            if (html != null) {
                val doc = Jsoup.parse(html, foundUrl)
                val rawTitle = doc.selectFirst("#activity-name, meta[property=og:title], h1, title")
                    ?.let { if (it.tagName() == "meta") it.attr("content") else it.text() }
                    ?.trim()
                    .orEmpty()
                val contentNode = doc.selectFirst("#js_content, .v_news_content, article, main") ?: doc.body()
                contentNode.select("script, style, nav, footer").remove()
                val rawBody = contentNode.text().replace(Regex("\\s+"), " ").trim().take(3600)

                val blockedByWechat = rawBody.contains("环境异常") ||
                    rawBody.contains("完成验证") ||
                    rawTitle.contains("微信公众平台") ||
                    rawBody.length < 40
                if (blockedByWechat) {
                    // 微信触发风控页时丢弃无效的“环境异常”文本，保留用户原本复制的标题/文字
                    fetchHint = "微信网页触发安全验证，建议长按复制征文正文粘贴，或直接传征文截图识别"
                } else {
                    fetchedTitle = rawTitle
                    fetchedBody = rawBody
                }
            } else {
                fetchHint = "网页直连超时，已基于现有文本解析；可粘贴征文正文或截图补充"
            }
        }

        val combinedText = buildString {
            if (fetchedTitle.isNotBlank()) appendLine("标题：$fetchedTitle")
            if (fetchedBody.isNotBlank()) appendLine("正文：$fetchedBody")
            if (fetchedBody.isBlank()) appendLine(trimmed)
        }.trim()

        val offlineDraft = parseOfflineRegex(combinedText, foundUrl, fetchedTitle)

        if (settings.byokApiKey.isNotBlank() && combinedText.length >= 16) {
            val aiDraft = runCatching {
                parseWithByokTextModel(combinedText, foundUrl, settings)
            }.getOrNull()
            if (aiDraft != null && aiDraft.title.isNotBlank()) {
                return aiDraft.copy(
                    sourceUrl = aiDraft.sourceUrl.ifBlank { foundUrl },
                    parseMethodNote = if (fetchHint.isNotBlank()) "AI 已解析（$fetchHint）" else "已由 BYOK 大模型精准解析"
                )
            }
        }

        val note = when {
            fetchHint.isNotBlank() -> fetchHint
            settings.byokApiKey.isBlank() -> "离线规则已初抽（在设置填入 BYOK Key 可启用 AI 深度解析）"
            else -> "AI 响应超时，已自动降级为离线规则提取"
        }
        return offlineDraft.copy(parseMethodNote = note)
    }

    /**
     * 供元宝搜索批量结果按需调用的纯文本 AI 六维准入裁判（湘大在读法学硕士专属，自动剔除校内限投/律协专场/新闻回顾）
     */
    fun judgeYuanbaoCfpWithByok(
        combinedText: String,
        sourceUrl: String,
        settings: AppSettings
    ): JudgedCfpResult {
        val cleanKey = SecureSettingsStore.sanitizeApiKey(settings.byokApiKey)
        val prompt = """
            你是严格的法学学术征文准入裁判（唯一服务对象：中国湖南【湘潭大学】在读法学硕士研究生）。
            请阅读原文并核查 5 项条件，任一不符则输出 valid=false：
            1. 正在公开征集学术论文（已召开会议新闻、获奖通报、期刊目录、SEO问答页一律 false）；
            2. 主办方位于中国大陆、中国香港或中国澳门（台湾及海外高校即使被国内转发也一律 false）；
            3. 纯法学学科（排除管理/经济/历史/哲学/泛人文社科）；
            4. 开放范围包含湘潭大学学生（排除“仅限本校/全校学生”的外校校内征文、外校转发通道）；
            5. 硕士研究生可投稿（排除地方律协面向执业律师、仅限博士/高级职称/本科生；正文未写明限制则保留且 target_audience 填 "待确认"）。
            仅输出一个合法 JSON 对象，字段填真实提取内容（严禁原样抄写提示词）：
            {"valid":true,"reject_reason":"","title":"","category":"会议|期刊|比赛","organizer":"","discipline_tags":[],"deadline":"YYYY-MM-DD 或空串","email":"","requirements":"简述字数/引注/参与对象要求","target_audience":"研究生可投|在校学生|不限对象|待确认"}
            学科标签 discipline_tags 必须根据原文从 [宪法行政法, 民商法, 刑法, 诉讼法, 数字法, 经济法, 知识产权, 国际法, 环境资源法, 社会法, 法理法史, 法学综合] 中如实选 1~3 个（无法细分填["法学综合"]，严禁一律填民商法！）。
            原文：
            ${combinedText.take(3500)}
        """.trimIndent()

        val reqBody = JSONObject()
            .put("model", settings.byokTextModel)
            .put("temperature", 0.1)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))

        val resp = JsonSyncClient.httpPostJson(
            endpoint = JsonSyncClient.resolveChatCompletionsEndpoint(settings.byokBaseUrl),
            apiKey = cleanKey,
            jsonBody = reqBody.toString(),
            timeoutMs = 25_000
        )
        val content = JsonSyncClient.extractChatCompletionContent(resp)
        val jsonStr = JsonSyncClient.extractJsonObjectText(content)
            ?: throw IllegalStateException("模型未返回有效 JSON")
        val obj = JSONObject(jsonStr)
        val valid = obj.optBoolean("valid", true)
        if (!valid) {
            return JudgedCfpResult(
                eligible = false,
                draft = ParsedCfpDraft(sourceUrl = sourceUrl),
                rejectReason = obj.optString("reject_reason", "AI 判定不符合湘大法学硕士投稿条件")
            )
        }
        val draft = parseAiResponseJson(resp, sourceUrl = sourceUrl, methodNote = "已由 BYOK 大模型精审", fullSourceText = combinedText)
        return JudgedCfpResult(eligible = true, draft = draft)
    }

    /**
     * 供元宝搜索批量结果按需调用的纯文本 AI 提取（不重复发网页抓取请求）
     */
    fun parseTextDirectlyWithByok(
        combinedText: String,
        sourceUrl: String,
        settings: AppSettings
    ): ParsedCfpDraft = parseWithByokTextModel(combinedText, sourceUrl, settings)

    /**
     * 智能解析征文截图/长图（零配置可用！）：
     * 1. 若用户配了 AI 视觉模型，优先调用 AI 视觉精准识别；失败自动无缝降级到本地离线中文 OCR；
     * 2. 若未配 AI 或仅配纯文本模型（如 DeepSeek），直接用端侧免费离线中文 OCR 抽字，再走规则（或文本模型）结构化填表！
     */
    suspend fun parseImageSmart(context: Context, imageUri: Uri, settings: AppSettings): ParsedCfpDraft {
        val cleanKey = SecureSettingsStore.sanitizeApiKey(settings.byokApiKey)
        val hasVisionAi = cleanKey.isNotBlank() && settings.byokVisionModel.isNotBlank()
        var aiFailureHint = ""

        if (hasVisionAi) {
            val aiResult = runCatching { parseImageWithByok(context, imageUri, settings) }
            val draft = aiResult.getOrNull()
            if (draft != null && draft.title.isNotBlank()) {
                return draft
            }
            aiFailureHint = aiResult.exceptionOrNull()?.message?.take(40).orEmpty()
        }

        // 零配置端侧免费离线中文 OCR（无需任何 API Key、无需联网）
        val ocrText = OnDeviceOcrEngine.recognizeFromUri(context, imageUri)
        if (ocrText.length < 6) {
            throw IllegalStateException(
                if (aiFailureHint.isNotBlank()) "AI 识图失败（$aiFailureHint），且图片中未识别出清晰中文文字"
                else "未从图片中识别出清晰文字，请换一张更清晰的征文截图"
            )
        }

        // 若用户配了纯文本 AI（例如 DeepSeek），把离线 OCR 抽出的文字交给文本模型高精度整理
        if (cleanKey.isNotBlank() && settings.byokTextModel.isNotBlank()) {
            val textAiDraft = runCatching {
                parseWithByokTextModel(ocrText, "", settings)
            }.getOrNull()
            if (textAiDraft != null && textAiDraft.title.isNotBlank()) {
                return textAiDraft.copy(
                    parseMethodNote = "✓ 本地离线识字 + ${settings.byokTextModel} 整理完成"
                )
            }
        }

        val offlineDraft = parseOfflineRegex(ocrText)
        val methodNote = if (aiFailureHint.isNotBlank()) {
            "AI 接口暂不可用，已自动切换为本地离线识图提取（免 Key 免费）"
        } else {
            "✓ 本地离线中文识图已提取完成（免配置免费，请核对标题与截稿日）"
        }
        return offlineDraft.copy(parseMethodNote = methodNote)
    }

    /**
     * 解析征文截图/长图（BYOK 视觉模型通道）
     */
    fun parseImageWithByok(context: Context, imageUri: Uri, settings: AppSettings): ParsedCfpDraft {
        val cleanKey = SecureSettingsStore.sanitizeApiKey(settings.byokApiKey)
        require(cleanKey.isNotBlank()) {
            "截图识图需要先在「设置 → 搜索与 AI 密钥配置」填入免费 AI Key（推荐智谱 glm-4v-flash）"
        }
        require(settings.byokVisionModel.isNotBlank()) {
            "当前未填写视觉识图模型（若选 DeepSeek 请切换为支持识图的智谱免费 glm-4v-flash 或硅基流动）"
        }
        val b64 = encodeImageUriToBase64(context, imageUri, maxSide = 1400)
            ?: throw IllegalStateException("无法读取所选截图")
        val dataUri = "data:image/jpeg;base64,$b64"

        val prompt = """
            你是法学征文截图识别助手。请从图片中提取会议/期刊/比赛征文的关键信息。
            仅输出一个合法 JSON 对象，不要包含额外解释：
            {"title":"","category":"会议|期刊|比赛","organizer":"","discipline_tags":[],"deadline":"YYYY-MM-DD 或空串","email":"","requirements":"100字以内字数/体例/命名要求","target_audience":"研究生可投|在校学生|不限对象|待确认"}
            学科标签 discipline_tags 必须根据图片实际主题从 [宪法行政法, 民商法, 刑法, 诉讼法, 数字法, 经济法, 知识产权, 国际法, 环境资源法, 社会法, 法理法史, 法学综合] 中选 1~3 个（如行政法学会选["宪法行政法"]，无法细分填["法学综合"]，严禁默认填民商法！）。
            规则：未写明截稿日期必须填空串，禁止编造！未写明身份限制时 target_audience 填 "待确认"。
        """.trimIndent()

        val contentArr = JSONArray().apply {
            put(JSONObject().put("type", "text").put("text", prompt))
            put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", dataUri)))
        }
        val reqBody = JSONObject()
            .put("model", settings.byokVisionModel.trim())
            .put("temperature", 0.1)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", contentArr)))

        val resp = JsonSyncClient.httpPostJson(
            endpoint = JsonSyncClient.resolveChatCompletionsEndpoint(settings.byokBaseUrl),
            apiKey = cleanKey,
            jsonBody = reqBody.toString(),
            timeoutMs = 45_000
        )
        return parseAiResponseJson(resp, sourceUrl = "", methodNote = "✓ 已由 ${settings.byokVisionModel} 从截图识别完成")
    }

    // 32x32 合法纯白 PNG Base64（满足 Qwen-VL >=28px 与智谱 glm-4v-flash 等所有视觉模型的最小尺寸要求）
    private const val TINY_PROBE_PNG_DATA_URI =
        "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAACAAAAAgCAIAAAD8GO2jAAAAN0lEQVR4nO3RwQ0AMAjDwJT9d05HMB9+vgGCZF7bXJrT9XhgwR8gEyETIRMhEyETIRMhEyEThXzH8QM9OMM6fAAAAABJRU5ErkJggg=="

    /**
     * 同时实测「文本解析模型」与「海报/截图识图模型」双通道，避免文本通过但识图模型填错导致实战失败！
     */
    fun testByokConnection(settings: AppSettings): String {
        val cleanKey = SecureSettingsStore.sanitizeApiKey(settings.byokApiKey)
        require(cleanKey.isNotBlank()) { "请先填写 AI API Key" }
        val endpoint = JsonSyncClient.resolveChatCompletionsEndpoint(settings.byokBaseUrl)

        // 1) 测文本模型
        val textBody = JSONObject()
            .put("model", settings.byokTextModel.trim())
            .put("max_tokens", 16)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "只回复 OK")))
        val textResp = JsonSyncClient.httpPostJson(
            endpoint = endpoint,
            apiKey = cleanKey,
            jsonBody = textBody.toString(),
            timeoutMs = 20_000
        )
        JsonSyncClient.extractChatCompletionContent(textResp)

        // 2) 若配置了视觉模型，继续实测视觉识图通道
        val visionModel = settings.byokVisionModel.trim()
        if (visionModel.isBlank()) {
            return "文本模型（${settings.byokTextModel}）连通成功！当前未配置识图模型（如需识图推荐切回「智谱免费」）"
        }

        val visionResult = runCatching {
            val contentArr = JSONArray().apply {
                put(JSONObject().put("type", "text").put("text", "回复 OK"))
                put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", TINY_PROBE_PNG_DATA_URI)))
            }
            val visionBody = JSONObject()
                .put("model", visionModel)
                .put("max_tokens", 16)
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", contentArr)))
            val visionResp = JsonSyncClient.httpPostJson(
                endpoint = endpoint,
                apiKey = cleanKey,
                jsonBody = visionBody.toString(),
                timeoutMs = 25_000
            )
            JsonSyncClient.extractChatCompletionContent(visionResp)
        }

        return if (visionResult.isSuccess) {
            "全部连通成功！文本（${settings.byokTextModel}）✓ · 识图（$visionModel）✓"
        } else {
            val reason = visionResult.exceptionOrNull()?.message?.take(80) ?: "不支持图片输入"
            throw IllegalStateException("文本模型连通 ✓，但识图模型（$visionModel）失败：$reason")
        }
    }

    /**
     * 离线纯正则抽取（零网络、零 Key 也能即时工作）
     */
    fun parseOfflineRegex(text: String, sourceUrl: String = "", preferredTitle: String = ""): ParsedCfpDraft {
        val clean = text
            .replace(Regex("\\*{1,3}|__|#{1,6}\\s*"), "")
            .replace(Regex("[\\r\\n]+"), "\n")
            .trim()
        val candidateLines = clean.lineSequence()
            .map { CfpAudienceFilter.sanitizeDisplayText(it.trim().removePrefix("标题：")) }
            .filter { line ->
                line.length >= 6 &&
                    !line.startsWith("http", ignoreCase = true) &&
                    // 跳过微信长图顶部的手机状态栏时间、运营商与纯日期行
                    !Regex("^\\d{1,2}:\\d{2}\\b").containsMatchIn(line) &&
                    !Regex("^(?:20\\d{2}[年\\-/.]\\d{1,2}[月\\-/.]\\d{1,2}|\\d{1,2}月\\d{1,2}日)\\s*(?:\\d{1,2}:\\d{2})?$").matches(line) &&
                    !Regex("^(?:微信|公众号|原创|点击蓝字关注|阅读原文|在看|赞|分享|收藏)").containsMatchIn(line)
            }
            .toList()
        val cfpTitleHintRe = Regex("(?:征文|征稿|约稿|启事|通知|公告|大赛|论坛|年会|研讨会|选题指南)")
        val bestTitleLine = candidateLines.firstOrNull { it.length in 8..72 && cfpTitleHintRe.containsMatchIn(it) }
            ?: candidateLines.firstOrNull { it.length >= 8 }
            ?: candidateLines.firstOrNull()
            ?: ""
        val title = CfpAudienceFilter.sanitizeDisplayText(preferredTitle.ifBlank { bestTitleLine }).take(80)

        val category = when {
            Regex("(?:期刊|学报|编辑部|法学评论|选题指南|常年征稿)").containsMatchIn(clean) -> "期刊"
            Regex("(?:大赛|比赛|竞赛|杯|征文活动|研究生论坛)").containsMatchIn(clean) -> "比赛"
            else -> "会议"
        }

        val deadline = extractDeadlineIso(clean)
        val email = EMAIL_REGEX.find(clean)?.value.orEmpty()
        val orgMatch = Regex("(?:主办单位|主办方|主办|承办单位|指导单位)\\s*[:：]\\s*([^\\n。；;]{2,40})").find(clean)
        val organizer = CfpAudienceFilter.sanitizeDisplayText(orgMatch?.groupValues?.get(1)).take(40)

        val reqMatch = CfpAudienceFilter.sanitizeRequirements(
            Regex("(?:字数|体例|引注|邮件主题|命名|投稿要求)[^\\n。]{0,90}").find(clean)?.value.orEmpty()
        )
        val finalReq = reqMatch.ifBlank { CfpAudienceFilter.sanitizeDisplayText(clean.replace(URL_REGEX, "")).take(120) }
        val disciplineTags = LawDisciplineClassifier.classifyAsCsv(
            title = title,
            organizer = organizer,
            requirements = finalReq,
            fullText = clean
        )

        return ParsedCfpDraft(
            title = title,
            category = category,
            organizer = organizer,
            disciplineTags = disciplineTags,
            deadline = deadline,
            email = email,
            requirements = finalReq,
            sourceUrl = sourceUrl,
            targetAudience = CfpAudienceFilter.inferLabelForManual(title = title, organizer = organizer, text = clean)
        )
    }

    internal fun extractDeadlineIso(text: String, today: LocalDate = LocalDate.now()): String {
        fun validIso(y: Int, m: Int, d: Int): String? =
            runCatching { LocalDate.of(y, m, d).toString() }.getOrNull()

        val labeled = Regex("(?:截稿|截止|投稿截止|征文截止|截止日期|截稿时间)[^0-9]{0,14}(20\\d{2})\\s*[年\\-/.]\\s*(\\d{1,2})\\s*[月\\-/.]\\s*(\\d{1,2})")
            .find(text)
        if (labeled != null) {
            val y = labeled.groupValues[1].toIntOrNull() ?: 0
            val m = labeled.groupValues[2].toIntOrNull() ?: 0
            val d = labeled.groupValues[3].toIntOrNull() ?: 0
            validIso(y, m, d)?.let { return it }
        }

        // 支持不写年份的常见中文截稿表达（如“截稿日期：5月30日”），按当前日期自动跨年补全
        val labeledMd = Regex("(?:截稿|截止|投稿截止|征文截止|截止日期|截稿时间)[^0-9]{0,14}(\\d{1,2})\\s*月\\s*(\\d{1,2})\\s*日?")
            .find(text)
        if (labeledMd != null) {
            val m = labeledMd.groupValues[1].toIntOrNull() ?: 0
            val d = labeledMd.groupValues[2].toIntOrNull() ?: 0
            var candidate = runCatching { LocalDate.of(today.year, m, d) }.getOrNull()
            if (candidate != null) {
                if (candidate.isBefore(today.minusDays(180))) {
                    candidate = runCatching { LocalDate.of(today.year + 1, m, d) }.getOrNull()
                }
                if (candidate != null) return candidate.toString()
            }
        }

        val anyDate = Regex("(202[5-9]|203\\d)\\s*[年\\-/.]\\s*(\\d{1,2})\\s*[月\\-/.]\\s*(\\d{1,2})\\s*日?(?:前|止|截稿)?")
            .findAll(text)
            .lastOrNull()
        if (anyDate != null) {
            val y = anyDate.groupValues[1].toIntOrNull() ?: 0
            val m = anyDate.groupValues[2].toIntOrNull() ?: 0
            val d = anyDate.groupValues[3].toIntOrNull() ?: 0
            validIso(y, m, d)?.let { return it }
        }
        return ""
    }

    private fun parseWithByokTextModel(
        combinedText: String,
        sourceUrl: String,
        settings: AppSettings
    ): ParsedCfpDraft {
        val prompt = """
            请从下面法学征文通知中抽取结构化信息，仅输出一个合法 JSON 对象：
            {"title":"","category":"会议|期刊|比赛","organizer":"","discipline_tags":[],"deadline":"YYYY-MM-DD 或空串","email":"","requirements":"100字以内字数/引注/邮件命名要求","target_audience":"研究生可投|在校学生|不限对象|待确认"}
            学科标签 discipline_tags 必须根据原文从 [宪法行政法, 民商法, 刑法, 诉讼法, 数字法, 经济法, 知识产权, 国际法, 环境资源法, 社会法, 法理法史, 法学综合] 中如实选 1~3 个（无法细分填["法学综合"]，严禁一律填民商法！）。
            规则：未写明截稿日期必须填空串，严禁猜测！未写明身份限制时 target_audience 填 "待确认"。
            原文：
            ${combinedText.take(3500)}
        """.trimIndent()

        val reqBody = JSONObject()
            .put("model", settings.byokTextModel)
            .put("temperature", 0.1)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))

        val resp = JsonSyncClient.httpPostJson(
            endpoint = JsonSyncClient.resolveChatCompletionsEndpoint(settings.byokBaseUrl),
            apiKey = settings.byokApiKey,
            jsonBody = reqBody.toString(),
            timeoutMs = 30_000
        )
        return parseAiResponseJson(resp, sourceUrl = sourceUrl, methodNote = "已由 BYOK 大模型解析", fullSourceText = combinedText)
    }

    private fun parseAiResponseJson(
        respText: String,
        sourceUrl: String,
        methodNote: String,
        fullSourceText: String = ""
    ): ParsedCfpDraft {
        val content = JsonSyncClient.extractChatCompletionContent(respText)
        val jsonStr = JsonSyncClient.extractJsonObjectText(content)
            ?: throw IllegalStateException("模型未返回有效 JSON：${content.take(100)}")
        val obj = JSONObject(jsonStr)

        fun opt(k: String) = obj.optString(k, "").takeIf { it.isNotEmpty() && it != "null" }.orEmpty().trim()
        val cat = opt("category").let { if (it in listOf("会议", "期刊", "比赛")) it else "会议" }
        val tagsArr = obj.optJSONArray("discipline_tags")
        val rawLlmTags = buildList {
            if (tagsArr != null) {
                for (i in 0 until tagsArr.length()) {
                    val t = tagsArr.optString(i).trim()
                    if (t.isNotEmpty() && t != "null") add(t)
                }
            }
        }
        val rawDl = opt("deadline")
        val dl = if (rawDl.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) rawDl else ""

        val cleanTitle = CfpAudienceFilter.sanitizeDisplayText(opt("title"))
        val cleanOrg = CfpAudienceFilter.sanitizeDisplayText(opt("organizer"))
        val cleanReq = CfpAudienceFilter.sanitizeRequirements(opt("requirements"))
        val verifiedTags = LawDisciplineClassifier.classify(
            title = cleanTitle,
            organizer = cleanOrg,
            requirements = cleanReq,
            fullText = fullSourceText,
            candidateTags = rawLlmTags
        ).joinToString(",")
        return ParsedCfpDraft(
            title = cleanTitle,
            category = cat,
            organizer = cleanOrg,
            disciplineTags = verifiedTags,
            deadline = dl,
            email = CfpAudienceFilter.sanitizeEmail(opt("email")),
            requirements = cleanReq,
            sourceUrl = sourceUrl,
            parseMethodNote = methodNote,
            targetAudience = CfpAudienceFilter.inferLabelForManual(
                title = cleanTitle,
                organizer = cleanOrg,
                text = cleanReq,
                llmAudience = opt("target_audience")
            )
        )
    }

    private fun encodeImageUriToBase64(context: Context, uri: Uri, maxSide: Int): String? {
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        val longer = maxOf(bounds.outWidth, bounds.outHeight)
        while (longer / sample > maxSide * 2) sample *= 2
        var bmp = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
        }
        if (!matrix.isIdentity) {
            val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
            if (rotated != bmp) bmp.recycle()
            bmp = rotated
        }

        val scale = maxSide.toFloat() / maxOf(bmp.width, bmp.height)
        val finalBmp = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                bmp,
                (bmp.width * scale).toInt().coerceAtLeast(1),
                (bmp.height * scale).toInt().coerceAtLeast(1),
                true
            ).also { if (it != bmp) bmp.recycle() }
        } else bmp
        val baos = ByteArrayOutputStream()
        finalBmp.compress(Bitmap.CompressFormat.JPEG, 82, baos)
        finalBmp.recycle()
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }
}
