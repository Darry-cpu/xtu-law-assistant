package com.xtulaw.assistant.domain

import com.xtulaw.assistant.data.local.VerifyStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class AcademicYearAndPhotoVerifierTest {

    @Test
    fun academicYearRuleHandlesAutumnSpringAndSummerBreak() {
        // 9 月–12 月：归属当年-(次年)
        val sep = AcademicYearRule.defaultYearForDate(LocalDate.of(2026, 9, 1))
        assertEquals("2026-2027", sep.yearCode)
        assertEquals("2026-09-01", sep.startIso)
        assertEquals("2027-06-30", sep.endIso)
        assertFalse(sep.isSummerBreak)

        // 1 月–6 月：归属(上年)-当年
        val mar = AcademicYearRule.defaultYearForDate(LocalDate.of(2027, 3, 18))
        assertEquals("2026-2027", mar.yearCode)
        assertFalse(mar.isSummerBreak)

        // 7 月–8 月（暑假）：默认停留在刚结束的 2026-2027 学年以便导出材料
        val jul = AcademicYearRule.defaultYearForDate(LocalDate.of(2027, 7, 15))
        assertEquals("2026-2027", jul.yearCode)
        assertTrue(jul.isSummerBreak)

        val aug = AcademicYearRule.defaultYearForDate(LocalDate.of(2027, 8, 31))
        assertEquals("2026-2027", aug.yearCode)
        assertTrue(aug.isSummerBreak)
    }

    @Test
    fun photoVerifierComputesAhashAndDetectsDuplicateWithoutBlocking() {
        val patternA = IntArray(64) { if (it < 32) 220 else 40 }
        val patternSame = IntArray(64) { if (it < 32) 215 else 45 }
        val patternDifferent = IntArray(64) { if (it % 2 == 0) 220 else 40 }

        val hashA = PhotoVerifier.computeAhashFromLuma64(patternA)
        val hashSame = PhotoVerifier.computeAhashFromLuma64(patternSame)
        val hashDiff = PhotoVerifier.computeAhashFromLuma64(patternDifferent)

        assertEquals(16, hashA.length)
        assertEquals(0, PhotoVerifier.hammingDistance(hashA, hashSame))
        assertTrue(PhotoVerifier.hammingDistance(hashA, hashDiff) > PhotoVerifier.AHASH_DUPLICATE_THRESHOLD)

        val nowMs = LocalDate.of(2026, 12, 27)
            .atTime(20, 0)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

        // 1) 新照片 + 24 小时内 EXIF -> VERIFIED
        val (stOk, _, dupOk) = PhotoVerifier.evaluateL1Verification(
            exifTimeMs = nowMs - 3600_000L,
            eventDateIso = "2026-12-27",
            nowMs = nowMs,
            newAhash = hashDiff,
            existingFingerprints = listOf(ExistingPhotoFingerprint(1, "第94期讲座", hashA))
        )
        assertEquals(VerifyStatus.VERIFIED, stOk)
        assertNull(dupOk)

        // 2) 重复照片 -> 降级为 PENDING_REVIEW 并给出相似提示，永不抛异常
        val (stDup, noteDup, dupHit) = PhotoVerifier.evaluateL1Verification(
            exifTimeMs = nowMs - 3600_000L,
            eventDateIso = "2026-12-27",
            nowMs = nowMs,
            newAhash = hashSame,
            existingFingerprints = listOf(ExistingPhotoFingerprint(1, "第94期讲座", hashA))
        )
        assertEquals(VerifyStatus.PENDING_REVIEW, stDup)
        assertNotNull(dupHit)
        assertTrue(noteDup.contains("高度相似"))

        // 3) 缺失 EXIF -> 降级为 PENDING_REVIEW
        val (stNoExif, noteNoExif, _) = PhotoVerifier.evaluateL1Verification(
            exifTimeMs = null,
            eventDateIso = "2026-12-27",
            nowMs = nowMs,
            newAhash = hashDiff,
            existingFingerprints = emptyList()
        )
        assertEquals(VerifyStatus.PENDING_REVIEW, stNoExif)
        assertTrue(noteNoExif.contains("拍摄时间"))
    }

    @Test
    fun lectureStatusResolverComputesLiveStatusDynamically() {
        val now = LocalDateTime.of(2026, 12, 27, 19, 30)
        assertEquals(
            LectureLiveStatus.ONGOING,
            LectureStatusResolver.resolveStatus("2026-12-27 19:00", "2026-12-25", false, now)
        )
        assertEquals(
            LectureLiveStatus.UPCOMING,
            LectureStatusResolver.resolveStatus("2026-12-28 14:30", "2026-12-25", false, now)
        )
        assertEquals(
            LectureLiveStatus.ENDED,
            LectureStatusResolver.resolveStatus("2026-12-25 09:00", "2026-12-23", false, now)
        )
        assertEquals(
            LectureLiveStatus.UNKNOWN_TIME,
            LectureStatusResolver.resolveStatus("", "2026-12-21", false, now)
        )
    }
}
