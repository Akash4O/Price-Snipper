package com.pricesniper.app.engine.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.pricesniper.app.PriceSniperApp
import com.pricesniper.app.data.local.StoreListingEntity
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
            checkUnifiedProduct(app, item, settings.maxDailySpendCap, settings.cancelCountdownSeconds)
            if (targets.size > 1) delay(800L)
        }

        return Result.success()
    }

    private suspend fun checkUnifiedProduct(
        app: PriceSniperApp,
        item: TrackedProductEntity,
        maxDailySpendCap: Double,
        countdownSeconds: Int
    ) {
        val repo = app.repository
        val listings = repo.getListingsForProduct(item.id)
        if (listings.isEmpty()) return

        val updatedListings = mutableListOf<StoreListingEntity>()
        for (listing in listings) {
            val store = Store.fromName(listing.storeName)
            val result = PriceScraperEngine.scrapeProduct(applicationContext, listing.productUrl, store)
            val saved = repo.recordListingScrapeResult(listing, result)
            updatedListings.add(saved)
            if (listings.size > 1) delay(450L)
        }

        // Update parent's lowestCurrentPrice, bestStore, and all-time low
        val refreshedParent = repo.refreshParentSummary(item.id) ?: return

        val eligibleListings = updatedListings.filter { listing ->
            val stockOk = !refreshedParent.onlyInStock || listing.inStock
            val ratingOk = refreshedParent.minSellerRating <= 0f ||
                listing.sellerRating <= 0f ||
                listing.sellerRating >= refreshedParent.minSellerRating
            listing.currentPrice > 0.0 &&
                listing.currentPrice <= refreshedParent.targetPrice &&
                stockOk &&
                ratingOk
        }

        // If nothing is eligible, log out-of-stock if a store met price while OOS
        if (eligibleListings.isEmpty()) {
            val oosHit = updatedListings.firstOrNull {
                it.currentPrice > 0.0 && it.currentPrice <= refreshedParent.targetPrice && !it.inStock
            }
            if (oosHit != null) {
                val oosStore = Store.fromName(oosHit.storeName)
                repo.logOrderAttempt(
                    productId = refreshedParent.id,
                    productTitle = refreshedParent.displayName,
                    store = oosStore,
                    status = OrderStatus.OUT_OF_STOCK,
                    priceAtAttempt = oosHit.currentPrice,
                    quantity = refreshedParent.quantity,
                    message = "${oosStore.displayName} hit ${NotificationHelper.formatInr(oosHit.currentPrice)} but is out of stock",
                    productUrl = oosHit.productUrl
                )
            }
            return
        }

        // Pick the single lowest-priced eligible store
        val winner = eligibleListings.minByOrNull { it.currentPrice } ?: return
        val winningStore = Store.fromName(winner.storeName)

        repo.logOrderAttempt(
            productId = refreshedParent.id,
            productTitle = refreshedParent.displayName,
            store = winningStore,
            status = OrderStatus.PRICE_DROP,
            priceAtAttempt = winner.currentPrice,
            quantity = refreshedParent.quantity,
            message = "Lowest eligible store: ${winningStore.displayName} at ${NotificationHelper.formatInr(winner.currentPrice)} (target ${NotificationHelper.formatInr(refreshedParent.targetPrice)})",
            productUrl = winner.productUrl
        )

        // Cooldown guard on the parent prevents duplicate orders across multiple stores
        if (refreshedParent.orderAttempted) return

        if (!refreshedParent.autoCodEnabled) {
            repo.setOrderAttempted(refreshedParent.id, true)
            NotificationHelper.showTargetPriceHitNotification(
                context = applicationContext,
                productId = refreshedParent.id,
                productTitle = refreshedParent.displayName,
                productUrl = winner.productUrl,
                store = winningStore,
                currentPrice = winner.currentPrice,
                targetPrice = refreshedParent.targetPrice,
                quantity = refreshedParent.quantity
            )
            return
        }

        // Verify Max Daily Spend Cap before starting Auto-COD countdown
        val orderTotal = winner.currentPrice * refreshedParent.quantity
        val spentToday = repo.getTodaySpend()
        if (spentToday + orderTotal > maxDailySpendCap) {
            val remaining = (maxDailySpendCap - spentToday).coerceAtLeast(0.0)
            repo.logOrderAttempt(
                productId = refreshedParent.id,
                productTitle = refreshedParent.displayName,
                store = winningStore,
                status = OrderStatus.CAP_REACHED,
                priceAtAttempt = winner.currentPrice,
                quantity = refreshedParent.quantity,
                message = "Blocked: ${winningStore.displayName} total ${NotificationHelper.formatInr(orderTotal)} exceeds remaining daily cap ${NotificationHelper.formatInr(remaining)}",
                productUrl = winner.productUrl
            )
            NotificationHelper.showSpendCapBlockedNotification(
                context = applicationContext,
                productId = refreshedParent.id,
                productTitle = refreshedParent.displayName,
                orderTotal = orderTotal,
                capRemaining = remaining
            )
            return
        }

        // Immediately mark orderAttempted = true on PARENT before launching countdown
        repo.setOrderAttempted(refreshedParent.id, true)
        PreOrderCountdownService.startCountdown(
            context = applicationContext,
            productId = refreshedParent.id,
            productTitle = refreshedParent.displayName,
            productUrl = winner.productUrl,
            store = winningStore,
            currentPrice = winner.currentPrice,
            targetPrice = refreshedParent.targetPrice,
            quantity = refreshedParent.quantity,
            countdownSeconds = countdownSeconds,
            isTest = false
        )
    }

    companion object {
        const val KEY_PRODUCT_ID = "key_product_id"
    }
}
