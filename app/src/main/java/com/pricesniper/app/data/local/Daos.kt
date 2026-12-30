package com.pricesniper.app.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackedProductDao {
    @Query("SELECT * FROM tracked_products ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<TrackedProductEntity>>

    @Query("SELECT * FROM tracked_products WHERE isActive = 1 ORDER BY createdAt DESC")
    suspend fun getActiveProducts(): List<TrackedProductEntity>

    @Query("SELECT * FROM tracked_products WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TrackedProductEntity?

    @Query("SELECT * FROM tracked_products WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<TrackedProductEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(product: TrackedProductEntity): Long

    @Update
    suspend fun update(product: TrackedProductEntity)

    @Delete
    suspend fun delete(product: TrackedProductEntity)

    @Query("UPDATE tracked_products SET autoCodEnabled = :enabled WHERE id = :id")
    suspend fun setAutoCodEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE tracked_products SET orderAttempted = :attempted WHERE id = :id")
    suspend fun setOrderAttempted(id: Long, attempted: Boolean)

    @Query("UPDATE tracked_products SET autoCodEnabled = 0, orderAttempted = 1 WHERE id = :id")
    suspend fun markOrderCompleted(id: Long)
}

@Dao
interface ProductListingDao {
    @Query("SELECT * FROM product_listings WHERE productId = :productId")
    suspend fun getForProduct(productId: Long): List<ProductListingEntity>

    @Query("SELECT * FROM product_listings")
    fun observeAll(): Flow<List<ProductListingEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(listing: ProductListingEntity): Long

    @Update
    suspend fun update(listing: ProductListingEntity)

    @Query("DELETE FROM product_listings WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface PriceHistoryDao {
    @Query("SELECT * FROM price_history WHERE productId = :productId ORDER BY checkedAt DESC LIMIT 120")
    fun observeForProduct(productId: Long): Flow<List<PriceHistoryEntity>>

    @Query("SELECT * FROM price_history ORDER BY checkedAt DESC LIMIT 250")
    fun observeRecentAll(): Flow<List<PriceHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(snapshot: PriceHistoryEntity): Long

    @Query("DELETE FROM price_history WHERE checkedAt < :olderThan")
    suspend fun pruneOlderThan(olderThan: Long)
}

@Dao
interface OrderAttemptDao {
    @Query("SELECT * FROM order_attempts ORDER BY timestamp DESC LIMIT 200")
    fun observeAll(): Flow<List<OrderAttemptEntity>>

    @Query(
        "SELECT COALESCE(SUM(totalAmount), 0.0) FROM order_attempts " +
            "WHERE status = 'SUCCESS' AND timestamp >= :startOfDayMillis"
    )
    suspend fun getSpendSince(startOfDayMillis: Long): Double

    @Query(
        "SELECT COALESCE(SUM(totalAmount), 0.0) FROM order_attempts " +
            "WHERE status = 'SUCCESS' AND timestamp >= :startOfDayMillis"
    )
    fun observeSpendSince(startOfDayMillis: Long): Flow<Double>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(attempt: OrderAttemptEntity): Long

    @Query("DELETE FROM order_attempts")
    suspend fun clearAll()
}
