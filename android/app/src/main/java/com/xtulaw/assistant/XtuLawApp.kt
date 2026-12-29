package com.xtulaw.assistant

import android.app.Application
import com.xtulaw.assistant.data.local.AppDatabase
import com.xtulaw.assistant.data.local.SecureSettingsStore
import com.xtulaw.assistant.data.repository.XtuLawRepository
import com.xtulaw.assistant.worker.ReminderWorker

class XtuLawApp : Application() {

    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val settingsStore: SecureSettingsStore by lazy { SecureSettingsStore(this) }
    val repository: XtuLawRepository by lazy {
        XtuLawRepository(
            context = this,
            db = database,
            settingsStore = settingsStore
        )
    }

    override fun onCreate() {
        super.onCreate()
        ReminderWorker.schedulePeriodic(this)
    }
}
