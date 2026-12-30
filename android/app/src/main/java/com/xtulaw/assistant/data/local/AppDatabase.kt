package com.xtulaw.assistant.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CachedLectureEntity::class,
        LectureUserStateEntity::class,
        CachedCfpEntity::class,
        CfpUserStateEntity::class,
        AcademicYearGoalEntity::class,
        LectureCheckinEntity::class,
        CachedNoticeEntity::class,
        NoticeUserStateEntity::class,
        CachedRuleEntity::class,
        RuleUserStateEntity::class,
        CachedDailyPaperEntity::class,
        PaperUserStateEntity::class
    ],
    version = 6,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun lectureDao(): LectureDao
    abstract fun cfpDao(): CfpDao
    abstract fun checkinDao(): CheckinDao
    abstract fun noticeDao(): NoticeDao
    abstract fun ruleDao(): RuleDao
    abstract fun dailyPaperDao(): DailyPaperDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        /**
         * 无损升级迁移（v1 -> v2）：为 cached_cfps 增加 targetAudience 字段。
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cached_cfps ADD COLUMN targetAudience TEXT NOT NULL DEFAULT ''")
            }
        }

        /**
         * 无损升级迁移（v2 -> v3）：新增「通知公告」「规章制度」远端缓存表与本地用户状态表，
         * 100% 物理隔离并零丢失保留老版本的听讲打卡、讲座收藏与征文追踪记录。
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cached_notices` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `publishDate` TEXT NOT NULL,
                        `isPinned` INTEGER NOT NULL,
                        `tags` TEXT NOT NULL,
                        `summary` TEXT NOT NULL,
                        `contentHtml` TEXT NOT NULL,
                        `attachmentsJson` TEXT NOT NULL,
                        `sourceUrl` TEXT NOT NULL,
                        `isExternal` INTEGER NOT NULL,
                        `syncedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `notice_user_state` (
                        `noticeId` TEXT NOT NULL,
                        `isRead` INTEGER NOT NULL,
                        `isBookmarked` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`noticeId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cached_rules` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `publishDate` TEXT NOT NULL,
                        `isPinned` INTEGER NOT NULL,
                        `tags` TEXT NOT NULL,
                        `summary` TEXT NOT NULL,
                        `contentHtml` TEXT NOT NULL,
                        `attachmentsJson` TEXT NOT NULL,
                        `sourceUrl` TEXT NOT NULL,
                        `isExternal` INTEGER NOT NULL,
                        `syncedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `rule_user_state` (
                        `ruleId` TEXT NOT NULL,
                        `isRead` INTEGER NOT NULL,
                        `isBookmarked` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`ruleId`)
                    )
                    """.trimIndent()
                )
            }
        }

        /**
         * 无损升级迁移（v3 -> v4）：为通知公告与规章制度的用户状态表增加 isUserPinned 字段，
         * 默认取消官网强制置顶，改为完全由用户自主选择置顶内容。
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notice_user_state ADD COLUMN isUserPinned INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE rule_user_state ADD COLUMN isUserPinned INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * 无损升级迁移（v4 -> v5）：为 cfp_user_state 增加 customDisciplineTags 字段，
         * 支持用户自由修改任意征文的学科方向且远端同步绝不覆盖。
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cfp_user_state ADD COLUMN customDisciplineTags TEXT NOT NULL DEFAULT ''")
            }
        }

        /**
         * 无损升级迁移（v5 -> v6）：新增「每日核心论文」远端缓存表与本地用户状态表，
         * 100% 物理隔离并零丢失保留老版本的听讲打卡、公告收藏与征文追踪记录。
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cached_daily_papers` (
                        `id` TEXT NOT NULL,
                        `pushDate` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `authors` TEXT NOT NULL,
                        `journal` TEXT NOT NULL,
                        `publishYear` INTEGER NOT NULL,
                        `issue` TEXT NOT NULL,
                        `abstractText` TEXT NOT NULL,
                        `keywords` TEXT NOT NULL,
                        `disciplineTags` TEXT NOT NULL,
                        `syncedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `paper_user_state` (
                        `paperId` TEXT NOT NULL,
                        `isRead` INTEGER NOT NULL,
                        `isBookmarked` INTEGER NOT NULL,
                        `personalNote` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`paperId`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "xtu_law_assistant.db"
                )
                    // 严禁使用 fallbackToDestructiveMigration()，确保覆盖升级零丢失用户打卡与征文数据
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
