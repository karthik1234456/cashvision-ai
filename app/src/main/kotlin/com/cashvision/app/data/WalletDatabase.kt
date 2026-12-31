package com.cashvision.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities = [WalletStateEntity::class, TransactionEntity::class],
  version = 2,
  exportSchema = false,
)
abstract class WalletDatabase : RoomDatabase() {
  abstract fun walletDao(): WalletDao
  abstract fun transactionDao(): TransactionDao

  companion object {
    @Volatile private var instance: WalletDatabase? = null

    val MIGRATION_1_2 = object : Migration(1, 2) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `transactions` (
            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            `timestampMillis` INTEGER NOT NULL,
            `type` TEXT NOT NULL,
            `billRupees` INTEGER NOT NULL,
            `paidRupees` INTEGER NOT NULL,
            `changeDueRupees` INTEGER NOT NULL,
            `changeReceivedRupees` INTEGER NOT NULL,
            `changeStatus` TEXT NOT NULL,
            `balanceBeforeRupees` INTEGER NOT NULL,
            `balanceAfterRupees` INTEGER NOT NULL,
            `note` TEXT NOT NULL
          )
          """.trimIndent(),
        )
      }
    }

    fun getInstance(context: Context): WalletDatabase =
      instance ?: synchronized(this) {
        instance ?: Room.databaseBuilder(
          context.applicationContext,
          WalletDatabase::class.java,
          "cashvision_wallet.db",
        )
          .addMigrations(MIGRATION_1_2)
          .build()
          .also { instance = it }
      }
  }
}
