package com.xtulaw.assistant.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class AcademicYearInfo(
    val yearCode: String,       // "2026-2027"
    val startDate: LocalDate,   // 2026-09-01
    val endDate: LocalDate,     // 2027-06-30
    val isSummerBreak: Boolean  // 当前是否处于 7-8 月暑假结算期
) {
    val startIso: String get() = startDate.toString()
    val endIso: String get() = endDate.toString()
}

/**
 * 湘大法学学部学年周期规则：
 * - 每学年固定为当年 9 月 1 日至次年 6 月 30 日。
 * - 9 月–12 月：归属 Y-(Y+1) 学年；
 * - 1 月–6 月：归属 (Y-1)-Y 学年；
 * - 7 月–8 月（暑假）：默认停留在刚结束的 (Y-1)-Y 学年，方便整理和导出期末听讲证明；
 *   顶部仍支持手动切换到历年或提前切入新学年。
 */
object AcademicYearRule {

    fun defaultYearForDate(date: LocalDate = LocalDate.now()): AcademicYearInfo {
        val y = date.year
        val m = date.monthValue
        return when {
            m >= 9 -> buildYearInfo(y, isSummerBreak = false)
            m in 1..6 -> buildYearInfo(y - 1, isSummerBreak = false)
            else -> buildYearInfo(y - 1, isSummerBreak = true) // 7 月、8 月
        }
    }

    /**
     * 按讲座发生日期自动归属学年（7-8 月的暑期讲座同样默认归到刚结束的学年，支持用户手动修改）
     */
    fun yearCodeForEventDate(eventDateIso: String, fallback: LocalDate = LocalDate.now()): String {
        val parsed = runCatching { LocalDate.parse(eventDateIso.take(10)) }.getOrNull() ?: fallback
        return defaultYearForDate(parsed).yearCode
    }

    fun parseYearCode(yearCode: String): AcademicYearInfo {
        val startYear = yearCode.substringBefore("-").toIntOrNull()
            ?: defaultYearForDate().startDate.year
        return buildYearInfo(startYear, isSummerBreak = false)
    }

    fun buildYearInfo(startYear: Int, isSummerBreak: Boolean = false): AcademicYearInfo {
        return AcademicYearInfo(
            yearCode = "$startYear-${startYear + 1}",
            startDate = LocalDate.of(startYear, 9, 1),
            endDate = LocalDate.of(startYear + 1, 6, 30),
            isSummerBreak = isSummerBreak
        )
    }

    /**
     * 生成可选学年列表（包含上一学年、当前默认学年、下一学年，以及数据库中已有的历史学年）
     */
    fun availableYearCodes(
        today: LocalDate = LocalDate.now(),
        existingCodes: Collection<String> = emptyList()
    ): List<String> {
        val currentStart = defaultYearForDate(today).startDate.year
        val set = linkedSetOf(
            "${currentStart + 1}-${currentStart + 2}",
            "$currentStart-${currentStart + 1}",
            "${currentStart - 1}-$currentStart",
            "${currentStart - 2}-${currentStart - 1}"
        )
        set.addAll(existingCodes.filter { it.matches(Regex("\\d{4}-\\d{4}")) })
        return set.sortedDescending()
    }

    /**
     * 距离本学年 6 月 30 日剩余天数（已结束则返回 0）
     */
    fun daysRemaining(yearCode: String, today: LocalDate = LocalDate.now()): Long {
        val info = parseYearCode(yearCode)
        val diff = ChronoUnit.DAYS.between(today, info.endDate)
        return diff.coerceAtLeast(0L)
    }

    /**
     * 计算智能进度节奏提示
     */
    fun pacingAdvice(
        completed: Int,
        target: Int,
        yearCode: String,
        today: LocalDate = LocalDate.now()
    ): String {
        if (completed >= target) {
            return "本学年 $target 次讲座任务已达标，可随时一键导出听讲证明材料包。"
        }
        val info = parseYearCode(yearCode)
        val remainingCount = (target - completed).coerceAtLeast(0)
        val daysLeft = ChronoUnit.DAYS.between(today, info.endDate)
        return when {
            today.isAfter(info.endDate) ->
                "本学年周期已于 ${info.endIso} 结束，尚差 $remainingCount 次，可检查是否有遗漏讲座需补录。"
            today.isBefore(info.startDate) ->
                "新学年将于 ${info.startIso} 开始，目标 $target 次。"
            daysLeft <= 30 ->
                "距 6 月 30 日仅剩 $daysLeft 天，还差 $remainingCount 次，建议优先关注近期韶风讲坛。"
            else -> {
                val monthsLeft = ((daysLeft + 29) / 30).coerceAtLeast(1)
                val perMonth = ((remainingCount + monthsLeft - 1) / monthsLeft).coerceAtLeast(1)
                "距本学年截止还有 $daysLeft 天，还差 $remainingCount 次，建议每月听 $perMonth–${perMonth + 1} 场。"
            }
        }
    }
}
