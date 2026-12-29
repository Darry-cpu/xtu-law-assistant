package com.xtulaw.assistant.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.xtulaw.assistant.MainActivity
import com.xtulaw.assistant.R
import com.xtulaw.assistant.XtuLawApp
import com.xtulaw.assistant.domain.AcademicYearRule
import com.xtulaw.assistant.worker.ReminderWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 统一渲染与刷新 1×4、2×2、2×4 三款桌面小部件，并支持从 App 内一键请求系统固定小部件到桌面。
 */
object WidgetUpdater {

    const val ACTION_WIDGET_REFRESH = "com.xtulaw.assistant.action.WIDGET_REFRESH"
    const val EXTRA_TARGET_TAB = "extra_target_tab"
    const val EXTRA_QUICK_CHECKIN = "extra_quick_checkin"

    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun hasAnyPinnedWidgets(context: Context): Boolean {
        val mgr = AppWidgetManager.getInstance(context)
        return allProviders().any { cls ->
            mgr.getAppWidgetIds(ComponentName(context, cls)).isNotEmpty()
        }
    }

    fun requestRefreshAsync(context: Context) {
        val appCtx = context.applicationContext
        bgScope.launch {
            runCatching { refreshAllWidgets(appCtx) }
        }
    }

    suspend fun refreshAllWidgets(context: Context) = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val mgr = AppWidgetManager.getInstance(appCtx)
        val ids1x4 = mgr.getAppWidgetIds(ComponentName(appCtx, Widget1x4Provider::class.java))
        val ids2x2 = mgr.getAppWidgetIds(ComponentName(appCtx, Widget2x2Provider::class.java))
        val ids2x4 = mgr.getAppWidgetIds(ComponentName(appCtx, Widget2x4Provider::class.java))
        if (ids1x4.isEmpty() && ids2x2.isEmpty() && ids2x4.isEmpty()) return@withContext

