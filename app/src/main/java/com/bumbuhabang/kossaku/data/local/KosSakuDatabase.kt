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

@Database(
    entities = [Transaction::class, MonthlyBudget::class, SavingsTarget::class, CustomMenuItem::class],
    version = 6,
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

        fun getDatabase(context: Context): KosSakuDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    KosSakuDatabase::class.java,
                    "kossaku_database"
                )
                    .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
