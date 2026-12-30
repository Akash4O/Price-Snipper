package com.pricesniper.app.engine.worker

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.pricesniper.app.PriceSniperApp
import com.pricesniper.app.data.model.OrderStatus
import com.pricesniper.app.data.model.Store
import com.pricesniper.app.notifications.NotificationHelper
import com.pricesniper.app.ui.WebViewActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class PreOrderCountdownService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var countdownJob: Job? = null
    private var cancelled = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as PriceSniperApp
        if (intent?.action == ACTION_CANCEL) {
            val productId = intent.getLongExtra(EXTRA_PRODUCT_ID, -1L)
            val isTest = intent.getBooleanExtra(EXTRA_IS_TEST, false)
            cancelled = true
            countdownJob?.cancel()
            if (!isTest && productId > 0L) {
                serviceScope.launch(Dispatchers.IO) {
                    val product = app.repository.getProductById(productId)
                    if (product != null) {
                        val store = Store.fromName(product.bestStore)
                        val winningUrl = app.repository.getListingsForProduct(product.id)
                            .firstOrNull { it.storeName.equals(product.bestStore, ignoreCase = true) }
                            ?.productUrl.orEmpty()
                        app.repository.logOrderAttempt(
                            productId = product.id,
                            productTitle = product.displayName,
                            store = store,
                            status = OrderStatus.CANCELLED_BY_USER,
                            priceAtAttempt = product.lowestCurrentPrice,
                            quantity = product.quantity,
                            message = "Cancelled during pre-order countdown notification",
                            productUrl = winningUrl
                        )
                    }
                    app.settings.clearCancelRequested(productId)
                }
            }
            NotificationHelper.showOrderResultNotification(
                context = this,
                productId = if (productId > 0) productId else 999L,
                title = if (isTest) "Test Countdown Cancelled" else "Auto-COD Cancelled",
                body = "Order was aborted before checkout started.",
                isSuccess = false
            )
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val productId = intent?.getLongExtra(EXTRA_PRODUCT_ID, -1L) ?: -1L
        val productTitle = intent?.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Tracked Product" }
        val productUrl = intent?.getStringExtra(EXTRA_URL).orEmpty()
        val store = Store.fromId(intent?.getStringExtra(EXTRA_STORE_ID).orEmpty())
        val currentPrice = intent?.getDoubleExtra(EXTRA_PRICE, 0.0) ?: 0.0
        val targetPrice = intent?.getDoubleExtra(EXTRA_TARGET_PRICE, 0.0) ?: 0.0
        val quantity = intent?.getIntExtra(EXTRA_QUANTITY, 1) ?: 1
        val countdownSeconds = (intent?.getIntExtra(EXTRA_COUNTDOWN_SECONDS, 10) ?: 10).coerceIn(3, 60)
        val isTest = intent?.getBooleanExtra(EXTRA_IS_TEST, false) ?: false

        cancelled = false
        app.settings.clearCancelRequested(productId)

        val initialNotif = NotificationHelper.buildCountdownNotification(
            context = this,
            productId = productId,
            productTitle = productTitle,
            store = store,
            totalAmount = currentPrice * quantity,
            quantity = quantity,
            secondsLeft = countdownSeconds,
            isTest = isTest
        )
        startForegroundCompat(initialNotif)

        countdownJob?.cancel()
        countdownJob = serviceScope.launch {
            for (sec in countdownSeconds downTo 1) {
                if (cancelled || app.settings.isCancelRequested(productId)) {
                    cancelled = true
                    break
                }
                val notif = NotificationHelper.buildCountdownNotification(
                    context = this@PreOrderCountdownService,
                    productId = productId,
                    productTitle = productTitle,
                    store = store,
                    totalAmount = currentPrice * quantity,
                    quantity = quantity,
                    secondsLeft = sec,
                    isTest = isTest
                )
                startForegroundCompat(notif)
                delay(1000L)
            }

            if (!cancelled && !app.settings.isCancelRequested(productId)) {
                if (isTest) {
                    NotificationHelper.showOrderResultNotification(
                        context = this@PreOrderCountdownService,
                        productId = productId,
                        title = "Test Countdown Completed",
                        body = "Guardrail verified! No real order was placed.",
                        isSuccess = true
                    )
                } else {
                    // Post urgent full-screen intent notification + attempt direct launch
                    NotificationHelper.showLaunchAutoCodNotification(
                        context = this@PreOrderCountdownService,
                        productId = productId,
                        productTitle = productTitle,
                        productUrl = productUrl,
                        store = store,
                        price = currentPrice,
                        targetPrice = targetPrice,
                        quantity = quantity
                    )
                    runCatching {
                        val checkoutIntent = WebViewActivity.createAutoCodIntent(
                            context = this@PreOrderCountdownService,
                            productId = productId,
                            productTitle = productTitle,
                            productUrl = productUrl,
                            store = store,
                            currentPrice = currentPrice,
                            targetPrice = targetPrice,
                            quantity = quantity
                        )
                        startActivity(checkoutIntent)
                    }
                }
            }
            app.settings.clearCancelRequested(productId)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun startForegroundCompat(notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onDestroy() {
        countdownJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val NOTIFICATION_ID = 7701
        const val ACTION_START = "com.pricesniper.app.COUNTDOWN_START"
        const val ACTION_CANCEL = "com.pricesniper.app.COUNTDOWN_CANCEL"

        const val EXTRA_PRODUCT_ID = "extra_product_id"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_URL = "extra_url"
        const val EXTRA_STORE_ID = "extra_store_id"
        const val EXTRA_PRICE = "extra_price"
        const val EXTRA_TARGET_PRICE = "extra_target_price"
        const val EXTRA_QUANTITY = "extra_quantity"
        const val EXTRA_COUNTDOWN_SECONDS = "extra_countdown_seconds"
        const val EXTRA_IS_TEST = "extra_is_test"

        fun startCountdown(
            context: Context,
            productId: Long,
            productTitle: String,
            productUrl: String,
            store: Store,
            currentPrice: Double,
            targetPrice: Double,
            quantity: Int,
            countdownSeconds: Int,
            isTest: Boolean = false
        ) {
            val intent = Intent(context, PreOrderCountdownService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_PRODUCT_ID, productId)
                putExtra(EXTRA_TITLE, productTitle)
                putExtra(EXTRA_URL, productUrl)
                putExtra(EXTRA_STORE_ID, store.id)
                putExtra(EXTRA_PRICE, currentPrice)
                putExtra(EXTRA_TARGET_PRICE, targetPrice)
                putExtra(EXTRA_QUANTITY, quantity)
                putExtra(EXTRA_COUNTDOWN_SECONDS, countdownSeconds)
                putExtra(EXTRA_IS_TEST, isTest)
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
