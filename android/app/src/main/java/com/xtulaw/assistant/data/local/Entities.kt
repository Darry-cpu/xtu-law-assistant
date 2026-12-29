package com.xtulaw.assistant.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Relation

/**
 * 1. 远端/官网缓存的湘大法学学部讲座表（只存客观源数据，可安全同步刷新）
 */
@Entity(tableName = "cached_lectures")
data class CachedLectureEntity(
    @PrimaryKey val id: String,
    val title: String,
    val rawTitle: String,
    val series: String,
    val speaker: String,
    val publishDate: String,
    val eventTime: String,
    val location: String,
    val meetingId: String,
    val posterUrl: String,
    val posterUrlsJson: String,
    val sourceUrl: String,
    val isReview: Boolean,
    val timeSource: String,
    val parseConfidence: String,
    val syncedAt: Long
)

/**
 * 2. 讲座本地用户交互状态表（严格与远端缓存解耦，同步刷新绝不覆盖）
 */
@Entity(tableName = "lecture_user_state")
data class LectureUserStateEntity(
    @PrimaryKey val lectureId: String,
    val isInterested: Boolean = false,
    val calendarAdded: Boolean = false,
    val notifiedUpcoming: Boolean = false,
    val personalNote: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

data class LectureWithState(
    @Embedded val lecture: CachedLectureEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "lectureId"
    )
    val userState: LectureUserStateEntity?
) {
    val isInterested: Boolean get() = userState?.isInterested == true
    val calendarAdded: Boolean get() = userState?.calendarAdded == true
    val personalNote: String get() = userState?.personalNote.orEmpty()
}

/**
 * 3. 远端同步 + 微信/手动补录的法学征文表
 */
@Entity(tableName = "cached_cfps")
data class CachedCfpEntity(
    @PrimaryKey val id: String,
    val title: String,
    val category: String,          // "会议" | "期刊" | "比赛"
    val organizer: String,
    val disciplineTags: String,    // 逗号分隔，如 "民商法,数字法"
    val deadline: String?,         // "YYYY-MM-DD"，未知为 null
    val email: String,
    val requirements: String,
    val sourceUrl: String,
    val publishDate: String,
    val isManualWechat: Boolean = false,
    val syncedAt: Long,
    val targetAudience: String = "" // "研究生可投" | "在校学生" | "不限对象" | "待确认"
) {
    val tagList: List<String>
        get() = disciplineTags.split(",", "、", "，").map { it.trim() }.filter { it.isNotEmpty() }
}

/**
 * 4. 征文用户追踪状态表（严格与远端缓存解耦，同步刷新绝不覆盖）
 */
@Entity(tableName = "cfp_user_state")
data class CfpUserStateEntity(
    @PrimaryKey val cfpId: String,
    val trackStatus: String = TrackStatus.NONE, // NONE | WATCHING | DRAFTING | SUBMITTED | ACCEPTED
    val personalNote: String = "",
    val calendarAdded: Boolean = false,
    val lastNotifiedStage: Int = 999,           // 防止 7天/3天/1天 重复弹窗
    val updatedAt: Long = System.currentTimeMillis()
)

object TrackStatus {
    const val NONE = "NONE"
    const val WATCHING = "WATCHING"
    const val DRAFTING = "DRAFTING"
    const val SUBMITTED = "SUBMITTED"
    const val ACCEPTED = "ACCEPTED"

    val activeValues = listOf(WATCHING, DRAFTING, SUBMITTED, ACCEPTED)

    fun labelOf(status: String): String = when (status) {
        WATCHING -> "已关注"
        DRAFTING -> "拟写中"
        SUBMITTED -> "已投稿"
        ACCEPTED -> "已录用"
        else -> "未追踪"
    }
}

data class CfpWithState(
    @Embedded val cfp: CachedCfpEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "cfpId"
    )
    val userState: CfpUserStateEntity?
) {
    val trackStatus: String get() = userState?.trackStatus ?: TrackStatus.NONE
    val personalNote: String get() = userState?.personalNote.orEmpty()
    val calendarAdded: Boolean get() = userState?.calendarAdded == true
}

/**
 * 5. 学年目标配置表
 */
@Entity(tableName = "academic_year_goals")
data class AcademicYearGoalEntity(
    @PrimaryKey val yearCode: String,   // 例如 "2026-2027"
    val startDate: String,              // "2026-09-01"
    val endDate: String,                // "2027-06-30"
    val targetCount: Int = 8
)

/**
 * 6. 学年讲座拍照打卡记录表
 */
@Entity(tableName = "lecture_checkins")
data class LectureCheckinEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val yearCode: String,               // 自动按日期归属到对应学年
    val lectureId: String?,             // 关联官网讲座 ID，场外补录为 null
    val title: String,
    val speaker: String = "",
    val eventDate: String,              // "YYYY-MM-DD"
    val location: String = "",
    val photoPath: String,              // 应用私有目录 WebP 路径
    val photoAhash: String,             // 64-bit 感知哈希（16 位十六进制）
    val exifTime: Long?,                // EXIF / MediaStore 拍摄时间戳，缺失为 null
    val verifyStatus: String,           // "VERIFIED" | "PENDING_REVIEW"
    val verifyNote: String = "",        // 降级原因说明
    val reflectionNote: String = "",    // 听讲心得/笔记
    val createdAt: Long
)

object VerifyStatus {
    const val VERIFIED = "VERIFIED"
    const val PENDING_REVIEW = "PENDING_REVIEW"
}
