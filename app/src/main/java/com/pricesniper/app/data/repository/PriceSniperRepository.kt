package com.pricesniper.app.data.repository

import com.pricesniper.app.data.local.AppDatabase
import com.pricesniper.app.data.local.OrderAttemptEntity
import com.pricesniper.app.data.local.PriceHistoryEntity
import com.pricesniper.app.data.local.ProductListingEntity
import com.pricesniper.app.data.local.TrackedProductEntity
import com.pricesniper.app.data.model.OrderStatus
import com.pricesniper.app.data.model.Store
import com.pricesniper.app.engine.scraper.ScrapeResult
import kotlinx.coroutines.flow.Flow
import java.util.Calendar

class PriceSniperRepository(private val db: AppDatabase) {

    val trackedProducts: Flow<List<TrackedProductEntity>> = db.trackedProductDao().observeAll()
    val allListings: Flow<List<ProductListingEntity>> = db.productListingDao().observeAll()
    val orderAttempts: Flow<List<OrderAttemptEntity>> = db.orderAttemptDao().observeAll()
    val recentPriceHistory: Flow<List<PriceHistoryEntity>> = db.priceHistoryDao().observeRecentAll()

    fun observePriceHistory(productId: Long): Flow<List<PriceHistoryEntity>> =
        db.priceHistoryDao().observeForProduct(productId)

    fun observeTodaySpend(): Flow<Double> =
        db.orderAttemptDao().observeSpendSince(startOfTodayMillis())

    suspend fun getTodaySpend(): Double =
        db.orderAttemptDao().getSpendSince(startOfTodayMillis())

    suspend fun getActiveProducts(): List<TrackedProductEntity> =
        db.trackedProductDao().getActiveProducts()

    suspend fun getProductById(id: Long): TrackedProductEntity? =
        db.trackedProductDao().getById(id)

    suspend fun getListingsForProduct(productId: Long): List<ProductListingEntity> =
        db.productListingDao().getForProduct(productId)

    suspend fun addProduct(
        title: String,
        url: String,
        store: Store,
        targetPrice: Double,
        quantity: Int,
        autoCodEnabled: Boolean,
        onlyInStock: Boolean,
        minSellerRating: Float,
        initialPrice: Double = 0.0,
        extraStoreUrls: List<Pair<Store, String>> = emptyList()
    ): Long {
        val cleanTitle = title.ifBlank { "${store.displayName} Product" }.trim()
        val id = db.trackedProductDao().insert(
            TrackedProductEntity(
                title = cleanTitle,
                url = url.trim(),
                storeId = store.id,
                currentPrice = initialPrice,
                targetPrice = targetPrice,
                lowestPriceFound = if (initialPrice > 0) initialPrice else 0.0,
                bestStoreId = store.id,
                quantity = quantity.coerceIn(1, 10),
                autoCodEnabled = autoCodEnabled,
                onlyInStock = onlyInStock,
                minSellerRating = minSellerRating.coerceIn(0f, 5f),
                inStock = true,
                orderAttempted = false,
                isActive = true,
                lastCheckedAt = if (initialPrice > 0) System.currentTimeMillis() else 0L
            )
        )
        if (initialPrice > 0) {
            db.priceHistoryDao().insert(
                PriceHistoryEntity(
                    productId = id,
                    storeId = store.id,
                    price = initialPrice,
                    inStock = true,
                    checkedAt = System.currentTimeMillis()
                )
            )
        }
        extraStoreUrls.forEach { (altStore, altUrl) ->
            if (altUrl.isNotBlank()) {
                db.productListingDao().insert(
                    ProductListingEntity(
                        productId = id,
                        storeId = altStore.id,
                        url = altUrl.trim()
                    )
                )
            }
        }
        return id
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

    suspend fun addListing(productId: Long, store: Store, url: String) {
        db.productListingDao().insert(
            ProductListingEntity(
                productId = productId,
                storeId = store.id,
                url = url.trim()
            )
        )
    }

    suspend fun deleteListing(listingId: Long) {
        db.productListingDao().deleteById(listingId)
    }

    suspend fun recordScrapeResult(
        product: TrackedProductEntity,
        store: Store,
        result: ScrapeResult,
        listingToUpdate: ProductListingEntity? = null
    ): TrackedProductEntity {
        val now = System.currentTimeMillis()
        if (result.success && result.currentPrice > 0.0) {
            db.priceHistoryDao().insert(
                PriceHistoryEntity(
                    productId = product.id,
                    storeId = store.id,
                    price = result.currentPrice,
                    inStock = result.inStock,
                    sellerName = result.sellerName,
                    checkedAt = now
                )
            )
        }

        if (listingToUpdate != null) {
            db.productListingDao().update(
                listingToUpdate.copy(
                    lastPrice = if (result.currentPrice > 0.0) result.currentPrice else listingToUpdate.lastPrice,
                    inStock = result.inStock,
                    sellerName = result.sellerName.ifBlank { listingToUpdate.sellerName },
                    lastCheckedAt = now
                )
            )
        }

        val effectivePrice = if (result.currentPrice > 0.0) result.currentPrice else product.currentPrice
        val isNewLower = result.success && result.currentPrice > 0.0 &&
            (product.lowestPriceFound <= 0.0 || result.currentPrice < product.lowestPriceFound)

        val shouldReplaceCurrent = listingToUpdate == null ||
            (result.success && result.currentPrice > 0.0 &&
                (product.currentPrice <= 0.0 || result.currentPrice < product.currentPrice))

        val updatedTitle = if (
            listingToUpdate == null &&
            result.productTitle.isNotBlank() &&
            (product.title.startsWith("http") || product.title.endsWith("Product"))
        ) {
            result.productTitle.take(120)
        } else {
            product.title
        }

        val updated = product.copy(
            title = updatedTitle,
            currentPrice = if (shouldReplaceCurrent) effectivePrice else product.currentPrice,
            lowestPriceFound = if (isNewLower) result.currentPrice else product.lowestPriceFound,
            bestStoreId = if (isNewLower || (shouldReplaceCurrent && listingToUpdate != null)) {
                store.id
            } else {
                product.bestStoreId
            },
            inStock = if (shouldReplaceCurrent) result.inStock else product.inStock,
            sellerName = if (shouldReplaceCurrent && result.sellerName.isNotBlank()) {
                result.sellerName
            } else {
                product.sellerName
            },
            sellerRating = if (shouldReplaceCurrent && result.sellerRating > 0f) {
                result.sellerRating
            } else {
                product.sellerRating
            },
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
                storeId = store.id,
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
