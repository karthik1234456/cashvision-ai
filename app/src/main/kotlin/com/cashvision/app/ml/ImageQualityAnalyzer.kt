package com.cashvision.app.ml

import kotlin.math.sqrt

/**
 * Result of checking a camera frame's brightness and visual variation.
 * Used to prompt for the torch in dim light and warn if the camera lens looks blocked.
 */
data class ImageQuality(
  val meanLuma: Double,
  val stdDevLuma: Double,
  val isTooDark: Boolean,
  val isLikelyBlocked: Boolean,
  val isOverexposed: Boolean = false,
)

/**
 * Pure Kotlin luminance analyzer (0..255 grayscale samples).
 */
object ImageQualityAnalyzer {
  const val LOW_LIGHT_LUMA_THRESHOLD = 45.0
  const val BLOCKED_LUMA_THRESHOLD = 18.0
  const val BLOCKED_STDDEV_THRESHOLD = 8.0
  const val OVEREXPOSED_LUMA_THRESHOLD = 235.0
  const val BLOWN_OUT_PIXEL_LUMA = 248
  const val BLOWN_OUT_FRACTION_THRESHOLD = 0.45

  fun analyzeLumaSamples(samples: IntArray): ImageQuality {
    if (samples.isEmpty()) {
      return ImageQuality(0.0, 0.0, isTooDark = true, isLikelyBlocked = true, isOverexposed = false)
    }
    var sum = 0.0
    var blownOutCount = 0
    for (raw in samples) {
      val v = raw.coerceIn(0, 255)
      sum += v
      if (v >= BLOWN_OUT_PIXEL_LUMA) blownOutCount += 1
    }
    val mean = sum / samples.size
    var varianceSum = 0.0
    for (raw in samples) {
      val diff = raw.coerceIn(0, 255) - mean
      varianceSum += diff * diff
    }
    val stdDev = sqrt(varianceSum / samples.size)
    val isBlocked = mean < BLOCKED_LUMA_THRESHOLD && stdDev < BLOCKED_STDDEV_THRESHOLD
    val isDark = mean < LOW_LIGHT_LUMA_THRESHOLD
    val isOverexposed = mean > OVEREXPOSED_LUMA_THRESHOLD ||
      (blownOutCount.toDouble() / samples.size) > BLOWN_OUT_FRACTION_THRESHOLD
    return ImageQuality(
      meanLuma = mean,
      stdDevLuma = stdDev,
      isTooDark = isDark,
      isLikelyBlocked = isBlocked,
      isOverexposed = isOverexposed,
    )
  }
}
