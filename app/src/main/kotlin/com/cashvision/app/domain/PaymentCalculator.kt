package com.cashvision.app.domain

sealed interface ChangeDueResult {
  data class Due(
    val changeDueRupees: Int,
    val notePartRupees: Int,
    val coinPartRupees: Int,
  ) : ChangeDueResult {
    val needsCoinsCheck: Boolean get() = coinPartRupees > 0
  }

  data class Underpaid(
    val shortToPayRupees: Int,
  ) : ChangeDueResult
}

sealed interface ChangeCheckStatus {
  data class Exact(val changeDueRupees: Int, val coinPartRupees: Int) : ChangeCheckStatus
  data class Short(val shortByRupees: Int, val changeDueRupees: Int, val coinPartRupees: Int) : ChangeCheckStatus
  data class Extra(val extraByRupees: Int, val changeDueRupees: Int, val coinPartRupees: Int) : ChangeCheckStatus
  data class UnderpaidBill(val shortToPayRupees: Int) : ChangeCheckStatus
}

data class WalletUpdatePreview(
  val oldBalanceRupees: Int,
  val paidRupees: Int,
  val actualChangeReceivedRupees: Int,
  val newBalanceRupees: Int,
  val goesNegative: Boolean,
)

/**
 * Pure Kotlin payment, change, coin-remainder, and wallet update math (PRD F5, F6, F7, section 5).
 * Uses whole integer rupees only — zero floating-point rounding bugs.
 */
object PaymentCalculator {

  fun calculateChangeDue(billRupees: Int, paidRupees: Int): ChangeDueResult {
    require(billRupees > 0) { "Bill amount must be greater than zero" }
    require(paidRupees >= 0) { "Paid amount cannot be negative" }

    if (paidRupees < billRupees) {
      return ChangeDueResult.Underpaid(shortToPayRupees = billRupees - paidRupees)
    }
    val changeDue = paidRupees - billRupees
    val coinPart = changeDue % 10
    val notePart = changeDue - coinPart
    return ChangeDueResult.Due(
      changeDueRupees = changeDue,
      notePartRupees = notePart,
      coinPartRupees = coinPart,
    )
  }

  fun checkChange(
    billRupees: Int,
    paidRupees: Int,
    actualChangeReceivedRupees: Int,
  ): ChangeCheckStatus {
    require(actualChangeReceivedRupees >= 0) { "Change received cannot be negative" }
    return when (val due = calculateChangeDue(billRupees, paidRupees)) {
      is ChangeDueResult.Underpaid -> ChangeCheckStatus.UnderpaidBill(due.shortToPayRupees)
      is ChangeDueResult.Due -> when {
        actualChangeReceivedRupees == due.changeDueRupees ->
          ChangeCheckStatus.Exact(due.changeDueRupees, due.coinPartRupees)
        actualChangeReceivedRupees < due.changeDueRupees ->
          ChangeCheckStatus.Short(
            shortByRupees = due.changeDueRupees - actualChangeReceivedRupees,
            changeDueRupees = due.changeDueRupees,
            coinPartRupees = due.coinPartRupees,
          )
        else ->
          ChangeCheckStatus.Extra(
            extraByRupees = actualChangeReceivedRupees - due.changeDueRupees,
            changeDueRupees = due.changeDueRupees,
            coinPartRupees = due.coinPartRupees,
          )
      }
    }
  }

  /**
   * PRD F7 + DECISIONS.md #4:
   * new balance = old balance - paid + actual change received
   */
  fun previewWalletUpdate(
    oldBalanceRupees: Int,
    paidRupees: Int,
    actualChangeReceivedRupees: Int,
  ): WalletUpdatePreview {
    require(paidRupees >= 0) { "Paid amount cannot be negative" }
    require(actualChangeReceivedRupees >= 0) { "Change received cannot be negative" }
    val newBalance = oldBalanceRupees - paidRupees + actualChangeReceivedRupees
    return WalletUpdatePreview(
      oldBalanceRupees = oldBalanceRupees,
      paidRupees = paidRupees,
      actualChangeReceivedRupees = actualChangeReceivedRupees,
      newBalanceRupees = newBalance,
      goesNegative = newBalance < 0,
    )
  }

