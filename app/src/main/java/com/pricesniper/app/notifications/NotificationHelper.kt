package com.pricesniper.app.notifications

import android.Manifest
import android.app.Notification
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
import com.pricesniper.app.R
import com.pricesniper.app.data.model.Store
import com.pricesniper.app.engine.worker.OrderActionReceiver
import com.pricesniper.app.ui.MainActivity
import com.pricesniper.app.ui.WebViewActivity
import java.text.NumberFormat
import java.util.Locale

object NotificationHelper {
    const val CHANNEL_PRICE_ALERTS = "price_sniper_price_alerts"
    const val CHANNEL_COUNTDOWN = "price_sniper_countdown"
    const val CHANNEL_URGENT = "price_sniper_urgent"

    private val inrFormat: NumberFormat
        get() = NumberFormat.getNumberInstance(Locale("en", "IN")).apply {
            maximumFractionDigits = 0
        }

    fun formatInr(amount: Double): String = "₹${inrFormat.format(amount)}"

    fun createChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val priceChannel = NotificationChannel(
            CHANNEL_PRICE_ALERTS,
            "Price Drop Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Notifies when a tracked item drops below your target price"
        }

        val countdownChannel = NotificationChannel(
            CHANNEL_COUNTDOWN,
            "Auto-COD Countdown",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Pre-order safety countdown with Cancel Order action"
            enableVibration(true)
        }

        val urgentChannel = NotificationChannel(
            CHANNEL_URGENT,
            "Urgent Checkout Actions",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "CAPTCHA, OTP, and Auto-COD execution alerts"
            enableVibration(true)
        }

        manager.createNotificationChannels(listOf(priceChannel, countdownChannel, urgentChannel))
    }

    fun canPostNotifications(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun buildCountdownNotification(
        context: Context,
        productId: Long,
        productTitle: String,
        store: Store,
        totalAmount: Double,
        quantity: Int,
        secondsLeft: Int,
        isTest: Boolean = false
    ): Notification {
        val cancelIntent = Intent(context, OrderActionReceiver::class.java).apply {
            action = OrderActionReceiver.ACTION_CANCEL_AUTO_ORDER
            putExtra(OrderActionReceiver.EXTRA_PRODUCT_ID, productId)
            putExtra(OrderActionReceiver.EXTRA_IS_TEST, isTest)
        }
        val cancelPendingIntent = PendingIntent.getBroadcast(
            context,
            (productId.toInt() * 31) + 1001,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val openMainIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            productId.toInt() + 10,
            openMainIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val label = if (isTest) "[TEST] " else ""
        return NotificationCompat.Builder(context, CHANNEL_COUNTDOWN)
            .setSmallIcon(R.drawable.ic_sniper_notif)
            .setContentTitle("${label}Auto-COD in ${secondsLeft}s — ${formatInr(totalAmount)}")
            .setContentText("$productTitle (x$quantity) on ${store.displayName}")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "Executing Cash on Delivery for $productTitle (x$quantity) at ${formatInr(totalAmount)} " +
                        "on ${store.displayName} in ${secondsLeft}s. Tap Cancel Order to abort."
                )
            )
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, (secondsLeft * 10).coerceIn(0, 100), false)
            .setContentIntent(contentIntent)
            .addAction(0, "CANCEL ORDER", cancelPendingIntent)
            .build()
    }

    fun showTargetPriceHitNotification(
        context: Context,
        productId: Long,
        productTitle: String,
        productUrl: String,
        store: Store,
        currentPrice: Double,
        targetPrice: Double,
        quantity: Int
    ) {
        if (!canPostNotifications(context)) return

        val checkoutIntent = WebViewActivity.createBrowseIntent(
            context = context,
            url = productUrl,
            title = productTitle,
            storeId = store.id
        )
        val pendingIntent = PendingIntent.getActivity(
            context,
            (productId.toInt() * 31) + 2002,
            checkoutIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_PRICE_ALERTS)
            .setSmallIcon(R.drawable.ic_sniper_notif)
            .setContentTitle("Target Price Hit! ${formatInr(currentPrice)} on ${store.displayName}")
            .setContentText("$productTitle dropped below ${formatInr(targetPrice)}")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "$productTitle is now ${formatInr(currentPrice)} (target ${formatInr(targetPrice)}, qty $quantity) " +
                        "on ${store.displayName}. Tap to open in-app checkout."
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .addAction(0, "OPEN CHECKOUT", pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(20000 + productId.toInt(), notification)
        }
    }

    fun showLaunchAutoCodNotification(
        context: Context,
        productId: Long,
        productTitle: String,
        productUrl: String,
        store: Store,
        price: Double,
        targetPrice: Double,
        quantity: Int
    ) {
        if (!canPostNotifications(context)) return

        val intent = WebViewActivity.createAutoCodIntent(
            context = context,
            productId = productId,
            productTitle = productTitle,
            productUrl = productUrl,
            store = store,
            currentPrice = price,
            targetPrice = targetPrice,
            quantity = quantity
        )
        val pendingIntent = PendingIntent.getActivity(
            context,
            (productId.toInt() * 31) + 3003,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_URGENT)
            .setSmallIcon(R.drawable.ic_sniper_notif)
            .setContentTitle("Launching Auto-COD — ${formatInr(price * quantity)}")
            .setContentText("$productTitle on ${store.displayName}")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setFullScreenIntent(pendingIntent, true)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .addAction(0, "OPEN LIVE VIEW", pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(30000 + productId.toInt(), notification)
        }
    }

    fun showCaptchaNeededNotification(
        context: Context,
        productId: Long,
        productTitle: String,
        productUrl: String,
        store: Store,
        totalAmount: Double,
        reason: String
    ) {
        if (!canPostNotifications(context)) return

        val resumeIntent = Intent(context, WebViewActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(WebViewActivity.EXTRA_URL, productUrl)
            putExtra(WebViewActivity.EXTRA_TITLE, productTitle)
            putExtra(WebViewActivity.EXTRA_STORE_ID, store.id)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            (productId.toInt() * 31) + 4004,
            resumeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_URGENT)
            .setSmallIcon(R.drawable.ic_sniper_notif)
            .setContentTitle("Action Needed: Solve CAPTCHA to finish your ${formatInr(totalAmount)} order")
            .setContentText("$reason on ${store.displayName} — $productTitle")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "Auto-COD paused before clicking Place Order for $productTitle (${formatInr(totalAmount)}). " +
                        "Reason: $reason. Tap to complete verification manually."
                )
            )
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(40000 + productId.toInt(), notification)
        }
    }

    fun showOrderResultNotification(
        context: Context,
        productId: Long,
        title: String,
        body: String,
        isSuccess: Boolean
    ) {
        if (!canPostNotifications(context)) return

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            (productId.toInt() * 31) + 5005,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, if (isSuccess) CHANNEL_URGENT else CHANNEL_PRICE_ALERTS)
            .setSmallIcon(R.drawable.ic_sniper_notif)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(50000 + productId.toInt(), notification)
        }
    }

    fun showSpendCapBlockedNotification(
        context: Context,
        productId: Long,
        productTitle: String,
        orderTotal: Double,
        capRemaining: Double
    ) {
        if (!canPostNotifications(context)) return

        val notification = NotificationCompat.Builder(context, CHANNEL_PRICE_ALERTS)
            .setSmallIcon(R.drawable.ic_sniper_notif)
            .setContentTitle("Auto-COD Blocked — Daily Spend Cap")
            .setContentText("$productTitle (${formatInr(orderTotal)}) exceeds remaining ${formatInr(capRemaining)}")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(60000 + productId.toInt(), notification)
        }
    }
}
