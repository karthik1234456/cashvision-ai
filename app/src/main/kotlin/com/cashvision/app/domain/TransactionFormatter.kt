package com.cashvision.app.domain

import com.cashvision.app.data.ChangeStatuses
import com.cashvision.app.data.TransactionEntity
import com.cashvision.app.data.TransactionTypes

/**
 * Pure Kotlin summary/speech formatting for transaction history (Phase 13).
 */
data class HistorySummary(
  val totalEntries: Int,
  val paymentCount: Int,
  val totalNetSpentRupees: Int,
  val shortChangeCount: Int,
)

object TransactionFormatter {

  fun summarize(entries: List<TransactionEntity>): HistorySummary {
    val payments = entries.filter { it.type == TransactionTypes.PAYMENT }
    val netSpent = payments.sumOf { it.paidRupees - it.changeReceivedRupees }
    val shorts = payments.count { it.changeStatus == ChangeStatuses.SHORT }
    return HistorySummary(
      totalEntries = entries.size,
      paymentCount = payments.size,
      totalNetSpentRupees = netSpent,
      shortChangeCount = shorts,
    )
  }

  fun titleFor(entry: TransactionEntity): String = when (entry.type) {
    TransactionTypes.PAYMENT -> "Payment: Bill Rs ${entry.billRupees}"
    TransactionTypes.MANUAL_ADJUST -> {
      val diff = entry.balanceAfterRupees - entry.balanceBeforeRupees
      if (diff >= 0) "Manual adjust: +Rs $diff" else "Manual adjust: -Rs ${-diff}"
    }
    TransactionTypes.WALLET_RESET -> "Wallet reset to Rs 0"
    else -> "Wallet update"
  }

  fun detailsFor(entry: TransactionEntity): String = when (entry.type) {
    TransactionTypes.PAYMENT -> {
      val statusText = when (entry.changeStatus) {
        ChangeStatuses.EXACT -> "Change correct"
        ChangeStatuses.SHORT -> "Change short by Rs ${entry.changeDueRupees - entry.changeReceivedRupees}"
        ChangeStatuses.EXTRA -> "Change extra by Rs ${entry.changeReceivedRupees - entry.changeDueRupees}"
        else -> ""
      }
      val statusPart = if (statusText.isNotEmpty()) ". $statusText" else ""
      "Paid Rs ${entry.paidRupees}, change due Rs ${entry.changeDueRupees}, received Rs ${entry.changeReceivedRupees}$statusPart. Balance: Rs ${entry.balanceBeforeRupees} -> Rs ${entry.balanceAfterRupees}."
    }
    TransactionTypes.MANUAL_ADJUST ->
      "Balance: Rs ${entry.balanceBeforeRupees} -> Rs ${entry.balanceAfterRupees}."
    TransactionTypes.WALLET_RESET ->
      "Previous balance: Rs ${entry.balanceBeforeRupees}. New balance: Rs 0."
    else -> entry.note.ifEmpty { "Balance: Rs ${entry.balanceAfterRupees}." }
  }

  fun spokenSummary(entry: TransactionEntity): String =
    "${titleFor(entry)}. ${detailsFor(entry)}"
}
