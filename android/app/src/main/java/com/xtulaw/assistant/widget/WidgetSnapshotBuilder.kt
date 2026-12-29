package com.xtulaw.assistant.widget

import com.xtulaw.assistant.data.local.AcademicYearGoalEntity
import com.xtulaw.assistant.data.local.CfpWithState
import com.xtulaw.assistant.data.local.LectureCheckinEntity
import com.xtulaw.assistant.data.local.LectureWithState
import com.xtulaw.assistant.data.local.TrackStatus
import com.xtulaw.assistant.data.local.VerifyStatus
import com.xtulaw.assistant.domain.AcademicYearRule
import com.xtulaw.assistant.domain.LectureLiveStatus
import com.xtulaw.assistant.domain.LectureStatusResolver
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

enum class WidgetTone { BLUE, GREEN, AMBER, CORAL }

data class WidgetSnapshot(
    val yearCode: String,
    val completedCount: Int,
    val targetCount: Int,
    val daysLeftInYear: Long,
    val isYearDone: Boolean,
    val syncTimeLabel: String,
    // 讲座面板数据
    val lectureBadge: String,
    val lectureTone: WidgetTone,
    val lectureTitle: String,
    val lectureMeta: String,
    val hasActiveLecture: Boolean,
    // 征文面板数据
    val cfpBadge: String,
    val cfpTone: WidgetTone,
    val cfpTitle: String,
    val cfpMeta: String,
    val hasActiveCfp: Boolean,
    // 1×4 与 2×2 聚焦动态（优先展示即将开始的讲座，其次展示临近截稿征文）
    val focusTab: String,
    val focusBadge: String,
    val focusTone: WidgetTone,
    val focusTitle: String,
    val focusMeta: String
)

/**
 * 纯函数桌面小部件快照计算器（无 Android 依赖，可全量 JVM 单测）：
 * 统一服务于 1×4、2×2、2×4 三款尺寸小部件的数据排序与状态配色。
 */
object WidgetSnapshotBuilder {