        val snapshot = loadSnapshot(appCtx)
        if (ids1x4.isNotEmpty()) {
            val rv = build1x4Views(appCtx, snapshot)
            ids1x4.forEach { mgr.updateAppWidget(it, rv) }
        }
        if (ids2x2.isNotEmpty()) {
            val rv = build2x2Views(appCtx, snapshot)
            ids2x2.forEach { mgr.updateAppWidget(it, rv) }
        }
        if (ids2x4.isNotEmpty()) {
            val rv = build2x4Views(appCtx, snapshot)
            ids2x4.forEach { mgr.updateAppWidget(it, rv) }
        }
    }

    suspend fun loadSnapshot(context: Context): WidgetSnapshot = withContext(Dispatchers.IO) {
        val app = context.applicationContext as XtuLawApp
        runCatching { app.repository.ensureSeeded() }
        val db = app.database
        val settings = app.settingsStore.currentSettings()
        val yearCode = AcademicYearRule.defaultYearForDate().yearCode
        val lectures = db.lectureDao().getAllWithState()
        val cfps = db.cfpDao().getAllWithState()
        val yearCheckins = db.checkinDao().getByYearAsc(yearCode)
        val goal = db.checkinDao().getGoal(yearCode)
        WidgetSnapshotBuilder.build(
            lectures = lectures,
            cfps = cfps,
            yearCheckins = yearCheckins,
            goal = goal,
            defaultTargetCount = settings.defaultTargetCount,
            countVerifiedOnly = settings.countVerifiedOnly
        )
    }

    /**
     * 供桌面小部件定时唤醒时检查数据新鲜度：若超过 2 小时未同步，自动排入一次轻量后台同步并刷新提醒
     */
    suspend fun syncIfStale(context: Context, staleThresholdMs: Long = 2 * 3600_000L) {
        val app = context.applicationContext as? XtuLawApp ?: return
        val last = app.settingsStore.currentSettings().lastSyncTimeMs
        if (System.currentTimeMillis() - last >= staleThresholdMs) {
            ReminderWorker.enqueueOneShotSync(context.applicationContext)
        }
    }

    fun requestPinWidget(context: Context, providerClass: Class<*>): Boolean {
        val mgr = AppWidgetManager.getInstance(context)
        if (!mgr.isRequestPinAppWidgetSupported) return false
        val provider = ComponentName(context, providerClass)
        return runCatching { mgr.requestPinAppWidget(provider, null, null) }.getOrDefault(false)
    }

    private fun build1x4Views(context: Context, s: WidgetSnapshot): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_1x4)
        rv.setTextViewText(R.id.widget_1x4_progress_badge, "${s.completedCount}/${s.targetCount}")
        applyPillTone(
            context,
            rv,
            R.id.widget_1x4_progress_badge,
            if (s.isYearDone) WidgetTone.GREEN else WidgetTone.BLUE
        )

        rv.setTextViewText(R.id.widget_1x4_tag, s.focusBadge)
        applyPillTone(context, rv, R.id.widget_1x4_tag, s.focusTone)
        rv.setTextViewText(R.id.widget_1x4_sub_meta, s.focusMeta)
        rv.setTextViewText(R.id.widget_1x4_title, s.focusTitle)

        rv.setOnClickPendingIntent(R.id.widget_root, openTabPendingIntent(context, s.focusTab, false, 101))
        rv.setOnClickPendingIntent(R.id.widget_checkin_area, openTabPendingIntent(context, "CHECKIN", false, 102))
        rv.setOnClickPendingIntent(R.id.widget_focus_area, openTabPendingIntent(context, s.focusTab, false, 103))
        rv.setOnClickPendingIntent(R.id.widget_btn_quick_checkin, openTabPendingIntent(context, "CHECKIN", true, 104))
        rv.setOnClickPendingIntent(R.id.widget_btn_refresh, refreshPendingIntent(context, Widget1x4Provider::class.java, 105))
        return rv
    }

    private fun build2x2Views(context: Context, s: WidgetSnapshot): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_2x2)
        rv.setTextViewText(R.id.widget_2x2_year, s.yearCode)
        rv.setTextViewText(R.id.widget_2x2_count, "${s.completedCount}/${s.targetCount}")
        rv.setTextColor(
            R.id.widget_2x2_count,
            ContextCompat.getColor(
                context,
                if (s.isYearDone) R.color.widget_accent_green else R.color.widget_accent_blue
            )
        )
        rv.setTextViewText(
            R.id.widget_2x2_status,
            if (s.isYearDone) "已达标" else "差${(s.targetCount - s.completedCount).coerceAtLeast(0)}场"
        )
        rv.setProgressBar(R.id.widget_2x2_progress, s.targetCount, s.completedCount.coerceAtMost(s.targetCount), false)

        rv.setTextViewText(R.id.widget_2x2_badge, s.focusBadge)
        rv.setTextColor(R.id.widget_2x2_badge, ContextCompat.getColor(context, toneTextColor(s.focusTone)))
        rv.setTextViewText(R.id.widget_2x2_title, s.focusTitle)

        rv.setOnClickPendingIntent(R.id.widget_root, openTabPendingIntent(context, "CHECKIN", false, 201))
        rv.setOnClickPendingIntent(R.id.widget_checkin_area, openTabPendingIntent(context, "CHECKIN", false, 202))
        rv.setOnClickPendingIntent(R.id.widget_focus_area, openTabPendingIntent(context, s.focusTab, false, 203))
        rv.setOnClickPendingIntent(R.id.widget_btn_refresh, refreshPendingIntent(context, Widget2x2Provider::class.java, 204))
        return rv
    }

    private fun build2x4Views(context: Context, s: WidgetSnapshot): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_2x4)
        rv.setTextViewText(R.id.widget_2x4_sync_time, s.syncTimeLabel)

        // 左栏：湘大讲座
        rv.setTextViewText(R.id.widget_2x4_lec_badge, s.lectureBadge)
        applyPillTone(context, rv, R.id.widget_2x4_lec_badge, s.lectureTone)
        rv.setTextViewText(R.id.widget_2x4_lec_title, s.lectureTitle)
        rv.setTextViewText(R.id.widget_2x4_lec_meta, s.lectureMeta)

        // 右栏：法学征文
        rv.setTextViewText(R.id.widget_2x4_cfp_badge, s.cfpBadge)
        applyPillTone(context, rv, R.id.widget_2x4_cfp_badge, s.cfpTone)
        rv.setTextViewText(R.id.widget_2x4_cfp_title, s.cfpTitle)
        rv.setTextViewText(R.id.widget_2x4_cfp_meta, s.cfpMeta)

        // 底栏：学年打卡进度
        rv.setTextViewText(
            R.id.widget_2x4_checkin_label,
            if (s.isYearDone) "已达标 ${s.completedCount}/${s.targetCount}" else "学年打卡 ${s.completedCount}/${s.targetCount}"
        )
        rv.setTextColor(
            R.id.widget_2x4_checkin_label,
            ContextCompat.getColor(
                context,
                if (s.isYearDone) R.color.widget_accent_green else R.color.widget_accent_blue
            )
        )
        rv.setProgressBar(R.id.widget_2x4_progress, s.targetCount, s.completedCount.coerceAtMost(s.targetCount), false)
        rv.setTextViewText(
            R.id.widget_2x4_days_left,
            if (s.daysLeftInYear > 0) "距6.30剩${s.daysLeftInYear}天" else "${s.yearCode}学年"
        )

        rv.setOnClickPendingIntent(R.id.widget_root, openTabPendingIntent(context, "LECTURES", false, 301))
        rv.setOnClickPendingIntent(R.id.widget_lecture_area, openTabPendingIntent(context, "LECTURES", false, 302))
        rv.setOnClickPendingIntent(R.id.widget_cfp_area, openTabPendingIntent(context, "CFPS", false, 303))
        rv.setOnClickPendingIntent(R.id.widget_checkin_area, openTabPendingIntent(context, "CHECKIN", false, 304))
        rv.setOnClickPendingIntent(R.id.widget_btn_quick_checkin, openTabPendingIntent(context, "CHECKIN", true, 305))
        rv.setOnClickPendingIntent(R.id.widget_btn_refresh, refreshPendingIntent(context, Widget2x4Provider::class.java, 306))
        return rv
    }

    private fun applyPillTone(context: Context, rv: RemoteViews, viewId: Int, tone: WidgetTone) {
        val bgRes = when (tone) {
            WidgetTone.BLUE -> R.drawable.bg_widget_pill_blue
            WidgetTone.GREEN -> R.drawable.bg_widget_pill_green
            WidgetTone.AMBER -> R.drawable.bg_widget_pill_amber
            WidgetTone.CORAL -> R.drawable.bg_widget_pill_coral
        }
        rv.setInt(viewId, "setBackgroundResource", bgRes)
        rv.setTextColor(viewId, ContextCompat.getColor(context, toneTextColor(tone)))
    }

    private fun toneTextColor(tone: WidgetTone): Int = when (tone) {
        WidgetTone.BLUE -> R.color.widget_accent_blue
        WidgetTone.GREEN -> R.color.widget_accent_green
        WidgetTone.AMBER -> R.color.widget_accent_amber
        WidgetTone.CORAL -> R.color.widget_accent_coral
    }

    private fun openTabPendingIntent(
        context: Context,
        targetTab: String,
        quickCheckin: Boolean,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = "com.xtulaw.assistant.action.OPEN_FROM_WIDGET_$requestCode"
            putExtra(EXTRA_TARGET_TAB, targetTab)
            putExtra(EXTRA_QUICK_CHECKIN, quickCheckin)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun refreshPendingIntent(
        context: Context,
        providerClass: Class<*>,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, providerClass).apply {
            action = ACTION_WIDGET_REFRESH
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun allProviders() = listOf(
        Widget1x4Provider::class.java,
        Widget2x2Provider::class.java,
        Widget2x4Provider::class.java
    )
}
