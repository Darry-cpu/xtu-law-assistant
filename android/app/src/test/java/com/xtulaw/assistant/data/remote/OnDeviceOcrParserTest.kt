package com.xtulaw.assistant.data.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class OnDeviceOcrParserTest {

    @Test
    fun extractsXtuPosterTimeLocationAndMeetingFromOcrText() {
        val posterOcr = """
            湘潭大学法学学部
            韶风法学名家讲坛2026年第94期
            数据的法律性质与数据法的体系
            时 间：2026年12月27日晚上19:00
            地 点：法学楼主楼202会议室
            主 办：湘潭大学法学学部
            主讲人：齐爱民 教授
        """.trimIndent()

        val extracted = OnDeviceOcrEngine.extractLectureScheduleFromOcrText(posterOcr, "2026-12-24")
        assertEquals("2026-12-27 19:00", extracted.eventTime)
        assertEquals("法学楼主楼202会议室", extracted.location)
        assertEquals("", extracted.meetingId)
    }

    @Test
    fun convertsChinesePmHourAndExtractsMeetingId() {
        val posterOcr = """
            时间：2026年12月25日下午3点半
            地点：线上腾讯会议 主办：法学学部
            腾讯会议号：882-341-905
        """.trimIndent()

        val extracted = OnDeviceOcrEngine.extractLectureScheduleFromOcrText(posterOcr, "2026-12-20")
        assertEquals("2026-12-25 15:30", extracted.eventTime)
        assertEquals("线上腾讯会议", extracted.location)
        assertEquals("882341905", extracted.meetingId)
    }
}
