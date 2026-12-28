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
    version = 20,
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

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE policies ADD COLUMN dnsFilterEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE policies ADD COLUMN blockSocialWeb INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE policies ADD COLUMN blockAdultDomains INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE policies ADD COLUMN blockedDomainsCsv TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE policies ADD COLUMN doomscrollGuardEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE policies ADD COLUMN mindfulBreakUntilMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE policies ADD COLUMN schedulesJson TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE daily_usage ADD COLUMN doomscrollBursts INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE policies ADD COLUMN deviceManufacturer TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE policies ADD COLUMN deviceModel TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE policies ADD COLUMN productName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE policies ADD COLUMN androidVersion TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE policies ADD COLUMN phoneFinish TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE policies ADD COLUMN devicePhotoBase64 TEXT NOT NULL DEFAULT ''")
            }
        }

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

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE policies ADD COLUMN lockUpdatedAt INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE policies ADD COLUMN hideAppMode TEXT NOT NULL DEFAULT 'VISIBLE'")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE policies ADD COLUMN protectionEnabled INTEGER NOT NULL DEFAULT 1")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE policies ADD COLUMN parentNickname TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE policies ADD COLUMN parentAvatarBase64 TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE policies ADD COLUMN perAppReelsLimitsJson TEXT NOT NULL DEFAULT '{}'")
                db.execSQL("ALTER TABLE daily_usage ADD COLUMN appReelsCountsJson TEXT NOT NULL DEFAULT '{}'")
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE policies ADD COLUMN perAppTempUnlockUntilJson TEXT NOT NULL DEFAULT '{}'")
            }
        }

        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE policies ADD COLUMN lockSequence INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE policies ADD COLUMN childSetupComplete INTEGER NOT NULL DEFAULT 1")
            }
        }

        private val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE policies ADD COLUMN studyModeBlockedPackagesCsv TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE policies ADD COLUMN doomscrollReelsThreshold INTEGER NOT NULL DEFAULT 20")
                db.execSQL("ALTER TABLE policies ADD COLUMN prayerRemindersConfig TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE policies ADD COLUMN perAppTimeLimitsMinutesJson TEXT NOT NULL DEFAULT '{}'")
            }
        }

        private val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE policies ADD COLUMN cutSocialInternetPackagesCsv TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE policies ADD COLUMN youtubeStudyModeEnabled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE policies ADD COLUMN examModeEnabled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE policies ADD COLUMN examDateMs INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE policies ADD COLUMN browserStudyModeEnabled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE policies ADD COLUMN antiBypassGuardEnabled INTEGER NOT NULL DEFAULT 1")
            }
        }

        private val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE daily_usage ADD COLUMN appUsageMsJson TEXT NOT NULL DEFAULT '{}'")
            }
        }

        @Volatile
        private var personalInstance: GuardianDatabase? = null

        fun getInstance(context: Context, personal: Boolean = false): GuardianDatabase {
            if (personal) return synchronized(this) {
                personalInstance ?: buildDatabase(context, "shieldguard_personal.db").also { personalInstance = it }
            }
            return instance ?: synchronized(this) {
                instance ?: buildDatabase(context, "shieldguard_guardian.db").also { instance = it }
            }
        }

        private fun buildDatabase(context: Context, fileName: String): GuardianDatabase =
            Room.databaseBuilder(context.applicationContext, GuardianDatabase::class.java, fileName)
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11,
                        MIGRATION_11_12,
                        MIGRATION_12_13,
                        MIGRATION_13_14,
                        MIGRATION_14_15,
                        MIGRATION_15_16,
                        MIGRATION_16_17,
                        MIGRATION_17_18,
                        MIGRATION_18_19,
                        MIGRATION_19_20
                    )
                    .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                    .build()
    }
}
