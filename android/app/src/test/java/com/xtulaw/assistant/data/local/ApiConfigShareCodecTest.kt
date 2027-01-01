package com.xtulaw.assistant.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiConfigShareCodecTest {

    @Test
    fun roundTripsShareMessageEmbeddedInWechatText() {
        val src = AppSettings(
            yuanbaoApiKey = "a0b1c2d3e4f5a0b1c2d3e4f5a0b1c2d3",
            yuanbaoApiUrl = "https://api.wsa.cloud.tencent.com/SearchPro",
            byokApiKey = "1234567890abcdef1234567890abcdef.AbCdEf12345678",
            byokBaseUrl = "https://open.bigmodel.cn/api/paas/v4",
            byokTextModel = "glm-4-flash-250414",
            byokVisionModel = "glm-4v-flash",
            pkulawApiKey = "pkulaw_test_token_1234567890"
        )
        val msg = ApiConfigShareCodec.encodeShareMessage(src)
        assertTrue(msg.contains(ApiConfigShareCodec.PREFIX))

        val decoded = ApiConfigShareCodec.decode("室友转发：$msg 快来试试")
        assertNotNull(decoded)
        assertEquals(src.yuanbaoApiKey, decoded!!.yuanbaoApiKey)
        assertEquals(src.byokApiKey, decoded.byokApiKey)
        assertEquals("glm-4v-flash", decoded.byokVisionModel)
        assertEquals(src.pkulawApiKey, decoded.pkulawApiKey)
        assertTrue(decoded.summaryLabel().contains("北大法宝论文"))
    }

    @Test
    fun detectsClipboardKeyTypesAndIgnoresAlreadySavedOrNormalText() {
        val emptySettings = AppSettings()

        val zhipu = ApiConfigShareCodec.detectClipboardCandidate(
            "1234567890abcdef1234567890abcdef.AbCdEf12345678",
            emptySettings
        )
        assertTrue(zhipu is ClipboardKeyCandidate.ZhipuKey)

        val openai = ApiConfigShareCodec.detectClipboardCandidate(
            "Bearer sk-proj-1234567890abcdefghijkl",
            emptySettings
        )
        assertTrue(openai is ClipboardKeyCandidate.OpenAiStyleKey)

        val yuanbao = ApiConfigShareCodec.detectClipboardCandidate(
            "a0b1c2d3e4f5a0b1c2d3e4f5a0b1c2d3",
            emptySettings
        )
        assertTrue(yuanbao is ClipboardKeyCandidate.YuanbaoHexKey)

        // 已保存的相同 Key 不再反复弹窗打扰
        val sameSaved = ApiConfigShareCodec.detectClipboardCandidate(
            "1234567890abcdef1234567890abcdef.AbCdEf12345678",
            AppSettings(byokApiKey = "1234567890abcdef1234567890abcdef.AbCdEf12345678")
        )
        assertNull(sameSaved)

        // 普通中文或网址不误报
        assertNull(ApiConfigShareCodec.detectClipboardCandidate("https://law.xtu.edu.cn/s/xsyg.htm", emptySettings))
        assertNull(ApiConfigShareCodec.detectClipboardCandidate("关于举办2027年民法学研究会的征文通知", emptySettings))
    }
}
