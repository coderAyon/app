package com.example.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        PolicyEntity::class,
        DailyUsageEntity::class,
        AppNetworkUsageEntity::class,
        PendingSyncEventEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class GuardianDatabase : RoomDatabase() {
    abstract fun policyDao(): PolicyDao
    abstract fun dailyUsageDao(): DailyUsageDao
    abstract fun appNetworkUsageDao(): AppNetworkUsageDao
    abstract fun pendingSyncEventDao(): PendingSyncEventDao

    companion object {
        @Volatile
        private var instance: GuardianDatabase? = null

        fun getInstance(context: Context): GuardianDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    GuardianDatabase::class.java,
                    "shieldguard_guardian.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
