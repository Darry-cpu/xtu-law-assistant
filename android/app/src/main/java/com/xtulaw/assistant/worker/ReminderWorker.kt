package com.xtulaw.assistant.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.xtulaw.assistant.MainActivity
import com.xtulaw.assistant.R
import com.xtulaw.assistant.XtuLawApp
import com.xtulaw.assistant.data.local.TrackStatus
import com.xtulaw.assistant.domain.LectureStatusResolver
import com.xtulaw.assistant.widget.WidgetUpdater
import kotlinx.coroutines.CancellationException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

/**
 * WorkManager 后台低耗同步与提醒任务：
 * - 每 6 小时静默同步一次最新 JSON；
 * - 对标为“关注/拟写”的法学征文在截稿前 7 天、3 天、1 天（含当天）弹本地通知；
 * - 对标为“想听”的讲座在开讲前 2 小时内辅助提醒（强准点提醒推荐在详情页一键写入系统日历）。
 */
class ReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? XtuLawApp ?: return Result.success()
        val repo = app.repository
        val db = app.database

        try {
            repo.ensureSeeded()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // ignore
        }
        try {
            repo.syncData(preferDirectWebsite = false)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // ignore offline sync error
        }
        try {
            WidgetUpdater.refreshAllWidgets(applicationContext)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // ignore
        }

        if (!canPostNotifications()) return Result.success()
        ensureChannels()

        // 1. 检查标记“想听”的讲座（开讲前 2 小时窗口提醒）
        val now = LocalDateTime.now()
        val lectures = db.lectureDao().getAllWithState()
        for (item in lectures) {
            val state = item.userState ?: continue
            if (!state.isInterested || state.notifiedUpcoming) continue
            val start = LectureStatusResolver.parseEventDateTime(item.lecture.eventTime) ?: continue
            val mins = ChronoUnit.MINUTES.between(now, start)
            // 后台任务每 4 小时运行一次，将窗口放宽到 270 分钟（4.5 小时），防止 2.5h–4h 之间的讲座漏提醒
            if (mins in 1..270) {
                val posted = postNotification(
                    id = "lec:${item.lecture.id}".hashCode(),
                    channelId = CHANNEL_LECTURE,
                    title = "讲座即将开讲：${item.lecture.title}",
                    body = "${item.lecture.eventTime} · ${item.lecture.location.ifBlank { "见详情海报" }}",
                    targetTab = "LECTURES"
                )
                if (posted) {
                    db.withTransaction {
                        val latest = db.lectureDao().getUserState(item.lecture.id) ?: state
                        db.lectureDao().upsertUserState(latest.copy(notifiedUpcoming = true))
                    }
                }
            }
        }

        // 2. 检查追踪中的征文截稿（7 天 / 3 天 / 1 天阶梯提醒）
        val today = LocalDate.now()
        val cfps = db.cfpDao().getAllWithState()
        for (item in cfps) {
            val state = item.userState ?: continue
            if (state.trackStatus != TrackStatus.WATCHING && state.trackStatus != TrackStatus.DRAFTING) continue
            val days = LectureStatusResolver.daysUntilDeadline(item.cfp.deadline, today) ?: continue
            val stage = when {
                days in 0..1 -> 1
                days in 2..3 -> 3
                days in 4..7 -> 7
                else -> 999
            }
            if (stage < state.lastNotifiedStage) {
                val urgency = if (days == 0L) "今日截稿" else "距截稿仅剩 $days 天"
                val posted = postNotification(
                    id = "cfp:${item.cfp.id}".hashCode(),
                    channelId = CHANNEL_CFP,
                    title = "$urgency：${item.cfp.title}",
                    body = "截稿日期 ${item.cfp.deadline} · 当前状态：${TrackStatus.labelOf(state.trackStatus)}",
                    targetTab = "CFPS"
                )
                if (posted) {
                    db.withTransaction {
                        val latest = db.cfpDao().getUserState(item.cfp.id) ?: state
                        db.cfpDao().upsertUserState(latest.copy(lastNotifiedStage = stage))
                    }
                }
            }
        }

        return Result.success()
    }

    private fun canPostNotifications(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else true
    }

    private fun ensureChannels() {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_LECTURE, "湘大法学讲座提醒", NotificationManager.IMPORTANCE_HIGH)
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_CFP, "法学征文截稿倒计时", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    private fun postNotification(
        id: Int,
        channelId: String,
        title: String,
        body: String,
        targetTab: String
    ): Boolean {
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(WidgetUpdater.EXTRA_TARGET_TAB, targetTab)
        }
        val pi = PendingIntent.getActivity(
            applicationContext,
            id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(R.drawable.ic_xtu_law_icon)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return try {
            NotificationManagerCompat.from(applicationContext).notify(id, notification)
            true
        } catch (_: SecurityException) {
            // 权限在运行期间被用户收回，安全忽略
            false
        }
    }

    companion object {
        const val CHANNEL_LECTURE = "xtu_law_lecture_alerts"
        const val CHANNEL_CFP = "xtu_law_cfp_deadlines"
        private const val WORK_NAME = "xtu_law_periodic_sync_and_remind"
        private const val ONESHOT_WORK_NAME = "xtu_law_widget_triggered_sync"

        fun schedulePeriodic(context: Context) {
            // 不强制要求联网，确保离线状态下本地征文截稿与开讲提醒仍准时触发；远端同步在 doWork 内自动容错跳过
            val req = PeriodicWorkRequestBuilder<ReminderWorker>(4, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
        }

        fun enqueueOneShotSync(context: Context) {
            val req = OneTimeWorkRequestBuilder<ReminderWorker>().build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                ONESHOT_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                req
            )
        }
    }
}
