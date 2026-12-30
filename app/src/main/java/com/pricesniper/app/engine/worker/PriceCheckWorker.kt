package com.pricesniper.app.engine.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.pricesniper.app.PriceSniperApp
import com.pricesniper.app.data.local.TrackedProductEntity
import com.pricesniper.app.data.model.OrderStatus
import com.pricesniper.app.data.model.Store
import com.pricesniper.app.engine.scraper.PriceScraperEngine
import com.pricesniper.app.notifications.NotificationHelper
import kotlinx.coroutines.delay

class PriceCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as PriceSniperApp
        val repo = app.repository
        val settings = app.settings.settings.value

        val specificProductId = inputData.getLong(KEY_PRODUCT_ID, -1L)
        val targets = if (specificProductId > 0L) {
            listOfNotNull(repo.getProductById(specificProductId))
        } else {
            repo.getActiveProducts()
        }

        if (targets.isEmpty()) return Result.success()

        for (item in targets) {
            checkSingleProduct(app, item, settings.maxDailySpendCap, settings.cancelCountdownSeconds)
            if (targets.size > 1) delay(900L)
        }

        return Result.success()
    }

    private suspend fun checkSingleProduct(
        app: PriceSniperApp,
        item: TrackedProductEntity,
        maxDailySpendCap: Double,
        countdownSeconds: Int
    ) {
        val repo = app.repository
        val primaryStore = Store.fromId(item.storeId)

        var bestUrl = item.url
        var bestStore = primaryStore
        var bestPrice = 0.0
        var bestInStock = false
        var bestRating = item.sellerRating

        val primaryResult = PriceScraperEngine.scrapeProduct(applicationContext, item.url, primaryStore)
        var updated = repo.recordScrapeResult(item, primaryStore, primaryResult, listingToUpdate = null)
        if (primaryResult.success && primaryResult.currentPrice > 0.0) {
            bestPrice = primaryResult.currentPrice
            bestInStock = primaryResult.inStock
            bestRating = if (primaryResult.sellerRating > 0f) primaryResult.sellerRating else bestRating
        }

        // Check any additional cross-store URLs attached to this tracked product
        val listings = repo.getListingsForProduct(item.id)
        for (listing in listings) {
            val altStore = Store.fromId(listing.storeId)
            val altRes = PriceScraperEngine.scrapeProduct(applicationContext, listing.url, altStore)
            updated = repo.recordScrapeResult(updated, altStore, altRes, listingToUpdate = listing)
            if (altRes.success && altRes.currentPrice > 0.0 && altRes.inStock) {
                if (bestPrice <= 0.0 || altRes.currentPrice < bestPrice) {
                    bestPrice = altRes.currentPrice
                    bestStore = altStore
                    bestUrl = listing.url
                    bestInStock = altRes.inStock
                    bestRating = if (altRes.sellerRating > 0f) altRes.sellerRating else bestRating
                }
            }
        }

        if (bestPrice <= 0.0) return

        val stockOk = !updated.onlyInStock || bestInStock
        if (!stockOk) {
            repo.logOrderAttempt(
                productId = updated.id,
                productTitle = updated.title,
                store = bestStore,
                status = OrderStatus.OUT_OF_STOCK,
                priceAtAttempt = bestPrice,
                quantity = updated.quantity,
                message = "Price checked (${NotificationHelper.formatInr(bestPrice)}), item out of stock",
                productUrl = bestUrl
            )
            return
        }

        val ratingOk = updated.minSellerRating <= 0f || bestRating <= 0f || bestRating >= updated.minSellerRating
        val hitTarget = bestPrice <= updated.targetPrice && ratingOk
        if (!hitTarget) return

        // Always record the price drop event
        repo.logOrderAttempt(
            productId = updated.id,
            productTitle = updated.title,
            store = bestStore,
            status = OrderStatus.PRICE_DROP,
            priceAtAttempt = bestPrice,
            quantity = updated.quantity,
            message = "Hit target ${NotificationHelper.formatInr(updated.targetPrice)} on ${bestStore.displayName}",
            productUrl = bestUrl
        )

        // Cooldown guard prevents duplicate triggers until user re-arms the item
        if (updated.orderAttempted) return

        if (!updated.autoCodEnabled) {
            repo.setOrderAttempted(updated.id, true)
            NotificationHelper.showTargetPriceHitNotification(
                context = applicationContext,
                productId = updated.id,
                productTitle = updated.title,
                productUrl = bestUrl,
                store = bestStore,
                currentPrice = bestPrice,
                targetPrice = updated.targetPrice,
                quantity = updated.quantity
            )
            return
        }

        // Verify Max Daily Spend Cap before triggering Auto-COD
        val orderTotal = bestPrice * updated.quantity
        val spentToday = repo.getTodaySpend()
        if (spentToday + orderTotal > maxDailySpendCap) {
            val remaining = (maxDailySpendCap - spentToday).coerceAtLeast(0.0)
            repo.logOrderAttempt(
                productId = updated.id,
                productTitle = updated.title,
                store = bestStore,
                status = OrderStatus.CAP_REACHED,
                priceAtAttempt = bestPrice,
                quantity = updated.quantity,
                message = "Blocked: order ${NotificationHelper.formatInr(orderTotal)} exceeds remaining daily cap ${NotificationHelper.formatInr(remaining)}",
                productUrl = bestUrl
            )
            NotificationHelper.showSpendCapBlockedNotification(
                context = applicationContext,
                productId = updated.id,
                productTitle = updated.title,
                orderTotal = orderTotal,
                capRemaining = remaining
            )
            return
        }

        // Set cooldown flag and fire the pre-order cancel countdown
        repo.setOrderAttempted(updated.id, true)
        PreOrderCountdownService.startCountdown(
            context = applicationContext,
            productId = updated.id,
            productTitle = updated.title,
            productUrl = bestUrl,
            store = bestStore,
            currentPrice = bestPrice,
            targetPrice = updated.targetPrice,
            quantity = updated.quantity,
            countdownSeconds = countdownSeconds,
            isTest = false
        )
    }

    companion object {
        const val KEY_PRODUCT_ID = "key_product_id"
    }
}
