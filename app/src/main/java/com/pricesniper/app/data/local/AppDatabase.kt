package com.pricesniper.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        TrackedProductEntity::class,
        ProductListingEntity::class,
        PriceHistoryEntity::class,
        OrderAttemptEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun trackedProductDao(): TrackedProductDao
    abstract fun productListingDao(): ProductListingDao
    abstract fun priceHistoryDao(): PriceHistoryDao
    abstract fun orderAttemptDao(): OrderAttemptDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "price_sniper.db"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
        }
    }
}