  fun describePaidProgress(
    billRupees: Int,
    addedNoteRupees: Int,
    newPaidTotal: Int,
  ): String {
    require(addedNoteRupees > 0) { "Added note must be greater than zero" }
    val due = calculateChangeDue(billRupees, newPaidTotal)
    return when (due) {
      is ChangeDueResult.Underpaid ->
        "Added rupees $addedNoteRupees. Paid total rupees $newPaidTotal. Still need rupees ${due.shortToPayRupees}."
      is ChangeDueResult.Due ->
        "Added rupees $addedNoteRupees. Paid total rupees $newPaidTotal. Enough paid. ${describeChangeDue(due)}"
    }
  }

  fun describePaidUndo(
    billRupees: Int,
    removedNoteRupees: Int,
    newPaidTotal: Int,
  ): String {
    require(removedNoteRupees > 0) { "Removed note must be greater than zero" }
    val due = calculateChangeDue(billRupees, newPaidTotal)
    return when (due) {
      is ChangeDueResult.Underpaid ->
        "Removed rupees $removedNoteRupees. Paid total rupees $newPaidTotal. Still need rupees ${due.shortToPayRupees}."
      is ChangeDueResult.Due ->
        "Removed rupees $removedNoteRupees. Paid total rupees $newPaidTotal. Enough paid. ${describeChangeDue(due)}"
    }
  }

  fun describeChangeProgress(
    billRupees: Int,
    paidRupees: Int,
    addedRupees: Int,
    isCoin: Boolean,
    newChangeReceivedRupees: Int,
  ): String {
    require(addedRupees > 0) { "Added change amount must be greater than zero" }
    val status = checkChange(billRupees, paidRupees, newChangeReceivedRupees)
    val unit = if (isCoin) " coin" else ""
    return "Received rupees $addedRupees$unit. Change received total rupees $newChangeReceivedRupees. ${describeChangeCheck(status)}"
  }

  fun describeChangeUndo(
    billRupees: Int,
    paidRupees: Int,
    removedRupees: Int,
    newChangeReceivedRupees: Int,
  ): String {
    require(removedRupees > 0) { "Removed change amount must be greater than zero" }
    val status = checkChange(billRupees, paidRupees, newChangeReceivedRupees)
    return "Removed rupees $removedRupees. Change received total rupees $newChangeReceivedRupees. ${describeChangeCheck(status)}"
  }

  fun describeChangeDue(due: ChangeDueResult): String = when (due) {
    is ChangeDueResult.Underpaid ->
      "Paid is short of the bill by rupees ${due.shortToPayRupees}. Pay rupees ${due.shortToPayRupees} more."
    is ChangeDueResult.Due -> when {
      due.changeDueRupees == 0 -> "Exact amount paid. No change due."
      due.needsCoinsCheck ->
        "Change due is rupees ${due.changeDueRupees}. Notes rupees ${due.notePartRupees}. Check rupees ${due.coinPartRupees} in coins separately."
      else -> "Change due is rupees ${due.changeDueRupees}."
    }
  }

  fun describeChangeCheck(status: ChangeCheckStatus): String {
    val coinSuffix = when (status) {
      is ChangeCheckStatus.Exact -> if (status.coinPartRupees > 0) " Check rupees ${status.coinPartRupees} in coins separately." else ""
      is ChangeCheckStatus.Short -> if (status.coinPartRupees > 0) " Check rupees ${status.coinPartRupees} in coins separately." else ""
      is ChangeCheckStatus.Extra -> if (status.coinPartRupees > 0) " Check rupees ${status.coinPartRupees} in coins separately." else ""
      is ChangeCheckStatus.UnderpaidBill -> ""
    }
    return when (status) {
      is ChangeCheckStatus.Exact -> "Change is correct.$coinSuffix"
      is ChangeCheckStatus.Short -> "Change is short by rupees ${status.shortByRupees}.$coinSuffix"
      is ChangeCheckStatus.Extra -> "Change is extra by rupees ${status.extraByRupees}.$coinSuffix"
      is ChangeCheckStatus.UnderpaidBill -> "Still need to pay rupees ${status.shortToPayRupees} more."
    }
  }
}
