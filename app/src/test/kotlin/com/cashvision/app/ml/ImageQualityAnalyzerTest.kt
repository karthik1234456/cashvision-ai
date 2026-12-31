package com.cashvision.app.ml

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageQualityAnalyzerTest {
  @Test
  fun uniformPitchBlackFrameIsFlaggedAsBlockedAndDark() {
    val samples = IntArray(64) { 4 }
    val quality = ImageQualityAnalyzer.analyzeLumaSamples(samples)
    assertTrue(quality.isLikelyBlocked)
    assertTrue(quality.isTooDark)
  }

  @Test
  fun dimButVariedFrameIsDarkButNotBlocked() {
    val samples = IntArray(64) { if (it % 2 == 0) 10 else 50 }
    val quality = ImageQualityAnalyzer.analyzeLumaSamples(samples)
    assertTrue(quality.isTooDark)
    assertFalse(quality.isLikelyBlocked)
  }

  @Test
  fun brightFrameIsNeitherDarkNorBlocked() {
    val samples = IntArray(64) { 120 + (it % 30) }
    val quality = ImageQualityAnalyzer.analyzeLumaSamples(samples)
    assertFalse(quality.isTooDark)
    assertFalse(quality.isLikelyBlocked)
    assertFalse(quality.isOverexposed)
  }

  @Test
  fun blownOutGlareFrameIsFlaggedAsOverexposed() {
    val samples = IntArray(64) { 250 }
    val quality = ImageQualityAnalyzer.analyzeLumaSamples(samples)
    assertTrue(quality.isOverexposed)
    assertFalse(quality.isTooDark)
    assertFalse(quality.isLikelyBlocked)
  }
}
