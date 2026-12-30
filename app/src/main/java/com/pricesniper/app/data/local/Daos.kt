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
interface StoreListingDao {
    @Query("SELECT * FROM store_listings WHERE productId = :productId ORDER BY CASE WHEN currentPrice > 0 AND inStock = 1 THEN currentPrice ELSE 99999999 END ASC")
    suspend fun getForProduct(productId: Long): List<StoreListingEntity>

    @Query("SELECT * FROM store_listings ORDER BY CASE WHEN currentPrice > 0 AND inStock = 1 THEN currentPrice ELSE 99999999 END ASC")
    fun observeAll(): Flow<List<StoreListingEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(listing: StoreListingEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(listings: List<StoreListingEntity>)

    @Update
    suspend fun update(listing: StoreListingEntity)

    @Query("DELETE FROM store_listings WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface PriceHistoryDao {
    @Query("SELECT * FROM price_history WHERE productId = :productId ORDER BY checkedAt DESC LIMIT 200")
    fun observeForProduct(productId: Long): Flow<List<PriceHistoryEntity>>

    @Query("SELECT * FROM price_history WHERE storeListingId = :storeListingId ORDER BY checkedAt DESC LIMIT 120")
    fun observeForListing(storeListingId: Long): Flow<List<PriceHistoryEntity>>

    @Query("SELECT * FROM price_history ORDER BY checkedAt DESC LIMIT 400")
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
