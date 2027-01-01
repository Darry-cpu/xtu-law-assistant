package com.xtulaw.assistant

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
            val settings by viewModel.settings.collectAsState()
            XtuLawTheme(themeAccent = settings.themeAccent) {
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
            when (targetTab.uppercase()) {
                "CFPS" -> viewModel.selectTab(MainTab.CFPS)
                "AFFAIRS" -> viewModel.selectTab(MainTab.AFFAIRS)
                "CHECKIN" -> viewModel.openCheckinPage()
                else -> viewModel.selectTab(MainTab.LECTURES)
            }
            launchIntent.removeExtra(WidgetUpdater.EXTRA_TARGET_TAB)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // 兼容 OPPO ColorOS / 小米澎湃 OS 剪贴板焦点授时：等待 DataStore 真实设置加载完成且用户开启自动识别后才读剪贴板，杜绝冷启动误触发隐私提示
        if (hasFocus && viewModel.settingsLoaded.value && viewModel.settings.value.enableClipboardPrompt) {
            window?.decorView?.postDelayed({
                if (hasWindowFocus() &&
                    viewModel.settingsLoaded.value &&
                    viewModel.settings.value.enableClipboardPrompt &&
                    SystemIntents.hasClipboardText(this)
                ) {
                    val clip = SystemIntents.readClipboardText(this)
                    if (clip.isNotBlank()) {
                        viewModel.checkClipboardForCfp(clip)
                    }
                }
            }, 280L)
        }
    }
}
