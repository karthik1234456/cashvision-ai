package com.cashvision.app.ml

import com.cashvision.app.domain.CurrencyClasses
import com.cashvision.app.domain.FrameClassification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionPolicyTest {
  private val policy = RecognitionPolicy(confidenceThreshold = 0.90f)
  private val labels = CurrencyClasses.EXPECTED_LABELS

  @Test
  fun acceptsSupportedNoteAtOrAboveThreshold() {
    val probs = floatArrayOf(0.01f, 0.01f, 0.01f, 0.92f, 0.01f, 0.02f, 0.01f, 0.01f)
    val result = policy.evaluate(labels, probs, inferenceMs = 120L)
    assertTrue(result is FrameClassification.Note)
    assertEquals(100, (result as FrameClassification.Note).rupees)
  }

  @Test
  fun returnsScanAgainBelowThresholdNeverGuesses() {
    val probs = floatArrayOf(0.02f, 0.02f, 0.02f, 0.89f, 0.02f, 0.01f, 0.01f, 0.01f)
    val result = policy.evaluate(labels, probs, inferenceMs = 80L)
    assertTrue(result is FrameClassification.ScanAgain)
    assertEquals("100", (result as FrameClassification.ScanAgain).topLabel)
  }

  @Test
  fun handlesOtherAndEmptyClassesProperly() {
    val otherProbs = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0.95f, 0.05f)
    assertTrue(policy.evaluate(labels, otherProbs, 50L) is FrameClassification.Other)

    val emptyProbs = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0.02f, 0.98f)
    assertTrue(policy.evaluate(labels, emptyProbs, 50L) is FrameClassification.Empty)
  }

  @Test
  fun rejectsWrongLabelOrderAndNaN() {
    val wrongOrder = labels.reversed()
    val validProbs = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 1f)
    assertTrue(policy.evaluate(wrongOrder, validProbs, 50L) is FrameClassification.ScanAgain)

    val nanProbs = floatArrayOf(Float.NaN, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
    assertTrue(policy.evaluate(labels, nanProbs, 50L) is FrameClassification.ScanAgain)
  }
}
