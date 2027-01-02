package com.bumbuhabang.kossaku.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.bumbuhabang.kossaku.data.model.CustomMenuItem
import com.bumbuhabang.kossaku.data.model.MonthlyBudget
import com.bumbuhabang.kossaku.data.model.SavingsTarget
import com.bumbuhabang.kossaku.data.model.Transaction
import com.bumbuhabang.kossaku.data.model.UserAccount

@Database(
    entities = [
        UserAccount::class,
        Transaction::class,
        MonthlyBudget::class,
        SavingsTarget::class,
        CustomMenuItem::class
    ],
    version = 10,
    exportSchema = false
)
abstract class KosSakuDatabase : RoomDatabase() {

    abstract fun kosSakuDao(): KosSakuDao

    companion object {
        @Volatile
        private var INSTANCE: KosSakuDatabase? = null

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE monthly_budget ADD COLUMN currentBalance REAL NOT NULL DEFAULT 0.0")
                db.execSQL("UPDATE monthly_budget SET currentBalance = totalBudget")
                db.execSQL("ALTER TABLE monthly_budget ADD COLUMN balanceSetAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE monthly_budget SET balanceSetAt = createdAt")
                db.execSQL("ALTER TABLE monthly_budget ADD COLUMN cycleType TEXT NOT NULL DEFAULT 'BULANAN'")
                db.execSQL("ALTER TABLE monthly_budget ADD COLUMN cycleIntervalDays INTEGER NOT NULL DEFAULT 30")
                db.execSQL("ALTER TABLE monthly_budget ADD COLUMN cycleStartAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE monthly_budget SET cycleStartAt = createdAt")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN imagePath TEXT DEFAULT NULL")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `custom_menu_items` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `price` REAL NOT NULL,
                        `category` TEXT NOT NULL,
                        `isTanggalTua` INTEGER NOT NULL DEFAULT 0,
                        `imageUrl` TEXT NOT NULL DEFAULT '',
                        `createdAt` INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE monthly_budget ADD COLUMN carryOverAmount REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE monthly_budget ADD COLUMN carryOverDate INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE monthly_budget ADD COLUMN leftoverCheckedDay INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `users` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `email` TEXT NOT NULL,
                        `passwordHash` TEXT NOT NULL,
                        `userType` TEXT NOT NULL,
                        `authProvider` TEXT NOT NULL,
                        `campusOrNote` TEXT NOT NULL,
                        `photoPath` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_users_email` ON `users` (`email`)")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `userId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `monthly_budget` ADD COLUMN `userId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `savings_targets` ADD COLUMN `userId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `custom_menu_items` ADD COLUMN `userId` INTEGER NOT NULL DEFAULT 1")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `users` ADD COLUMN `firebaseUid` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `remoteId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `monthly_budget` ADD COLUMN `remoteId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `savings_targets` ADD COLUMN `remoteId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `custom_menu_items` ADD COLUMN `remoteId` TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `custom_menu_items` ADD COLUMN `contentType` TEXT NOT NULL DEFAULT 'rekomendasi'")
                db.execSQL("ALTER TABLE `custom_menu_items` ADD COLUMN `ingredients` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `custom_menu_items` ADD COLUMN `recipeSteps` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `custom_menu_items` ADD COLUMN `recommendationNote` TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `custom_menu_items_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `userId` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `price` REAL NOT NULL,
                        `category` TEXT NOT NULL,
                        `isTanggalTua` INTEGER NOT NULL,
                        `imageUrl` TEXT NOT NULL,
                        `contentType` TEXT NOT NULL,
                        `ingredients` TEXT NOT NULL,
                        `recipeSteps` TEXT NOT NULL,
                        `recommendationNote` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `remoteId` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `custom_menu_items_new` (
                        `id`, `userId`, `name`, `price`, `category`, `isTanggalTua`,
                        `imageUrl`, `contentType`, `ingredients`, `recipeSteps`,
                        `recommendationNote`, `createdAt`, `remoteId`
                    )
                    SELECT
                        `id`, `userId`, `name`, `price`, `category`, `isTanggalTua`,
                        `imageUrl`, `contentType`, `ingredients`, `recipeSteps`,
                        `recommendationNote`, `createdAt`, `remoteId`
                    FROM `custom_menu_items`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `custom_menu_items`")
                db.execSQL("ALTER TABLE `custom_menu_items_new` RENAME TO `custom_menu_items`")
            }
        }

        fun getDatabase(context: Context): KosSakuDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    KosSakuDatabase::class.java,
                    "kossaku_database"
                )
                    .addMigrations(
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10
                    )
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
