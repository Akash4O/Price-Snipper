package com.pricesniper.app.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "tracked_products")
data class TrackedProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val url: String,
    val storeId: String,
    val currentPrice: Double = 0.0,
    val targetPrice: Double,
    val lowestPriceFound: Double = 0.0,
    val bestStoreId: String = storeId,
    val quantity: Int = 1,
    val autoCodEnabled: Boolean = false,
    val onlyInStock: Boolean = true,
    val minSellerRating: Float = 0.0f,
    val sellerName: String = "",
    val sellerRating: Float = 0.0f,
    val inStock: Boolean = true,
    val orderAttempted: Boolean = false,
    val isActive: Boolean = true,
    val lastCheckedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "product_listings",
    foreignKeys = [
        ForeignKey(
            entity = TrackedProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("productId")]
)
data class ProductListingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val productId: Long,
    val storeId: String,
    val url: String,
    val lastPrice: Double = 0.0,
    val inStock: Boolean = true,
    val sellerName: String = "",
    val lastCheckedAt: Long = 0L
)

@Entity(
    tableName = "price_history",
    foreignKeys = [
        ForeignKey(
            entity = TrackedProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("productId"), Index("checkedAt")]
)
data class PriceHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val productId: Long,
    val storeId: String,
    val price: Double,
    val inStock: Boolean,
    val sellerName: String = "",
    val checkedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "order_attempts",
    indices = [Index("productId"), Index("timestamp")]
)
data class OrderAttemptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val productId: Long,
    val productTitle: String,
    val storeId: String,
    val status: String,
    val priceAtAttempt: Double,
    val quantity: Int,
    val totalAmount: Double,
    val message: String,
    val productUrl: String,
    val timestamp: Long = System.currentTimeMillis()
)
