package com.cashvision.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Local offline history entry stored in Room (Phase 13).
 * Uses whole integer rupees only — zero floating-point rounding bugs.
 */
@Entity(tableName = "transactions")
data class TransactionEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val timestampMillis: Long,
  val type: String, // PAYMENT, MANUAL_ADJUST, WALLET_RESET
  val billRupees: Int = 0,
  val paidRupees: Int = 0,
  val changeDueRupees: Int = 0,
  val changeReceivedRupees: Int = 0,
  val changeStatus: String = "NONE", // EXACT, SHORT, EXTRA, NONE
  val balanceBeforeRupees: Int,
  val balanceAfterRupees: Int,
  val note: String = "",
)

object TransactionTypes {
  const val PAYMENT = "PAYMENT"
  const val MANUAL_ADJUST = "MANUAL_ADJUST"
  const val WALLET_RESET = "WALLET_RESET"
}

object ChangeStatuses {
  const val EXACT = "EXACT"
  const val SHORT = "SHORT"
  const val EXTRA = "EXTRA"
  const val NONE = "NONE"
}
