package com.example.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PolicyEntity::class,
        DailyUsageEntity::class,
        AppNetworkUsageEntity::class,
        PendingSyncEventEntity::class
    ],
    version = 5,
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

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE policies ADD COLUMN hideAppIcon INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE policies ADD COLUMN requirePinAfterBoot INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE policies ADD COLUMN blockPowerMenu INTEGER NOT NULL DEFAULT 1")
            }
        }

        fun getInstance(context: Context): GuardianDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    GuardianDatabase::class.java,
                    "shieldguard_guardian.db"
                )
                    .addMigrations(MIGRATION_3_4, MIGRATION_4_5)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
