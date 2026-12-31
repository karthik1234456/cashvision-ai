package com.cashvision.app.ml

import kotlin.math.min

/**
 * Pure Kotlin math for the centered square guide box shown on ScanScreen.
 *
 * The camera PreviewView is displayed as a 1:1 square with ScaleType.FILL_CENTER
 * (showing the centered min(width, height) square of the camera stream).
 * Both the drawn guide box and the LiteRT crop take the same centered [GUIDE_BOX_FRACTION]
 * fraction of that square — no stretching, no aspect-ratio distortion.
 */
data class SquareCropRect(
  val left: Int,
  val top: Int,
  val size: Int,
)

object GuideBoxCrop {
  const val GUIDE_BOX_FRACTION = 0.72f
  const val TIGHT_GUIDE_BOX_FRACTION = 0.58f

  fun computeSquareCrop(
    width: Int,
    height: Int,
    boxFraction: Float = GUIDE_BOX_FRACTION,
  ): SquareCropRect {
    require(width > 0 && height > 0) { "Frame dimensions must be positive" }
    require(boxFraction in 0.2f..1.0f) { "Guide box fraction must be in 0.2..1.0" }
    val minSide = min(width, height)
    val cropSize = (minSide * boxFraction).toInt().coerceIn(1, minSide)
    val left = (width - cropSize) / 2
    val top = (height - cropSize) / 2
    return SquareCropRect(left = left, top = top, size = cropSize)
  }
}
