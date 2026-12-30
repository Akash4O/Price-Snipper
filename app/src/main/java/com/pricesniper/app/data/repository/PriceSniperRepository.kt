package com.pricesniper.app.data.repository

import com.pricesniper.app.data.local.AppDatabase
import com.pricesniper.app.data.local.OrderAttemptEntity
import com.pricesniper.app.data.local.PriceHistoryEntity
import com.pricesniper.app.data.local.StoreListingEntity
import com.pricesniper.app.data.local.TrackedProductEntity
import com.pricesniper.app.data.model.OrderStatus
import com.pricesniper.app.data.model.Store
import com.pricesniper.app.engine.scraper.ScrapeResult
import kotlinx.coroutines.flow.Flow
import java.util.Calendar

data class StoreMatchDraft(
    val store: Store,
    val matchedTitle: String,
    val productUrl: String,
    val currentPrice: Double = 0.0,
    val inStock: Boolean = true
)

class PriceSniperRepository(private val db: AppDatabase) {

    val trackedProducts: Flow<List<TrackedProductEntity>> = db.trackedProductDao().observeAll()
    val allListings: Flow<List<StoreListingEntity>> = db.storeListingDao().observeAll()
    val orderAttempts: Flow<List<OrderAttemptEntity>> = db.orderAttemptDao().observeAll()
    val recentPriceHistory: Flow<List<PriceHistoryEntity>> = db.priceHistoryDao().observeRecentAll()

    fun observeTodaySpend(): Flow<Double> =
        db.orderAttemptDao().observeSpendSince(startOfTodayMillis())

    suspend fun getTodaySpend(): Double =
        db.orderAttemptDao().getSpendSince(startOfTodayMillis())

    suspend fun getActiveProducts(): List<TrackedProductEntity> =
        db.trackedProductDao().getActiveProducts()

    suspend fun getProductById(id: Long): TrackedProductEntity? =
        db.trackedProductDao().getById(id)

    suspend fun getListingsForProduct(productId: Long): List<StoreListingEntity> =
        db.storeListingDao().getForProduct(productId)

    /**
     * Inserts a unified parent TrackedProductEntity linked to 1 or more StoreListingEntity rows.
     */
    suspend fun addUnifiedProduct(
        displayName: String,
        searchQuery: String,
        targetPrice: Double,
        quantity: Int,
        autoCodEnabled: Boolean,
        onlyInStock: Boolean,
        minSellerRating: Float,
        listings: List<StoreMatchDraft>
    ): Long {
        val validListings = listings.filter { it.productUrl.isNotBlank() }
        val cheapest = validListings
            .filter { it.currentPrice > 0.0 && it.inStock }
            .minByOrNull { it.currentPrice }
        val now = System.currentTimeMillis()

        val productId = db.trackedProductDao().insert(
            TrackedProductEntity(
                displayName = displayName.trim().ifBlank { searchQuery.trim().ifBlank { "Tracked Product" } },
                searchQuery = searchQuery.trim(),
                targetPrice = targetPrice,
                quantity = quantity.coerceIn(1, 10),
                autoCodEnabled = autoCodEnabled,
                onlyInStock = onlyInStock,
                minSellerRating = minSellerRating.coerceIn(0f, 5f),
                lowestCurrentPrice = cheapest?.currentPrice ?: 0.0,
                bestStore = cheapest?.store?.name ?: validListings.firstOrNull()?.store?.name.orEmpty(),
                lowestPriceFound = cheapest?.currentPrice ?: 0.0,
                orderAttempted = false,
                isActive = true,
                lastCheckedAt = if (cheapest != null) now else 0L,
                createdAt = now
            )
        )

        for (draft in validListings) {
            val listingId = db.storeListingDao().insert(
                StoreListingEntity(
                    productId = productId,
                    storeName = draft.store.name,
                    matchedTitle = draft.matchedTitle.ifBlank { displayName }.take(140),
                    productUrl = draft.productUrl.trim(),
                    currentPrice = draft.currentPrice,
                    inStock = draft.inStock,
                    lastCheckedAt = if (draft.currentPrice > 0.0) now else 0L
                )
            )
            if (draft.currentPrice > 0.0) {
                db.priceHistoryDao().insert(
                    PriceHistoryEntity(
                        productId = productId,
                        storeListingId = listingId,
                        storeName = draft.store.name,
                        price = draft.currentPrice,
                        inStock = draft.inStock,
                        checkedAt = now
                    )
                )
            }
        }
        return productId
    }

    suspend fun updateProduct(product: TrackedProductEntity) {
        db.trackedProductDao().update(product)
    }

    suspend fun deleteProduct(product: TrackedProductEntity) {
        db.trackedProductDao().delete(product)
    }

    suspend fun setAutoCodEnabled(productId: Long, enabled: Boolean) {
        db.trackedProductDao().setAutoCodEnabled(productId, enabled)
    }

