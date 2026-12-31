package com.cashvision.app.domain

/**
 * Supported PRD section 7 classes in exact model output order.
 */
object CurrencyClasses {
  const val CLASS_10 = "10"
  const val CLASS_20 = "20"
  const val CLASS_50 = "50"
  const val CLASS_100 = "100"
  const val CLASS_200 = "200"
  const val CLASS_500 = "500"
  const val CLASS_OTHER = "other"
  const val CLASS_EMPTY = "empty"

  val EXPECTED_LABELS: List<String> = listOf(
    CLASS_10,
    CLASS_20,
    CLASS_50,
    CLASS_100,
    CLASS_200,
    CLASS_500,
    CLASS_OTHER,
    CLASS_EMPTY,
  )

  val SUPPORTED_DENOMINATIONS: Set<Int> = setOf(10, 20, 50, 100, 200, 500)

  fun labelToRupees(label: String): Int? = when (label.trim()) {
    CLASS_10 -> 10
    CLASS_20 -> 20
    CLASS_50 -> 50
    CLASS_100 -> 100
    CLASS_200 -> 200
    CLASS_500 -> 500
    else -> null
  }
}

/**
 * Result of classifying a single camera frame.
 * Below the confidence threshold, the app ALWAYS returns [ScanAgain] — never a guess.
 */
sealed interface FrameClassification {
  val confidence: Float
  val inferenceMs: Long

  data class Note(
    val rupees: Int,
    override val confidence: Float,
    override val inferenceMs: Long,
  ) : FrameClassification

  data class Other(
    override val confidence: Float,
    override val inferenceMs: Long,
  ) : FrameClassification

  data class Empty(
    override val confidence: Float,
    override val inferenceMs: Long,
  ) : FrameClassification

  data class ScanAgain(
    val reason: String,
    override val confidence: Float = 0f,
    override val inferenceMs: Long = 0L,
    val topLabel: String = "",
  ) : FrameClassification
}
