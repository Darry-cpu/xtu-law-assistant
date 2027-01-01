package com.xtulaw.assistant.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.xtulaw.assistant.BuildConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "xtu_law_settings")

data class AppSettings(
    val byokBaseUrl: String = "https://open.bigmodel.cn/api/paas/v4",
    val byokApiKey: String = "",
    val byokTextModel: String = "glm-4-flash-250414",
    val byokVisionModel: String = "glm-4v-flash",
    val yuanbaoApiUrl: String = "https://api.wsa.cloud.tencent.com/SearchPro",
    val yuanbaoApiKey: String = "",
    val pkulawApiKey: String = "",
    val themeAccent: String = "CLASSIC_BLUE",
    val dockIconOnly: Boolean = false,
    val onboardingCompleted: Boolean = false,
    val skippedUpdateVersion: String = "",
    val dataRepoSlug: String = BuildConfig.DATA_REPO_SLUG,
    val directCrawlFallback: Boolean = true,
    val defaultTargetCount: Int = 8,
    val countVerifiedOnly: Boolean = false,
    val enableClipboardPrompt: Boolean = true,
    val lastSyncTimeMs: Long = 0L,
    val lastSyncSource: String = "内置离线快照"
)

/**
 * 使用 Preferences DataStore + Android Keystore (AES-GCM) 加密保存用户的 AI、元宝搜索与北大法宝 API Key。
 */
class SecureSettingsStore(private val context: Context) {

