package com.xtulaw.assistant.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

enum class LectureLiveStatus(val label: String, val sortRank: Int) {
    ONGOING("进行中", 0),
    UPCOMING("即将开始", 1),
    UNKNOWN_TIME("时间见海报", 2),
    ENDED("已结束", 3)
}

/**
 * 客户端基于本机当前时间动态计算讲座实时状态，
 * 避免每天仅更新 2 次的静态 JSON 出现“下午讲座晚上仍显示即将开始”的错位。
 */
object LectureStatusResolver {

    private val dateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private val dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")

    fun parseEventDateTime(eventTime: String): LocalDateTime? {
        val clean = eventTime.trim()
        if (clean.isEmpty()) return null
        return runCatching {
            if (clean.length >= 16) {
                LocalDateTime.parse(clean.take(16), dateTimeFormatter)
            } else {
                LocalDate.parse(clean.take(10), dateFormatter).atTime(19, 0)
            }
        }.getOrNull()
    }

    fun resolveStatus(
        eventTime: String,
        publishDate: String,
        isReview: Boolean,
        now: LocalDateTime = LocalDateTime.now()
    ): LectureLiveStatus {
        if (isReview) return LectureLiveStatus.ENDED

        val start = parseEventDateTime(eventTime)
        if (start != null) {
            val end = start.plusHours(2)
            return when {
                now.isBefore(start) -> LectureLiveStatus.UPCOMING
                !now.isAfter(end) -> LectureLiveStatus.ONGOING
                else -> LectureLiveStatus.ENDED
            }
        }

        // 海报尚未识别出具体时间：7 天内发布的预告归为“时间见海报”，更早的归为“已结束”
        val pub = runCatching { LocalDate.parse(publishDate.take(10), dateFormatter) }.getOrNull()
        if (pub != null) {
            val daysSincePub = ChronoUnit.DAYS.between(pub, now.toLocalDate())
            if (daysSincePub <= 7) {
                return LectureLiveStatus.UNKNOWN_TIME
            }
        }
        return LectureLiveStatus.ENDED
    }

    fun countdownText(
        eventTime: String,
        status: LectureLiveStatus,
        now: LocalDateTime = LocalDateTime.now()
    ): String {
        val start = parseEventDateTime(eventTime)
        return when (status) {
            LectureLiveStatus.ONGOING -> "正在开讲"
            LectureLiveStatus.UPCOMING -> {
                if (start == null) return "即将开始"
                val hours = ChronoUnit.HOURS.between(now, start)
                when {
                    hours < 1 -> "不足 1 小时开讲"
                    hours < 24 -> "${hours} 小时后开讲"
                    else -> "${hours / 24} 天后开讲"
                }
            }
            LectureLiveStatus.UNKNOWN_TIME -> "时间见海报"
            LectureLiveStatus.ENDED -> "可补打卡"
        }
    }

    fun daysUntilDeadline(deadlineIso: String?, today: LocalDate = LocalDate.now()): Long? {
        if (deadlineIso.isNullOrBlank()) return null
        val target = runCatching { LocalDate.parse(deadlineIso.take(10), dateFormatter) }.getOrNull() ?: return null
        return ChronoUnit.DAYS.between(today, target)
    }
}
