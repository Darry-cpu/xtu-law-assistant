package com.xtulaw.assistant

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.xtulaw.assistant.ui.MainScreen
import com.xtulaw.assistant.ui.MainTab
import com.xtulaw.assistant.ui.XtuAppViewModel
import com.xtulaw.assistant.ui.common.SystemIntents
import com.xtulaw.assistant.ui.theme.XtuLawTheme
import com.xtulaw.assistant.widget.WidgetUpdater

class MainActivity : ComponentActivity() {

    private val viewModel: XtuAppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleWidgetLaunchIntent(intent)
        setContent {
            XtuLawTheme {
                MainScreen(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWidgetLaunchIntent(intent)
    }

    private fun handleWidgetLaunchIntent(launchIntent: Intent?) {
        if (launchIntent == null) return
        val targetTab = launchIntent.getStringExtra(WidgetUpdater.EXTRA_TARGET_TAB)
        val quickCheckin = launchIntent.getBooleanExtra(WidgetUpdater.EXTRA_QUICK_CHECKIN, false)
        if (quickCheckin) {
            viewModel.startCheckinFromLectureEmpty()
            launchIntent.removeExtra(WidgetUpdater.EXTRA_QUICK_CHECKIN)
            launchIntent.removeExtra(WidgetUpdater.EXTRA_TARGET_TAB)
            return
        }
        if (!targetTab.isNullOrBlank()) {
            val tab = when (targetTab.uppercase()) {
                "CFPS" -> MainTab.CFPS
                "CHECKIN" -> MainTab.CHECKIN
                else -> MainTab.LECTURES
            }
            viewModel.selectTab(tab)
            launchIntent.removeExtra(WidgetUpdater.EXTRA_TARGET_TAB)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // 兼容 OPPO ColorOS / 小米澎湃 OS 剪贴板焦点授时：获得焦点后延迟 280ms 读取，稳定识别刚复制的微信征文
        if (hasFocus) {
            window?.decorView?.postDelayed({
                if (hasWindowFocus()) {
                    val clip = SystemIntents.readClipboardText(this)
                    if (clip.isNotBlank()) {
                        viewModel.checkClipboardForCfp(clip)
                    }
                }
            }, 280L)
        }
    }
}
