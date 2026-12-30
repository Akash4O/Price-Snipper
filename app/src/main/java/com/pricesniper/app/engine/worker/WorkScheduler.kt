package com.pricesniper.app.engine.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

object WorkScheduler {
    private const val PERIODIC_WORK_NAME = "price_sniper_periodic_check"
    private const val IMMEDIATE_WORK_NAME = "price_sniper_immediate_check"

    fun schedulePeriodicChecks(
        context: Context,
        intervalMinutes: Int,
        wifiOnly: Boolean
    ) {
        val safeMinutes = intervalMinutes.coerceAtLeast(15).toLong()
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(
                if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
            )
            .build()

        val request = PeriodicWorkRequestBuilder<PriceCheckWorker>(
            safeMinutes,
            TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
    }

    fun enqueueImmediateCheck(context: Context, productId: Long? = null) {
        val builder = OneTimeWorkRequestBuilder<PriceCheckWorker>()
        if (productId != null && productId > 0L) {
            builder.setInputData(workDataOf(PriceCheckWorker.KEY_PRODUCT_ID to productId))
        }
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(
                if (productId != null) "${IMMEDIATE_WORK_NAME}_$productId" else IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                builder.build()
            )
    }
}