    suspend fun rearmProduct(productId: Long) {
        db.trackedProductDao().setOrderAttempted(productId, false)
    }

    suspend fun setOrderAttempted(productId: Long, attempted: Boolean) {
        db.trackedProductDao().setOrderAttempted(productId, attempted)
    }

    suspend fun markOrderCompleted(productId: Long) {
        db.trackedProductDao().markOrderCompleted(productId)
    }

    suspend fun upsertStoreListing(
        productId: Long,
        store: Store,
        productUrl: String,
        matchedTitle: String = ""
    ) {
        val existing = db.storeListingDao().getForProduct(productId)
            .firstOrNull { it.storeName.equals(store.name, ignoreCase = true) }
        if (existing != null) {
            db.storeListingDao().update(
                existing.copy(
                    productUrl = productUrl.trim(),
                    matchedTitle = matchedTitle.ifBlank { existing.matchedTitle }
                )
            )
        } else {
            db.storeListingDao().insert(
                StoreListingEntity(
                    productId = productId,
                    storeName = store.name,
                    matchedTitle = matchedTitle.ifBlank { "${store.displayName} listing" },
                    productUrl = productUrl.trim()
                )
            )
        }
    }

    suspend fun deleteListing(listingId: Long) {
        db.storeListingDao().deleteById(listingId)
    }

    suspend fun recordListingScrapeResult(
        listing: StoreListingEntity,
        result: ScrapeResult
    ): StoreListingEntity {
        val now = System.currentTimeMillis()
        if (result.success && result.currentPrice > 0.0) {
            db.priceHistoryDao().insert(
                PriceHistoryEntity(
                    productId = listing.productId,
                    storeListingId = listing.id,
                    storeName = listing.storeName,
                    price = result.currentPrice,
                    inStock = result.inStock,
                    sellerName = result.sellerName,
                    checkedAt = now
                )
            )
        }
        val updated = listing.copy(
            matchedTitle = if (
                result.productTitle.isNotBlank() &&
                (listing.matchedTitle.isBlank() || listing.matchedTitle.startsWith("http") || listing.matchedTitle.endsWith("listing"))
            ) {
                result.productTitle.take(140)
            } else {
                listing.matchedTitle
            },
            currentPrice = if (result.success && result.currentPrice > 0.0) result.currentPrice else listing.currentPrice,
            inStock = if (result.success || !result.errorMessage.contains("Timed out", ignoreCase = true)) result.inStock else listing.inStock,
            sellerName = result.sellerName.ifBlank { listing.sellerName },
            sellerRating = if (result.sellerRating > 0f) result.sellerRating else listing.sellerRating,
            lastCheckedAt = now
        )
        db.storeListingDao().update(updated)
        return updated
    }

    /**
     * Recomputes parent product's lowestCurrentPrice, bestStore, lowestPriceFound, and lastCheckedAt
     * from all linked StoreListingEntity rows.
     */
    suspend fun refreshParentSummary(productId: Long): TrackedProductEntity? {
        val parent = db.trackedProductDao().getById(productId) ?: return null
        val allListings = db.storeListingDao().getForProduct(productId)
        val now = System.currentTimeMillis()

        val inStockWithPrice = allListings.filter { it.inStock && it.currentPrice > 0.0 }
        val anyWithPrice = allListings.filter { it.currentPrice > 0.0 }
        val best = inStockWithPrice.minByOrNull { it.currentPrice }
            ?: anyWithPrice.minByOrNull { it.currentPrice }

        val lowestNow = best?.currentPrice ?: 0.0
        val newAllTimeLow = when {
            lowestNow > 0.0 && (parent.lowestPriceFound <= 0.0 || lowestNow < parent.lowestPriceFound) -> lowestNow
            else -> parent.lowestPriceFound
        }

        val updated = parent.copy(
            lowestCurrentPrice = lowestNow,
            bestStore = best?.storeName ?: parent.bestStore,
            lowestPriceFound = newAllTimeLow,
            lastCheckedAt = now
        )
        db.trackedProductDao().update(updated)
        return updated
    }

    suspend fun logOrderAttempt(
        productId: Long,
        productTitle: String,
        store: Store,
        status: OrderStatus,
        priceAtAttempt: Double,
        quantity: Int,
        message: String,
        productUrl: String
    ): Long {
        return db.orderAttemptDao().insert(
            OrderAttemptEntity(
                productId = productId,
                productTitle = productTitle,
                storeName = store.name,
                status = status.name,
                priceAtAttempt = priceAtAttempt,
                quantity = quantity,
                totalAmount = priceAtAttempt * quantity,
                message = message,
                productUrl = productUrl,
                timestamp = System.currentTimeMillis()
            )
        )
    }

    suspend fun clearLogs() {
        db.orderAttemptDao().clearAll()
    }

    private fun startOfTodayMillis(): Long {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }
}
