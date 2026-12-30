package com.pricesniper.app.engine.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.pricesniper.app.PriceSniperApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class OrderActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as PriceSniperApp
        when (intent.action) {
            ACTION_CANCEL_AUTO_ORDER -> {
                val productId = intent.getLongExtra(EXTRA_PRODUCT_ID, -1L)
                val isTest = intent.getBooleanExtra(EXTRA_IS_TEST, false)
                app.settings.markCancelRequested(productId)

                val stopIntent = Intent(context, PreOrderCountdownService::class.java).apply {
                    action = PreOrderCountdownService.ACTION_CANCEL
                    putExtra(PreOrderCountdownService.EXTRA_PRODUCT_ID, productId)
                    putExtra(PreOrderCountdownService.EXTRA_IS_TEST, isTest)
                }
                runCatching {
                    context.startService(stopIntent)
                }
            }
            ACTION_REARM_PRODUCT -> {
                val productId = intent.getLongExtra(EXTRA_PRODUCT_ID, -1L)
                if (productId > 0L) {
                    val pending = goAsync()
                    CoroutineScope(Dispatchers.IO).launch {
                        runCatching { app.repository.rearmProduct(productId) }
                        pending.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_CANCEL_AUTO_ORDER = "com.pricesniper.app.ACTION_CANCEL_AUTO_ORDER"
        const val ACTION_REARM_PRODUCT = "com.pricesniper.app.ACTION_REARM_PRODUCT"
        const val EXTRA_PRODUCT_ID = "extra_product_id"
        const val EXTRA_IS_TEST = "extra_is_test"
    }
}