    private object Keys {
        val BYOK_BASE_URL = stringPreferencesKey("byok_base_url")
        val BYOK_API_KEY_ENC = stringPreferencesKey("byok_api_key_enc")
        val BYOK_TEXT_MODEL = stringPreferencesKey("byok_text_model")
        val BYOK_VISION_MODEL = stringPreferencesKey("byok_vision_model")
        val YUANBAO_API_URL = stringPreferencesKey("yuanbao_api_url")
        val YUANBAO_API_KEY_ENC = stringPreferencesKey("yuanbao_api_key_enc")
        val PKULAW_API_KEY_ENC = stringPreferencesKey("pkulaw_api_key_enc")
        val THEME_ACCENT = stringPreferencesKey("theme_accent")
        val DOCK_ICON_ONLY = booleanPreferencesKey("dock_icon_only")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val SKIPPED_UPDATE_VERSION = stringPreferencesKey("skipped_update_version")
        val DATA_REPO_SLUG = stringPreferencesKey("data_repo_slug")
        val DIRECT_CRAWL_FALLBACK = booleanPreferencesKey("direct_crawl_fallback")
        val DEFAULT_TARGET_COUNT = intPreferencesKey("default_target_count")
        val COUNT_VERIFIED_ONLY = booleanPreferencesKey("count_verified_only")
        val ENABLE_CLIPBOARD_PROMPT = booleanPreferencesKey("enable_clipboard_prompt")
        val LAST_SYNC_TIME_MS = longPreferencesKey("last_sync_time_ms")
        val LAST_SYNC_SOURCE = stringPreferencesKey("last_sync_source")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            byokBaseUrl = prefs[Keys.BYOK_BASE_URL] ?: "https://open.bigmodel.cn/api/paas/v4",
            byokApiKey = decryptSecret(prefs[Keys.BYOK_API_KEY_ENC].orEmpty()),
            byokTextModel = prefs[Keys.BYOK_TEXT_MODEL] ?: "glm-4-flash-250414",
            byokVisionModel = prefs[Keys.BYOK_VISION_MODEL] ?: "glm-4v-flash",
            yuanbaoApiUrl = normalizeYuanbaoUrl(prefs[Keys.YUANBAO_API_URL]),
            yuanbaoApiKey = decryptSecret(prefs[Keys.YUANBAO_API_KEY_ENC].orEmpty()),
            pkulawApiKey = decryptSecret(prefs[Keys.PKULAW_API_KEY_ENC].orEmpty()),
            themeAccent = if (prefs[Keys.THEME_ACCENT] == "XTU_RED") "XTU_RED" else "CLASSIC_BLUE",
            dockIconOnly = prefs[Keys.DOCK_ICON_ONLY] ?: false,
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            skippedUpdateVersion = prefs[Keys.SKIPPED_UPDATE_VERSION].orEmpty(),
            dataRepoSlug = prefs[Keys.DATA_REPO_SLUG]?.ifBlank { BuildConfig.DATA_REPO_SLUG } ?: BuildConfig.DATA_REPO_SLUG,
            directCrawlFallback = prefs[Keys.DIRECT_CRAWL_FALLBACK] ?: true,
            defaultTargetCount = prefs[Keys.DEFAULT_TARGET_COUNT] ?: 8,
            countVerifiedOnly = prefs[Keys.COUNT_VERIFIED_ONLY] ?: false,
            enableClipboardPrompt = prefs[Keys.ENABLE_CLIPBOARD_PROMPT] ?: true,
            lastSyncTimeMs = prefs[Keys.LAST_SYNC_TIME_MS] ?: 0L,
            lastSyncSource = prefs[Keys.LAST_SYNC_SOURCE] ?: "内置离线快照"
        )
    }

    suspend fun currentSettings(): AppSettings = settingsFlow.first()

    suspend fun updateByokConfig(
        baseUrl: String,
        apiKey: String,
        textModel: String,
        visionModel: String
    ) {
        val cleanKey = sanitizeApiKey(apiKey)
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.BYOK_BASE_URL] = baseUrl.trim().ifEmpty { "https://open.bigmodel.cn/api/paas/v4" }
            prefs[Keys.BYOK_API_KEY_ENC] = if (cleanKey.isBlank()) "" else encryptSecret(cleanKey)
            prefs[Keys.BYOK_TEXT_MODEL] = textModel.trim().ifEmpty { "glm-4-flash-250414" }
            // 显式允许保存空串（如 DeepSeek 等纯文本平台无识图模型），避免误写回 glm-4v-flash 导致后续报错
            prefs[Keys.BYOK_VISION_MODEL] = visionModel.trim()
        }
    }

    suspend fun updateYuanbaoConfig(apiUrl: String, apiKey: String) {
        val cleanKey = sanitizeApiKey(apiKey)
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.YUANBAO_API_URL] = normalizeYuanbaoUrl(apiUrl)
            prefs[Keys.YUANBAO_API_KEY_ENC] = if (cleanKey.isBlank()) "" else encryptSecret(cleanKey)
        }
    }

    suspend fun updatePkulawConfig(apiKey: String) {
        val cleanKey = sanitizeApiKey(apiKey)
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.PKULAW_API_KEY_ENC] = if (cleanKey.isBlank()) "" else encryptSecret(cleanKey)
        }
    }

    suspend fun updateThemeAccent(accent: String) {
        val normalized = if (accent == "XTU_RED") "XTU_RED" else "CLASSIC_BLUE"
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.THEME_ACCENT] = normalized
        }
    }

    private fun normalizeYuanbaoUrl(raw: String?): String {
        val v = raw?.trim().orEmpty()
        return when {
            v.isBlank() -> DEFAULT_YUANBAO_URL
            v.contains("wsa.tencentcloudapi.com/v1/search/pro") -> DEFAULT_YUANBAO_URL
            else -> v
        }
    }

    suspend fun updateDockIconOnly(iconOnly: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.DOCK_ICON_ONLY] = iconOnly
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.ONBOARDING_COMPLETED] = completed
        }
    }

    suspend fun setSkippedUpdateVersion(versionName: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.SKIPPED_UPDATE_VERSION] = versionName.trim()
        }
    }

    suspend fun updateSyncConfig(repoSlug: String, directFallback: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.DATA_REPO_SLUG] = repoSlug.trim()
            prefs[Keys.DIRECT_CRAWL_FALLBACK] = directFallback
        }
    }

    suspend fun updateCheckinPrefs(targetCount: Int, verifiedOnly: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.DEFAULT_TARGET_COUNT] = targetCount.coerceIn(1, 30)
            prefs[Keys.COUNT_VERIFIED_ONLY] = verifiedOnly
        }
    }

    suspend fun updateClipboardPrompt(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.ENABLE_CLIPBOARD_PROMPT] = enabled
        }
    }

    suspend fun recordSyncResult(sourceLabel: String, timestampMs: Long = System.currentTimeMillis()) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.LAST_SYNC_TIME_MS] = timestampMs
            prefs[Keys.LAST_SYNC_SOURCE] = sourceLabel
        }
    }

    private fun getOrCreateAesKey(): SecretKey? {
        return try {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            (ks.getKey(KEY_ALIAS, null) as? SecretKey) ?: run {
                val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
                gen.init(
                    KeyGenParameterSpec.Builder(
                        KEY_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build()
                )
                gen.generateKey()
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun encryptSecret(plain: String): String {
        val key = getOrCreateAesKey() ?: return "PLAIN:${Base64.encodeToString(plain.toByteArray(), Base64.NO_WRAP)}"
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val enc = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + enc.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(enc, 0, combined, iv.size, enc.size)
            "GCM:${Base64.encodeToString(combined, Base64.NO_WRAP)}"
        } catch (_: Throwable) {
            "PLAIN:${Base64.encodeToString(plain.toByteArray(), Base64.NO_WRAP)}"
        }
    }

    private fun decryptSecret(stored: String): String {
        if (stored.isBlank()) return ""
        return try {
            when {
                stored.startsWith("GCM:") -> {
                    val key = getOrCreateAesKey() ?: return ""
                    val combined = Base64.decode(stored.removePrefix("GCM:"), Base64.NO_WRAP)
                    if (combined.size <= 12) return ""
                    val iv = combined.copyOfRange(0, 12)
                    val enc = combined.copyOfRange(12, combined.size)
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                    String(cipher.doFinal(enc), Charsets.UTF_8)
                }
                stored.startsWith("PLAIN:") -> {
                    String(Base64.decode(stored.removePrefix("PLAIN:"), Base64.NO_WRAP), Charsets.UTF_8)
                }
                else -> stored
            }
        } catch (_: Throwable) {
            ""
        }
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "xtu_law_byok_aes_key"
        const val DEFAULT_YUANBAO_URL = "https://api.wsa.cloud.tencent.com/SearchPro"

        /**
         * 清洗用户从网页/控制台/微信复制 API Key 时常带的多余前缀、引号与换行空格
         */
        fun sanitizeApiKey(raw: String): String {
            var s = raw.trim()
            s = s.replace(Regex("^(?:(?:API[_\\s-]?KEY|TENCENTCLOUD_WSA_APIKEY|PKULAW_MCP_AUTHORIZATION)\\s*[:=：]\\s*)", RegexOption.IGNORE_CASE), "")
            s = s.trim('"', '\'', '`', '“', '”', '‘', '’', ' ', '\t', '\r', '\n')
            s = s.replace(Regex("^(?:Authorization\\s*[:：]\\s*)", RegexOption.IGNORE_CASE), "")
            s = s.replace(Regex("^(?:Bearer\\s+)", RegexOption.IGNORE_CASE), "")
            s = s.trim('"', '\'', '`', '“', '”', '‘', '’', ' ', '\t', '\r', '\n')
            s = s.replace(Regex("\\s+"), "")
            return s
        }
    }
}
