package com.cashvision.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.cashvision.app.domain.CurrencyClasses

/**
 * Single-row offline wallet state stored locally in Room (PRD F4).
 * Uses integer rupees so there are zero floating-point rounding bugs.
 */
@Entity(tableName = "wallet_state")
data class WalletStateEntity(
  @PrimaryKey val id: Int = SINGLETON_ID,
  val balanceRupees: Int = 0,
  val notesCsv: String = "",
  val updatedAtMillis: Long = 0L,
) {
  companion object {
    const val SINGLETON_ID = 1
  }
}

/**
 * Pure Kotlin helper converting the ordered list of scanned notes to/from CSV text.
 */
object WalletNotesCodec {
  fun encode(notes: List<Int>): String =
    notes.filter { it in CurrencyClasses.SUPPORTED_DENOMINATIONS }.joinToString(",")

  fun decode(csv: String): List<Int> {
    if (csv.isBlank()) return emptyList()
    return csv.split(",")
      .mapNotNull { it.trim().toIntOrNull() }
      .filter { it in CurrencyClasses.SUPPORTED_DENOMINATIONS }
  }
}

/**
 * UI-friendly snapshot of the saved wallet.
 */
data class WalletSnapshot(
  val balanceRupees: Int = 0,
  val scannedNotes: List<Int> = emptyList(),
  val updatedAtMillis: Long = 0L,
) {
  val countsByDenomination: Map<Int, Int>
    get() = scannedNotes.groupingBy { it }.eachCount().toSortedMap()

  val noteCount: Int get() = scannedNotes.size
}
