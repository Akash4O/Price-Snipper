package com.pricesniper.app

import android.app.Application
import com.pricesniper.app.data.local.AppDatabase
import com.pricesniper.app.data.prefs.AppSettings
import com.pricesniper.app.data.repository.PriceSniperRepository
import com.pricesniper.app.engine.worker.WorkScheduler
import com.pricesniper.app.notifications.NotificationHelper

class PriceSniperApp : Application() {

    lateinit var database: AppDatabase
        private set
    lateinit var repository: PriceSniperRepository
        private set
    lateinit var settings: AppSettings
        private set

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.getInstance(this)
        repository = PriceSniperRepository(database)
        settings = AppSettings(this)

        NotificationHelper.createChannels(this)

        val currentSettings = settings.settings.value
        WorkScheduler.schedulePeriodicChecks(
            context = this,
            intervalMinutes = currentSettings.pollingIntervalMinutes,
            wifiOnly = currentSettings.wifiOnly
        )
    }
}
