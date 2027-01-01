package com.xtulaw.assistant.data.local

import org.json.JSONObject
import java.util.Base64

data class SharedApiConfig(
    val yuanbaoApiKey: String = "",
    val yuanbaoApiUrl: String = "",
    val byokApiKey: String = "",
    val byokBaseUrl: String = "",
    val byokTextModel: String = "",
    val byokVisionModel: String = "",
    val pkulawApiKey: String = ""
) {
    val hasYuanbao: Boolean get() = yuanbaoApiKey.isNotBlank()
    val hasByok: Boolean get() = byokApiKey.isNotBlank()
    val hasPkulaw: Boolean get() = pkulawApiKey.isNotBlank()

    fun summaryLabel(): String = buildList {
        if (hasYuanbao) add("元宝搜索")
        if (hasByok) add("AI 识图与解析")
        if (hasPkulaw) add("北大法宝论文")
    }.joinToString(" + ")
}

sealed class ClipboardKeyCandidate {
    data class ShareCode(val config: SharedApiConfig) : ClipboardKeyCandidate()
    data class ZhipuKey(val key: String) : ClipboardKeyCandidate()
    data class OpenAiStyleKey(val key: String) : ClipboardKeyCandidate()
    data class YuanbaoHexKey(val key: String) : ClipboardKeyCandidate()
}

/**
 * 同学/寝室一键配置口令编解码器 + 剪贴板 API Key 智能嗅探器：
 * - 支持将已配好的免费接口打成一条精简口令 `XTULAW_CFG_V1:...`，发给信任的室友或课题组同伴 1 秒导入；
 * - 用户从浏览器复制完智谱 / 硅基流动 / DeepSeek / 通义 / 元宝密钥切回 App 时，自动识别并提示一键填入测通。
 */
object ApiConfigShareCodec {

    const val PREFIX = "XTULAW_CFG_V1:"

    private val CODE_REGEX = Regex("XTULAW_CFG_V1:([A-Za-z0-9_-]{8,})")
    private val ZHIPU_KEY_REGEX = Regex("^[0-9a-fA-F]{24,48}\\.[A-Za-z0-9]{10,32}$")
    private val OPENAI_KEY_REGEX = Regex("^sk-[A-Za-z0-9._\\-]{16,160}$", RegexOption.IGNORE_CASE)
    private val HEX_KEY_REGEX = Regex("^[0-9a-fA-F]{28,64}$")

    fun encodeRawCode(settings: AppSettings): String {
        val yk = SecureSettingsStore.sanitizeApiKey(settings.yuanbaoApiKey)
        val ak = SecureSettingsStore.sanitizeApiKey(settings.byokApiKey)
        val pk = SecureSettingsStore.sanitizeApiKey(settings.pkulawApiKey)
        require(yk.isNotBlank() || ak.isNotBlank() || pk.isNotBlank()) { "请至少先配置一个密钥后再导出分享口令" }

        val obj = JSONObject()
        if (yk.isNotBlank()) {
            obj.put("yk", yk)
            if (settings.yuanbaoApiUrl.isNotBlank()) obj.put("yu", settings.yuanbaoApiUrl.trim())
        }
        if (ak.isNotBlank()) {
            obj.put("ak", ak)
            if (settings.byokBaseUrl.isNotBlank()) obj.put("au", settings.byokBaseUrl.trim())
            if (settings.byokTextModel.isNotBlank()) obj.put("tm", settings.byokTextModel.trim())
            obj.put("vm", settings.byokVisionModel.trim())
        }
        if (pk.isNotBlank()) {
            obj.put("pk", pk)
        }
        val encoded = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(obj.toString().toByteArray(Charsets.UTF_8))
        return "$PREFIX$encoded"
    }

    fun encodeShareMessage(settings: AppSettings): String {
        val code = encodeRawCode(settings)
        return buildString {
            appendLine("【湘大法学助手·一键配置口令】")
            appendLine("复制本条消息后，打开「湘大法学助手 → 左上角设置 → 搜索与 AI 密钥配置」即可一键导入：")
            append(code)
        }
    }

    fun decode(raw: String): SharedApiConfig? {
        val match = CODE_REGEX.find(raw) ?: return null
        val payload = match.groupValues[1]
        return runCatching {
            val jsonStr = String(Base64.getUrlDecoder().decode(payload), Charsets.UTF_8)
            val obj = JSONObject(jsonStr)
            val yk = SecureSettingsStore.sanitizeApiKey(obj.optString("yk", ""))
            val ak = SecureSettingsStore.sanitizeApiKey(obj.optString("ak", ""))
            val pk = SecureSettingsStore.sanitizeApiKey(obj.optString("pk", ""))
            if (yk.isBlank() && ak.isBlank() && pk.isBlank()) return null
            SharedApiConfig(
                yuanbaoApiKey = yk,
                yuanbaoApiUrl = obj.optString("yu", "").trim(),
                byokApiKey = ak,
                byokBaseUrl = obj.optString("au", "").trim(),
                byokTextModel = obj.optString("tm", "").trim(),
                byokVisionModel = obj.optString("vm", "").trim(),
                pkulawApiKey = pk
            )
        }.getOrNull()
    }

    /**
     * 静默嗅探剪贴板中是否包含刚复制的密钥或分享口令；若与本机已保存密钥完全一致则返回 null 避免反复打扰。
     */
    fun detectClipboardCandidate(
        rawClipboard: String,
        currentSettings: AppSettings
    ): ClipboardKeyCandidate? {
        val trimmed = rawClipboard.trim()
        if (trimmed.length < 16) return null

        // 1. 优先识别同学分享的配置口令（即使包在微信整段聊天文字中）
        decode(trimmed)?.let { cfg ->
            val yuanbaoNew = cfg.hasYuanbao && cfg.yuanbaoApiKey != currentSettings.yuanbaoApiKey
            val byokNew = cfg.hasByok && cfg.byokApiKey != currentSettings.byokApiKey
            val pkulawNew = cfg.hasPkulaw && cfg.pkulawApiKey != currentSettings.pkulawApiKey
            if (yuanbaoNew || byokNew || pkulawNew) {
                return ClipboardKeyCandidate.ShareCode(cfg)
            }
            return null
        }

        // 2. 排除长段落、网页链接或明显中文句子
        if (trimmed.length > 220 || trimmed.contains('\n') || trimmed.contains("http://") || trimmed.contains("https://")) {
            return null
        }
        val clean = SecureSettingsStore.sanitizeApiKey(trimmed)
        if (clean.length < 20) return null

        return when {
            ZHIPU_KEY_REGEX.matches(clean) -> {
                if (clean == currentSettings.byokApiKey) null else ClipboardKeyCandidate.ZhipuKey(clean)
            }
            OPENAI_KEY_REGEX.matches(clean) -> {
                if (clean == currentSettings.byokApiKey || clean == currentSettings.yuanbaoApiKey) null
                else ClipboardKeyCandidate.OpenAiStyleKey(clean)
            }
            HEX_KEY_REGEX.matches(clean) -> {
                if (clean == currentSettings.yuanbaoApiKey) null else ClipboardKeyCandidate.YuanbaoHexKey(clean)
            }
            else -> null
        }
    }
}
