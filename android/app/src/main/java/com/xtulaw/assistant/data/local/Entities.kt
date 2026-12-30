package com.xtulaw.assistant.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Relation
import org.json.JSONArray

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
    val updatedAt: Long = System.currentTimeMillis(),
    val customDisciplineTags: String = ""       // 用户手动修改的学科方向（同步远端绝不覆盖）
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
    val effectiveDisciplineTags: String
        get() = userState?.customDisciplineTags?.takeIf { it.isNotBlank() } ?: cfp.disciplineTags
    val effectiveTagList: List<String>
        get() = effectiveDisciplineTags.split(",", "、", "，").map { it.trim() }.filter { it.isNotEmpty() }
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

/**
 * 公告/规章附件元数据（从详情页提取的 .pdf/.doc/.docx/.xls/.xlsx 及博达 download.jsp 绝对链接）
 */
data class DocumentAttachment(
    val name: String,
    val url: String,
    val ext: String
)

internal fun parseAttachmentsJson(rawJson: String): List<DocumentAttachment> {
    if (rawJson.isBlank() || rawJson == "[]") return emptyList()
    return runCatching {
        val arr = JSONArray(rawJson)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = o.optString("url", "").trim()
                if (url.isEmpty()) continue
                add(
                    DocumentAttachment(
                        name = o.optString("name", "").trim().ifEmpty { "附件下载" },
                        url = url,
                        ext = o.optString("ext", "").trim().ifEmpty { "file" }
                    )
                )
            }
        }
    }.getOrDefault(emptyList())
}

/**
 * 7. 远端/官网缓存的湘大法学学部「通知公告」表（与用户状态物理分离）
 */
@Entity(tableName = "cached_notices")
data class CachedNoticeEntity(
    @PrimaryKey val id: String,
    val title: String,
    val publishDate: String,
    val isPinned: Boolean,
    val tags: String,            // 逗号分隔，如 "招生,公示"
    val summary: String,
    val contentHtml: String,
    val attachmentsJson: String, // JSON 数组：[{"name":"","url":"","ext":""}]
    val sourceUrl: String,
    val isExternal: Boolean,
    val syncedAt: Long
) {
    val tagList: List<String>
        get() = tags.split(",", "、", "，").map { it.trim() }.filter { it.isNotEmpty() }

    val attachmentList: List<DocumentAttachment>
        get() = parseAttachmentsJson(attachmentsJson)
}

/**
 * 8. 通知公告本地用户状态表（记录未读/已读与星标收藏，同步刷新绝不覆盖）
 */
@Entity(tableName = "notice_user_state")
data class NoticeUserStateEntity(
    @PrimaryKey val noticeId: String,
    val isRead: Boolean = false,
    val isBookmarked: Boolean = false,
    val isUserPinned: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

data class NoticeWithState(
    @Embedded val notice: CachedNoticeEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "noticeId"
    )
    val userState: NoticeUserStateEntity?
) {
    val isRead: Boolean get() = userState?.isRead == true
    val isBookmarked: Boolean get() = userState?.isBookmarked == true
    val isUserPinned: Boolean get() = userState?.isUserPinned == true
}

/**
 * 9. 远端/官网缓存的湘大法学学部「规章制度」表（低频工具书，与用户状态物理分离）
 */
@Entity(tableName = "cached_rules")
data class CachedRuleEntity(
    @PrimaryKey val id: String,
    val title: String,
    val publishDate: String,
    val isPinned: Boolean,
    val tags: String,            // 逗号分隔，如 "本科生,推免转专业"
    val summary: String,
    val contentHtml: String,
    val attachmentsJson: String, // JSON 数组：[{"name":"","url":"","ext":""}]
    val sourceUrl: String,
    val isExternal: Boolean,
    val syncedAt: Long
) {
    val tagList: List<String>
        get() = tags.split(",", "、", "，").map { it.trim() }.filter { it.isNotEmpty() }

    val attachmentList: List<DocumentAttachment>
        get() = parseAttachmentsJson(attachmentsJson)
}

/**
 * 10. 规章制度本地用户状态表（记录已读与星标收藏，同步刷新绝不覆盖）
 */
@Entity(tableName = "rule_user_state")
data class RuleUserStateEntity(
    @PrimaryKey val ruleId: String,
    val isRead: Boolean = false,
    val isBookmarked: Boolean = false,
    val isUserPinned: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

data class RuleWithState(
    @Embedded val rule: CachedRuleEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "ruleId"
    )
    val userState: RuleUserStateEntity?
) {
    val isRead: Boolean get() = userState?.isRead == true
    val isBookmarked: Boolean get() = userState?.isBookmarked == true
    val isUserPinned: Boolean get() = userState?.isUserPinned == true
}

/**
 * 11. 远端同步的「每日核心法学论文」缓存表（仅存纯题录与摘要字段，不含任何外部 URL，与用户状态表物理分离）
 */
@Entity(tableName = "cached_daily_papers")
data class CachedDailyPaperEntity(
    @PrimaryKey val id: String,
    val pushDate: String,         // "YYYY-MM-DD"
    val title: String,
    val authors: String,          // 顿号/逗号分隔作者名单
    val journal: String,          // 白名单标准刊名
    val publishYear: Int,
    val issue: String,
    val abstractText: String,
    val keywords: String,         // 逗号分隔关键词
    val disciplineTags: String,   // 逗号分隔 12 学科标签
    val syncedAt: Long
) {
    val authorList: List<String>
        get() = authors.split(",", "、", "，").map { it.trim() }.filter { it.isNotEmpty() }

    val keywordList: List<String>
        get() = keywords.split(",", "、", "，", ";", "；").map { it.trim() }.filter { it.isNotEmpty() }

    val tagList: List<String>
        get() = disciplineTags.split(",", "、", "，").map { it.trim() }.filter { it.isNotEmpty() }
}

/**
 * 12. 每日核心论文本地用户状态表（记录已读、收藏与个人阅读笔记，远端同步绝不覆盖）
 */
@Entity(tableName = "paper_user_state")
data class PaperUserStateEntity(
    @PrimaryKey val paperId: String,
    val isRead: Boolean = false,
    val isBookmarked: Boolean = false,
    val personalNote: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

data class DailyPaperWithState(
    @Embedded val paper: CachedDailyPaperEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "paperId"
    )
    val userState: PaperUserStateEntity?
) {
    val isRead: Boolean get() = userState?.isRead == true
    val isBookmarked: Boolean get() = userState?.isBookmarked == true
    val personalNote: String get() = userState?.personalNote.orEmpty()
}
