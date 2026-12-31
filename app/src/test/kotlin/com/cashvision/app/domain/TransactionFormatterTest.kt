package com.cashvision.app.domain

import com.cashvision.app.data.ChangeStatuses
import com.cashvision.app.data.TransactionEntity
import com.cashvision.app.data.TransactionTypes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TransactionFormatterTest {

  @Test
  fun summarizesPaymentsNetSpentAndShortages() {
    val entries = listOf(
      TransactionEntity(
        id = 1,
        timestampMillis = 1000L,
        type = TransactionTypes.PAYMENT,
        billRupees = 30,
        paidRupees = 100,
        changeDueRupees = 70,
        changeReceivedRupees = 70,
        changeStatus = ChangeStatuses.EXACT,
        balanceBeforeRupees = 500,
        balanceAfterRupees = 470,
      ),
      TransactionEntity(
        id = 2,
        timestampMillis = 2000L,
        type = TransactionTypes.PAYMENT,
        billRupees = 150,
        paidRupees = 200,
        changeDueRupees = 50,
        changeReceivedRupees = 40,
        changeStatus = ChangeStatuses.SHORT,
        balanceBeforeRupees = 470,
        balanceAfterRupees = 310,
      ),
      TransactionEntity(
        id = 3,
        timestampMillis = 3000L,
        type = TransactionTypes.MANUAL_ADJUST,
        balanceBeforeRupees = 310,
        balanceAfterRupees = 410,
      ),
    )

    val summary = TransactionFormatter.summarize(entries)
    assertEquals(3, summary.totalEntries)
    assertEquals(2, summary.paymentCount)
    // Net cash spent = (100 - 70) + (200 - 40) = 30 + 160 = 190
    assertEquals(190, summary.totalNetSpentRupees)
    assertEquals(1, summary.shortChangeCount)

    val shortDetail = TransactionFormatter.detailsFor(entries[1])
    assertTrue(shortDetail.contains("Change short by Rs 10"))
    assertTrue(TransactionFormatter.titleFor(entries[2]).contains("+Rs 100"))
  }

  @Test
  fun formatsExtraChangeClearly() {
    val extraEntry = TransactionEntity(
      id = 4,
      timestampMillis = 4000L,
      type = TransactionTypes.PAYMENT,
      billRupees = 150,
      paidRupees = 200,
      changeDueRupees = 50,
      changeReceivedRupees = 60,
      changeStatus = ChangeStatuses.EXTRA,
      balanceBeforeRupees = 500,
      balanceAfterRupees = 360,
    )
    assertTrue(TransactionFormatter.detailsFor(extraEntry).contains("Change extra by Rs 10"))
  }
}
