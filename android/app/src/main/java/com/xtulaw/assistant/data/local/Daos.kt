package com.xtulaw.assistant.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface LectureDao {
    @Transaction
    @Query("SELECT * FROM cached_lectures ORDER BY publishDate DESC, id DESC")
    fun observeAllWithState(): Flow<List<LectureWithState>>

    @Transaction
    @Query("SELECT * FROM cached_lectures ORDER BY publishDate DESC, id DESC")
    suspend fun getAllWithState(): List<LectureWithState>

    @Query("SELECT * FROM cached_lectures WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CachedLectureEntity?

    @Query("SELECT id FROM cached_lectures WHERE posterUrl != ''")
    suspend fun getIdsWithPoster(): List<String>

    @Query("SELECT COUNT(*) FROM cached_lectures")
    suspend fun count(): Int

    @Upsert
    suspend fun upsertAll(items: List<CachedLectureEntity>)

    @Upsert
    suspend fun upsertUserState(state: LectureUserStateEntity)

    @Query("SELECT * FROM lecture_user_state WHERE lectureId = :lectureId LIMIT 1")
    suspend fun getUserState(lectureId: String): LectureUserStateEntity?

    @Query("UPDATE cached_lectures SET eventTime = :eventTime, location = :location, meetingId = :meetingId, timeSource = :timeSource, parseConfidence = :confidence WHERE id = :lectureId")
    suspend fun updateParsedSchedule(
        lectureId: String,
        eventTime: String,
        location: String,
        meetingId: String,
        timeSource: String,
        confidence: String
    )
}

@Dao
interface CfpDao {
    @Transaction
    @Query("SELECT * FROM cached_cfps ORDER BY CASE WHEN deadline IS NULL OR deadline = '' THEN 1 ELSE 0 END, deadline ASC, publishDate DESC")
    fun observeAllWithState(): Flow<List<CfpWithState>>

    @Transaction
    @Query("SELECT * FROM cached_cfps ORDER BY CASE WHEN deadline IS NULL OR deadline = '' THEN 1 ELSE 0 END, deadline ASC, publishDate DESC")
    suspend fun getAllWithState(): List<CfpWithState>

    @Query("SELECT COUNT(*) FROM cached_cfps")
    suspend fun count(): Int

    @Upsert
    suspend fun upsertAll(items: List<CachedCfpEntity>)

    @Upsert
    suspend fun upsertOne(item: CachedCfpEntity)

    @Query("DELETE FROM cached_cfps WHERE id = :cfpId")
    suspend fun deleteCfp(cfpId: String)

    @Query("DELETE FROM cfp_user_state WHERE cfpId = :cfpId")
    suspend fun deleteUserState(cfpId: String)

    @Upsert
    suspend fun upsertUserState(state: CfpUserStateEntity)

    @Query("SELECT * FROM cfp_user_state WHERE cfpId = :cfpId LIMIT 1")
    suspend fun getUserState(cfpId: String): CfpUserStateEntity?
}

@Dao
interface CheckinDao {
    @Query("SELECT * FROM academic_year_goals ORDER BY yearCode DESC")
    fun observeAllGoals(): Flow<List<AcademicYearGoalEntity>>

    @Query("SELECT * FROM academic_year_goals WHERE yearCode = :yearCode LIMIT 1")
    suspend fun getGoal(yearCode: String): AcademicYearGoalEntity?

    @Upsert
    suspend fun upsertGoal(goal: AcademicYearGoalEntity)

    @Query("SELECT * FROM lecture_checkins WHERE yearCode = :yearCode ORDER BY eventDate DESC, createdAt DESC")
    fun observeByYear(yearCode: String): Flow<List<LectureCheckinEntity>>

    @Query("SELECT * FROM lecture_checkins WHERE yearCode = :yearCode ORDER BY eventDate ASC, createdAt ASC")
    suspend fun getByYearAsc(yearCode: String): List<LectureCheckinEntity>

    @Query("SELECT * FROM lecture_checkins ORDER BY eventDate DESC, createdAt DESC")
    fun observeAll(): Flow<List<LectureCheckinEntity>>

    @Query("SELECT * FROM lecture_checkins ORDER BY eventDate ASC, createdAt ASC")
    suspend fun getAllAsc(): List<LectureCheckinEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: LectureCheckinEntity): Long

    @Upsert
    suspend fun upsert(entity: LectureCheckinEntity)

    @Query("UPDATE lecture_checkins SET reflectionNote = :note, title = :title, speaker = :speaker, location = :location, eventDate = :eventDate, yearCode = :yearCode WHERE id = :id")
    suspend fun updateMetadata(
        id: Long,
        title: String,
        speaker: String,
        location: String,
        eventDate: String,
        yearCode: String,
        note: String
    )

    @Query("DELETE FROM lecture_checkins WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface NoticeDao {
    @Transaction
    @Query("SELECT * FROM cached_notices ORDER BY publishDate DESC, id DESC")
    fun observeAllWithState(): Flow<List<NoticeWithState>>

    @Transaction
    @Query("SELECT * FROM cached_notices ORDER BY publishDate DESC, id DESC")
    suspend fun getAllWithState(): List<NoticeWithState>

    @Query("SELECT * FROM cached_notices WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CachedNoticeEntity?

    @Query("SELECT id FROM cached_notices WHERE contentHtml != '' OR summary != ''")
    suspend fun getIdsWithContent(): List<String>

    @Query("SELECT COUNT(*) FROM cached_notices")
    suspend fun count(): Int

    @Query("UPDATE cached_notices SET isPinned = 0 WHERE isPinned = 1")
    suspend fun clearAllPinned()

    @Upsert
    suspend fun upsertAll(items: List<CachedNoticeEntity>)

    @Upsert
    suspend fun upsertUserState(state: NoticeUserStateEntity)

    @Upsert
    suspend fun upsertUserStates(states: List<NoticeUserStateEntity>)

    @Query("SELECT * FROM notice_user_state WHERE noticeId = :noticeId LIMIT 1")
    suspend fun getUserState(noticeId: String): NoticeUserStateEntity?
}

@Dao
interface RuleDao {
    @Transaction
    @Query("SELECT * FROM cached_rules ORDER BY publishDate DESC, id DESC")
    fun observeAllWithState(): Flow<List<RuleWithState>>

    @Transaction
    @Query("SELECT * FROM cached_rules ORDER BY publishDate DESC, id DESC")
    suspend fun getAllWithState(): List<RuleWithState>

    @Query("SELECT * FROM cached_rules WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CachedRuleEntity?

    @Query("SELECT id FROM cached_rules WHERE contentHtml != '' OR summary != ''")
    suspend fun getIdsWithContent(): List<String>

    @Query("SELECT COUNT(*) FROM cached_rules")
    suspend fun count(): Int

    @Query("UPDATE cached_rules SET isPinned = 0 WHERE isPinned = 1")
    suspend fun clearAllPinned()

    @Upsert
    suspend fun upsertAll(items: List<CachedRuleEntity>)

    @Upsert
    suspend fun upsertUserState(state: RuleUserStateEntity)

    @Query("SELECT * FROM rule_user_state WHERE ruleId = :ruleId LIMIT 1")
    suspend fun getUserState(ruleId: String): RuleUserStateEntity?
}

@Dao
interface DailyPaperDao {
    @Transaction
    @Query("SELECT * FROM cached_daily_papers ORDER BY pushDate DESC, publishYear DESC, id ASC")
    fun observeAllWithState(): Flow<List<DailyPaperWithState>>

    @Transaction
    @Query("SELECT * FROM cached_daily_papers ORDER BY pushDate DESC, publishYear DESC, id ASC")
    suspend fun getAllWithState(): List<DailyPaperWithState>

    @Query("SELECT * FROM cached_daily_papers WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CachedDailyPaperEntity?

    @Query("SELECT COUNT(*) FROM cached_daily_papers")
    suspend fun count(): Int

    @Upsert
    suspend fun upsertAll(items: List<CachedDailyPaperEntity>)

    @Upsert
    suspend fun upsertUserState(state: PaperUserStateEntity)

    @Query("SELECT * FROM paper_user_state WHERE paperId = :paperId LIMIT 1")
    suspend fun getUserState(paperId: String): PaperUserStateEntity?

    @Query("DELETE FROM cached_daily_papers WHERE pushDate < :cutoffPushDate AND id NOT IN (SELECT paperId FROM paper_user_state WHERE isBookmarked = 1 OR personalNote != '')")
    suspend fun pruneExpiredUnbookmarked(cutoffPushDate: String)
}