    fun build(
        lectures: List<LectureWithState>,
        cfps: List<CfpWithState>,
        yearCheckins: List<LectureCheckinEntity>,
        goal: AcademicYearGoalEntity?,
        defaultTargetCount: Int,
        countVerifiedOnly: Boolean,
        now: LocalDateTime = LocalDateTime.now()
    ): WidgetSnapshot {
        val today: LocalDate = now.toLocalDate()
        val yearInfo = AcademicYearRule.defaultYearForDate(today)
        val yearCode = goal?.yearCode?.ifBlank { yearInfo.yearCode } ?: yearInfo.yearCode
        val targetCount = (goal?.targetCount ?: defaultTargetCount).coerceAtLeast(1)
        val counted = if (countVerifiedOnly) {
            yearCheckins.count { it.verifyStatus == VerifyStatus.VERIFIED }
        } else {
            yearCheckins.size
        }
        val daysLeftInYear = AcademicYearRule.daysRemaining(yearCode, today)
        val isYearDone = counted >= targetCount

        // 1. 挑选最具时效性的讲座（进行中 > 最近一场即将开始 > 7日内新海报 > 最近一场往期讲座）
        val resolvedLectures = lectures.map { item ->
            val st = LectureStatusResolver.resolveStatus(
                eventTime = item.lecture.eventTime,
                publishDate = item.lecture.publishDate,
                isReview = item.lecture.isReview,
                now = now
            )
            val eventDt = LectureStatusResolver.parseEventDateTime(item.lecture.eventTime)
            Triple(item, st, eventDt)
        }
        val bestLecture = resolvedLectures.minWithOrNull(
            compareBy<Triple<LectureWithState, LectureLiveStatus, LocalDateTime?>> { it.second.sortRank }
                .thenBy { (_, st, dt) ->
                    if (st == LectureLiveStatus.UPCOMING) dt?.toString() ?: "9999"
                    else ""
                }
                .thenByDescending { it.first.lecture.publishDate }
                .thenByDescending { it.first.lecture.id }
        )

        val hasActiveLecture = bestLecture != null && bestLecture.second != LectureLiveStatus.ENDED
        val lectureBadge: String
        val lectureTone: WidgetTone
        val lectureTitle: String
        val lectureMeta: String

        if (bestLecture == null) {
            lectureBadge = "学术讲座"
            lectureTone = WidgetTone.BLUE
            lectureTitle = "暂无讲座数据，点右上角刷新"
            lectureMeta = "湘潭大学法学学部"
        } else {
            val (item, status, _) = bestLecture
            val lec = item.lecture
            lectureBadge = when (status) {
                LectureLiveStatus.ONGOING -> "正在开讲"
                LectureLiveStatus.UPCOMING -> LectureStatusResolver.countdownText(lec.eventTime, status, now)
                LectureLiveStatus.UNKNOWN_TIME -> "新预告 · 看海报"
                LectureLiveStatus.ENDED -> "近期回顾"
            }
            lectureTone = when (status) {
                LectureLiveStatus.ONGOING -> WidgetTone.GREEN
                LectureLiveStatus.UPCOMING -> WidgetTone.BLUE
                LectureLiveStatus.UNKNOWN_TIME -> WidgetTone.AMBER
                LectureLiveStatus.ENDED -> WidgetTone.BLUE
            }
            lectureTitle = lec.title
            val shortTime = lec.eventTime.removePrefix("${today.year}-").ifBlank { lec.publishDate.removePrefix("${today.year}-") }
            lectureMeta = listOfNotNull(
                lec.speaker.takeIf { it.isNotBlank() },
                shortTime.takeIf { it.isNotBlank() },
                lec.location.takeIf { it.isNotBlank() }
            ).take(2).joinToString(" · ").ifBlank { "湘潭大学法学学部" }
        }

        // 2. 挑选最紧迫的有效法学征文（优先未截止，有追踪中且 60 天内截稿的优先）
        val activeCfps = cfps.mapNotNull { item ->
            val days = LectureStatusResolver.daysUntilDeadline(item.cfp.deadline, today)
            if (days != null && days < 0) null else item to days
        }
        val bestCfp = activeCfps.minWithOrNull(
            compareBy<Pair<CfpWithState, Long?>> { (item, days) ->
                val tracked = item.trackStatus == TrackStatus.WATCHING || item.trackStatus == TrackStatus.DRAFTING
                if (tracked && days != null && days <= 60L) 0 else 1
            }
                .thenBy { it.second == null }
                .thenBy { it.second ?: Long.MAX_VALUE }
                .thenByDescending { it.first.cfp.publishDate }
        )

        val hasActiveCfp = bestCfp != null
        val cfpBadge: String
        val cfpTone: WidgetTone
        val cfpTitle: String
        val cfpMeta: String

        if (bestCfp == null) {
            cfpBadge = "法学征文"
            cfpTone = WidgetTone.BLUE
            cfpTitle = "暂无待截稿征文"
            cfpMeta = "点击录入或元宝检索"
        } else {
            val (item, days) = bestCfp
            val cfp = item.cfp
            cfpBadge = when {
                days == null -> "${cfp.category} · 截稿待定"
                days == 0L -> "今日截稿"
                days <= 7L -> "剩 ${days} 天 · 紧急"
                else -> "征文 · 剩 ${days} 天"
            }
            cfpTone = when {
                days == null -> WidgetTone.BLUE
                days <= 7L -> WidgetTone.CORAL
                days <= 30L -> WidgetTone.AMBER
                else -> WidgetTone.BLUE
            }
            cfpTitle = cfp.title
            cfpMeta = listOfNotNull(
                cfp.category.takeIf { it.isNotBlank() },
                cfp.deadline?.let { "截止 $it" } ?: cfp.organizer.takeIf { it.isNotBlank() }
            ).joinToString(" · ").ifBlank { "法学学术征文" }
        }

        // 3. 1×4 & 2×2 焦点选择：有近期/进行中讲座优先显讲座，否则显最近有效征文倒计时
        val focusIsCfp = !hasActiveLecture && hasActiveCfp
        val focusTab = if (focusIsCfp) "CFPS" else "LECTURES"
        val focusBadge = if (focusIsCfp) cfpBadge else lectureBadge
        val focusTone = if (focusIsCfp) cfpTone else lectureTone
        val focusTitle = if (focusIsCfp) cfpTitle else lectureTitle
        val focusMeta = if (focusIsCfp) cfpMeta else lectureMeta

        return WidgetSnapshot(
            yearCode = yearCode,
            completedCount = counted,
            targetCount = targetCount,
            daysLeftInYear = daysLeftInYear,
            isYearDone = isYearDone,
            syncTimeLabel = now.format(DateTimeFormatter.ofPattern("HH:mm 更新")),
            lectureBadge = lectureBadge,
            lectureTone = lectureTone,
            lectureTitle = lectureTitle,
            lectureMeta = lectureMeta,
            hasActiveLecture = hasActiveLecture,
            cfpBadge = cfpBadge,
            cfpTone = cfpTone,
            cfpTitle = cfpTitle,
            cfpMeta = cfpMeta,
            hasActiveCfp = hasActiveCfp,
            focusTab = focusTab,
            focusBadge = focusBadge,
            focusTone = focusTone,
            focusTitle = focusTitle,
            focusMeta = focusMeta
        )
    }
}
