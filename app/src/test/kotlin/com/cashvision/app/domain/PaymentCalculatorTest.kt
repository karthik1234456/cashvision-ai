package com.cashvision.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentCalculatorTest {

  @Test
  fun prdExampleExactChangeUpdatesWalletTo470() {
    val due = PaymentCalculator.calculateChangeDue(billRupees = 30, paidRupees = 100) as ChangeDueResult.Due
    assertEquals(70, due.changeDueRupees)
    assertEquals(70, due.notePartRupees)
    assertEquals(0, due.coinPartRupees)
    assertFalse(due.needsCoinsCheck)

    val check = PaymentCalculator.checkChange(billRupees = 30, paidRupees = 100, actualChangeReceivedRupees = 70)
    assertTrue(check is ChangeCheckStatus.Exact)
    assertTrue(PaymentCalculator.describeChangeCheck(check).contains("correct", ignoreCase = true))

    val wallet = PaymentCalculator.previewWalletUpdate(oldBalanceRupees = 500, paidRupees = 100, actualChangeReceivedRupees = 70)
    assertEquals(470, wallet.newBalanceRupees)
    assertFalse(wallet.goesNegative)
  }

  @Test
  fun shortChangeReportsShortageAndUpdatesWithActualReceived() {
    val check = PaymentCalculator.checkChange(billRupees = 30, paidRupees = 100, actualChangeReceivedRupees = 60)
    assertTrue(check is ChangeCheckStatus.Short)
    assertEquals(10, (check as ChangeCheckStatus.Short).shortByRupees)
    assertTrue(PaymentCalculator.describeChangeCheck(check).contains("short by rupees 10", ignoreCase = true))

    // Must add ACTUAL change received (60), not expected (70).
    val wallet = PaymentCalculator.previewWalletUpdate(oldBalanceRupees = 500, paidRupees = 100, actualChangeReceivedRupees = 60)
    assertEquals(460, wallet.newBalanceRupees)
  }

  @Test
  fun extraChangeReportsExtraAndUpdatesWithActualReceived() {
    val check = PaymentCalculator.checkChange(billRupees = 30, paidRupees = 100, actualChangeReceivedRupees = 80)
    assertTrue(check is ChangeCheckStatus.Extra)
    assertEquals(10, (check as ChangeCheckStatus.Extra).extraByRupees)
    assertTrue(PaymentCalculator.describeChangeCheck(check).contains("extra by rupees 10", ignoreCase = true))

    val wallet = PaymentCalculator.previewWalletUpdate(oldBalanceRupees = 500, paidRupees = 100, actualChangeReceivedRupees = 80)
    assertEquals(480, wallet.newBalanceRupees)
  }

  @Test
  fun coinRemainderTellsUserToCheckCoinsSeparately() {
    val due = PaymentCalculator.calculateChangeDue(billRupees = 35, paidRupees = 50) as ChangeDueResult.Due
    assertEquals(15, due.changeDueRupees)
    assertEquals(10, due.notePartRupees)
    assertEquals(5, due.coinPartRupees)
    assertTrue(due.needsCoinsCheck)
    assertTrue(PaymentCalculator.describeChangeDue(due).contains("coins separately", ignoreCase = true))
  }

  @Test
  fun exactBillAndUnderpaidCasesHandledCleanly() {
    val exactPaid = PaymentCalculator.calculateChangeDue(billRupees = 50, paidRupees = 50) as ChangeDueResult.Due
    assertEquals(0, exactPaid.changeDueRupees)
    assertTrue(PaymentCalculator.checkChange(50, 50, 0) is ChangeCheckStatus.Exact)

    val underpaid = PaymentCalculator.calculateChangeDue(billRupees = 100, paidRupees = 50) as ChangeDueResult.Underpaid
    assertEquals(50, underpaid.shortToPayRupees)
    assertTrue(PaymentCalculator.checkChange(100, 50, 0) is ChangeCheckStatus.UnderpaidBill)
  }

  @Test
  fun negativeWalletWarningFlagged() {
    val preview = PaymentCalculator.previewWalletUpdate(oldBalanceRupees = 50, paidRupees = 100, actualChangeReceivedRupees = 20)
    assertEquals(-30, preview.newBalanceRupees)
    assertTrue(preview.goesNegative)
  }

  @Test
  fun pay150MultiNoteProgressAndUndoSpokenClearly() {
    val step1 = PaymentCalculator.describePaidProgress(billRupees = 150, addedNoteRupees = 50, newPaidTotal = 50)
    assertEquals("Added rupees 50. Paid total rupees 50. Still need rupees 100.", step1)

    val step2Exact = PaymentCalculator.describePaidProgress(billRupees = 150, addedNoteRupees = 100, newPaidTotal = 150)
    assertTrue(step2Exact.contains("Paid total rupees 150."))
    assertTrue(step2Exact.contains("Exact amount paid. No change due."))

    val step2Over = PaymentCalculator.describePaidProgress(billRupees = 150, addedNoteRupees = 200, newPaidTotal = 250)
    assertTrue(step2Over.contains("Paid total rupees 250."))
    assertTrue(step2Over.contains("Change due is rupees 100."))

    val undoOver = PaymentCalculator.describePaidUndo(billRupees = 150, removedNoteRupees = 200, newPaidTotal = 50)
    assertEquals("Removed rupees 200. Paid total rupees 50. Still need rupees 100.", undoOver)

    val undoToZero = PaymentCalculator.describePaidUndo(billRupees = 150, removedNoteRupees = 50, newPaidTotal = 0)
    assertEquals("Removed rupees 50. Paid total rupees 0. Still need rupees 150.", undoToZero)
  }

  @Test
  fun pay150ChangeCheckExactShortExtraAndUndo() {
    // Pay 200 for bill 150 -> change due 50
    val exact = PaymentCalculator.describeChangeProgress(150, 200, 50, isCoin = false, newChangeReceivedRupees = 50)
    assertTrue(exact.contains("Change received total rupees 50."))
    assertTrue(exact.contains("Change is correct."))
    assertEquals(450, PaymentCalculator.previewWalletUpdate(600, 200, 50).newBalanceRupees)

    val short = PaymentCalculator.describeChangeProgress(150, 200, 20, isCoin = false, newChangeReceivedRupees = 40)
    assertTrue(short.contains("Change received total rupees 40."))
    assertTrue(short.contains("Change is short by rupees 10."))
    assertEquals(440, PaymentCalculator.previewWalletUpdate(600, 200, 40).newBalanceRupees)

    val extra = PaymentCalculator.describeChangeProgress(150, 200, 20, isCoin = false, newChangeReceivedRupees = 60)
    assertTrue(extra.contains("Change received total rupees 60."))
    assertTrue(extra.contains("Change is extra by rupees 10."))
    assertEquals(460, PaymentCalculator.previewWalletUpdate(600, 200, 60).newBalanceRupees)

    val undoChange = PaymentCalculator.describeChangeUndo(150, 200, 20, newChangeReceivedRupees = 40)
    assertTrue(undoChange.contains("Removed rupees 20."))
    assertTrue(undoChange.contains("Change is short by rupees 10."))
  }

  @Test
  fun pay145CoinChangeProgressIncludesCoinNote() {
    val coinAdded = PaymentCalculator.describeChangeProgress(145, 200, 5, isCoin = true, newChangeReceivedRupees = 55)
    assertTrue(coinAdded.contains("Received rupees 5 coin."))
    assertTrue(coinAdded.contains("Change is correct."))
    assertTrue(coinAdded.contains("coins separately"))
  }
}
