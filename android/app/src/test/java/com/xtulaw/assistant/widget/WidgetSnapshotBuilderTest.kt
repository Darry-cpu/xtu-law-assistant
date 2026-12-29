package com.xtulaw.assistant.widget

import com.xtulaw.assistant.data.local.AcademicYearGoalEntity
import com.xtulaw.assistant.data.local.CachedCfpEntity
import com.xtulaw.assistant.data.local.CachedLectureEntity
import com.xtulaw.assistant.data.local.CfpUserStateEntity
import com.xtulaw.assistant.data.local.CfpWithState
import com.xtulaw.assistant.data.local.LectureCheckinEntity
import com.xtulaw.assistant.data.local.LectureWithState
import com.xtulaw.assistant.data.local.TrackStatus
import com.xtulaw.assistant.data.local.VerifyStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class WidgetSnapshotBuilderTest {

    private fun makeLecture(id: String, title: String, eventTime: String, pubDate: String) = LectureWithState(
        lecture = CachedLectureEntity(
            id = id,
            title = title,
            rawTitle = title,
            series = "韶风法学名家讲坛",
            speaker = "齐爱民",
            publishDate = pubDate,
            eventTime = eventTime,
            location = "法学楼202",
            meetingId = "",
            posterUrl = "",
            posterUrlsJson = "[]",
            sourceUrl = "https://law.xtu.edu.cn/info/1/1.htm",
            isReview = false,
            timeSource = "POSTER_VISION",
            parseConfidence = "high",
            syncedAt = 0L
        ),
        userState = null
    )

    private fun makeCfp(id: String, title: String, deadline: String?, trackStatus: String = TrackStatus.NONE) = CfpWithState(
        cfp = CachedCfpEntity(
            id = id,
            title = title,
            category = "会议",
            organizer = "中国法学会",
            disciplineTags = "民商法",
            deadline = deadline,
            email = "law@xtu.edu.cn",
            requirements = "",
            sourceUrl = "https://example.cn/$id",
            publishDate = "2026-12-20",
            isManualWechat = false,
            syncedAt = 0L
        ),
        userState = if (trackStatus == TrackStatus.NONE) null else CfpUserStateEntity(id, trackStatus)
    )

    @Test
    fun prioritizesUpcomingLectureAndCountsCheckins() {
        val now = LocalDateTime.of(2026, 12, 29, 14, 0)
        val lectures = listOf(
            makeLecture("l1", "已结束讲座", "2026-12-25 09:00", "2026-12-23"),
            makeLecture("l2", "明天的破产法讲座", "2026-12-30 19:00", "2026-12-28")
        )
        val cfps = listOf(
            makeCfp("c1", "紧急截稿征文", "2027-01-03", TrackStatus.DRAFTING)
        )
        val checkins = listOf(
            LectureCheckinEntity(1, "2026-2027", null, "讲座1", "", "2026-10-10", "", "", "", null, VerifyStatus.VERIFIED, "", "", 1L),
            LectureCheckinEntity(2, "2026-2027", null, "讲座2", "", "2026-11-10", "", "", "", null, VerifyStatus.PENDING_REVIEW, "", "", 2L)
        )
        val goal = AcademicYearGoalEntity("2026-2027", "2026-09-01", "2027-06-30", 8)

        val snap = WidgetSnapshotBuilder.build(lectures, cfps, checkins, goal, 8, countVerifiedOnly = false, now = now)
        assertEquals("2026-2027", snap.yearCode)
        assertEquals(2, snap.completedCount)
        assertEquals(8, snap.targetCount)
        assertFalse(snap.isYearDone)
        assertTrue(snap.hasActiveLecture)
        assertEquals("LECTURES", snap.focusTab)
        assertEquals("明天的破产法讲座", snap.focusTitle)
        assertEquals(WidgetTone.CORAL, snap.cfpTone) // 5 天后截稿标红紧急

        val verifiedOnlySnap = WidgetSnapshotBuilder.build(lectures, cfps, checkins, goal, 8, countVerifiedOnly = true, now = now)
        assertEquals(1, verifiedOnlySnap.completedCount)
    }

    @Test
    fun fallsBackToNearestActiveCfpWhenAllLecturesEnded() {
        val now = LocalDateTime.of(2026, 12, 29, 14, 0)
        val lectures = listOf(
            makeLecture("l1", "往期数据法讲座", "2026-12-27 19:00", "2026-12-25")
        )
        val cfps = listOf(
            makeCfp("c_old", "已过期征文", "2026-12-01"),
            makeCfp("c_far", "较远征文", "2027-06-01"),
            makeCfp("c_near", "2027民法学年会征文", "2027-01-20")
        )

        val snap = WidgetSnapshotBuilder.build(lectures, cfps, emptyList(), null, 8, countVerifiedOnly = false, now = now)
        assertFalse(snap.hasActiveLecture)
        assertTrue(snap.hasActiveCfp)
        assertEquals("CFPS", snap.focusTab)
        assertEquals("2027民法学年会征文", snap.focusTitle)
        assertEquals("往期数据法讲座", snap.lectureTitle)
        assertEquals("近期回顾", snap.lectureBadge)
    }
}
