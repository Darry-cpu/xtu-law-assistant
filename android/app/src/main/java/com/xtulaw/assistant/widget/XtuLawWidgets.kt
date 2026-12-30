package com.xtulaw.assistant.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import com.xtulaw.assistant.XtuLawApp
import com.xtulaw.assistant.worker.ReminderWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 桌面小部件公共基类：
 * - 响应系统每 30 分钟一次的周期更新唤醒，在国产机（ColorOS / 澎湃 OS）上大幅提升后台存活性；
 * - 严格通过 goAsync() 在 IO 协程更新 RemoteViews，永不阻塞主线程、不触发 ANR；
 * - 支持用户点击小部件右上角刷新按钮立即同步最新讲座与征文并刷新所有尺寸小部件。
 */
abstract class BaseXtuWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        val pendingResult = goAsync()
        val appCtx = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                // 重新确认后台周期任务仍在队列中，防止被国产系统清理后失活
                ReminderWorker.schedulePeriodic(appCtx)
                WidgetUpdater.refreshAllWidgets(appCtx)
                WidgetUpdater.syncIfStale(appCtx)
            } catch (_: Throwable) {
                // 容错防桌面崩溃
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == WidgetUpdater.ACTION_WIDGET_REFRESH) {
            val pendingResult = goAsync()
            val appCtx = context.applicationContext
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    // 立即交由 WorkManager 在后台安全同步（绝不在 BroadcastReceiver 中阻塞网络 I/O 触发 10 秒 ANR），并立即用本地最新缓存刷新小部件
                    ReminderWorker.enqueueOneShotSync(appCtx)
                    WidgetUpdater.refreshAllWidgets(appCtx)
                } catch (_: Throwable) {
                    runCatching { WidgetUpdater.refreshAllWidgets(appCtx) }
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}

/** 1×4（1行4列）极简横条小部件 */
class Widget1x4Provider : BaseXtuWidgetProvider()

/** 2×2（2行2列）学年打卡进度方卡小部件 */
class Widget2x2Provider : BaseXtuWidgetProvider()

/** 2×4（2行4列）讲座 + 征文 + 打卡全景看板小部件 */
class Widget2x4Provider : BaseXtuWidgetProvider()
