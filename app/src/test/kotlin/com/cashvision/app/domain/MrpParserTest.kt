package com.cashvision.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MrpParserTest {

  @Test
  fun parsesStandardIndianMrpFormats() {
    val a = MrpParser.parse("MRP Rs. 45.00 (incl. of all taxes)") as MrpParseResult.Found
    assertEquals(4500L, a.amount.paise)
    assertEquals("Rs 45", a.amount.format())

    val b = MrpParser.parse("M.R.P. ₹1,250.00/-") as MrpParseResult.Found
    assertEquals(125000L, b.amount.paise)

    val c = MrpParser.parse("Maximum Retail Price\nRs 15.50") as MrpParseResult.Found
    assertEquals(1550L, c.amount.paise)
    assertEquals("Rs 15.50", c.amount.format())
  }

  @Test
  fun ignoresWeightsDatesAndMissingMrpMarker() {
    assertTrue(MrpParser.parse("Net Wt 250 g\nPKD 05/2026\nEXP 12/2027") is MrpParseResult.Unclear)
    assertTrue(MrpParser.parse("Best before 6 months\nRs 50") is MrpParseResult.Unclear)
    assertTrue(MrpParser.parse("MRP 250 g\nBatch 12") is MrpParseResult.Unclear)
  }

  @Test
  fun rejectsConflictingMultiplePrices() {
    val result = MrpParser.parse("MRP Rs. 50.00\nMRP Rs. 100.00")
    assertTrue(result is MrpParseResult.Unclear)
  }

  @Test
  fun allowsRepeatedIdenticalMrpValue() {
    val result = MrpParser.parse("MRP Rs 20.00\nM.R.P. ₹20") as MrpParseResult.Found
    assertEquals(2000L, result.amount.paise)
  }

  @Test
  fun comparesAskedPriceAgainstMrpAccurately() {
    val mrp = MrpAmount(4500L)
    val same = MrpParser.compareAskedPrice(mrp, 45)
    assertTrue(same is MrpComparison.Matches)
    assertTrue(MrpParser.describeComparison(same).contains("matches", ignoreCase = true))

    val lower = MrpParser.compareAskedPrice(mrp, 40)
    assertTrue(lower is MrpComparison.Lower)
    assertTrue(MrpParser.describeComparison(lower).contains("lower", ignoreCase = true))

    val higher = MrpParser.compareAskedPrice(mrp, 55)
    assertTrue(higher is MrpComparison.Higher)
    assertTrue(MrpParser.describeComparison(higher).contains("Warning!", ignoreCase = true))
    assertTrue(MrpParser.describeComparison(higher).contains("Rs 10"))

    val mrpWithPaise = MrpAmount(1550L)
    val overPaise = MrpParser.compareAskedPrice(mrpWithPaise, 20)
    assertTrue(overPaise is MrpComparison.Higher)
    assertTrue(MrpParser.describeComparison(overPaise).contains("Rs 4.50"))
  }
}
