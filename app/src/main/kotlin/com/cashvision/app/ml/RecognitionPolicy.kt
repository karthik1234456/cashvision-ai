package com.cashvision.app.ml

import com.cashvision.app.domain.CurrencyClasses
import com.cashvision.app.domain.FrameClassification

/**
 * Pure Kotlin decision rule for turning model probabilities into a safe result.
 * Enforces PRD section 7: never guess when confidence is below the threshold (default 0.90).
 */
class RecognitionPolicy(
  val confidenceThreshold: Float = DEFAULT_CONFIDENCE_THRESHOLD,
) {
  init {
    require(confidenceThreshold in 0.5f..1.0f) { "Confidence threshold must be between 0.5 and 1.0" }
  }

  fun evaluate(
    labels: List<String>,
    probabilities: FloatArray,
    inferenceMs: Long,
  ): FrameClassification {
    if (labels != CurrencyClasses.EXPECTED_LABELS) {
      return FrameClassification.ScanAgain("Labels file does not match PRD class order", 0f, inferenceMs)
    }
    if (probabilities.size != labels.size || probabilities.isEmpty()) {
      return FrameClassification.ScanAgain("Invalid model output size", 0f, inferenceMs)
    }

    var bestIndex = -1
    var bestScore = Float.NEGATIVE_INFINITY
    for (i in probabilities.indices) {
      val value = probabilities[i]
      if (!value.isFinite() || value < 0f || value > 1.001f) {
        return FrameClassification.ScanAgain("Invalid confidence value", 0f, inferenceMs)
      }
      if (value > bestScore) {
        bestScore = value
        bestIndex = i
      }
    }

    if (bestIndex < 0 || bestScore < confidenceThreshold) {
      return FrameClassification.ScanAgain(
        reason = "Confidence too low",
        confidence = if (bestScore.isFinite()) bestScore else 0f,
        inferenceMs = inferenceMs,
        topLabel = if (bestIndex in labels.indices) labels[bestIndex] else "",
      )
    }

    val label = labels[bestIndex]
    val rupees = CurrencyClasses.labelToRupees(label)
    return when {
      rupees != null -> FrameClassification.Note(rupees, bestScore, inferenceMs)
      label == CurrencyClasses.CLASS_OTHER -> FrameClassification.Other(bestScore, inferenceMs)
      label == CurrencyClasses.CLASS_EMPTY -> FrameClassification.Empty(bestScore, inferenceMs)
      else -> FrameClassification.ScanAgain("Unknown label: $label", bestScore, inferenceMs)
    }
  }

  companion object {
    const val DEFAULT_CONFIDENCE_THRESHOLD = 0.90f
  }
}
