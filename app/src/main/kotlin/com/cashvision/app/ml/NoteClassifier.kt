package com.cashvision.app.ml

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.SystemClock
import com.cashvision.app.domain.CurrencyClasses
import com.cashvision.app.domain.FrameClassification
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.TensorBuffer
import java.io.Closeable

/**
 * Interface so UI and tests can run with either the real LiteRT model or a clear placeholder.
 */
/**
 * Exact diagnostic snapshot captured ONLY when the user taps Snap 10 / Snap 20.
 * Caller owns [cropBitmap] and must recycle it after writing to app-private storage.
 */
data class ClassifierDiagnostic(
  val cropBitmap: Bitmap,
  val result: FrameClassification,
  val probabilities: FloatArray,
  val labels: List<String>,
)

interface NoteClassifier : Closeable {
  val isModelReady: Boolean
  val statusMessage: String
  fun classify(bitmap: Bitmap, boxFraction: Float = GuideBoxCrop.GUIDE_BOX_FRACTION): FrameClassification
  fun classifyWithDiagnostic(
    bitmap: Bitmap,
    boxFraction: Float = GuideBoxCrop.GUIDE_BOX_FRACTION,
  ): ClassifierDiagnostic? = null
}

/**
 * Clearly marked placeholder used until cashvision.tflite and labels.txt are copied into assets/.
 * Never invents or guesses a note value.
 */
class MissingModelClassifier(
  override val statusMessage: String =
    "Placeholder: model files missing. Copy cashvision.tflite and labels.txt into app/src/main/assets/ after Colab training (Phase 3).",
) : NoteClassifier {
  override val isModelReady: Boolean = false
  override fun classify(bitmap: Bitmap, boxFraction: Float): FrameClassification =
    FrameClassification.ScanAgain(reason = "Model file not installed yet")
  override fun close() = Unit
}

/**
 * On-device LiteRT 2.5.0 classifier matching PRD section 7:
 * - Input: 224 x 224 RGB float32 in [0f, 255f] (MobileNetV3-Small has built-in preprocessing).
 * - Output: 8 probabilities in exact order: 10, 20, 50, 100, 200, 500, other, empty.
 */
class LiteRtNoteClassifier private constructor(
  private val model: CompiledModel,
  private val inputBuffer: TensorBuffer,
  private val outputBuffer: TensorBuffer,
  private val labels: List<String>,
  private val policy: RecognitionPolicy,
) : NoteClassifier {

  override val isModelReady: Boolean = true
  override val statusMessage: String = "Offline LiteRT model loaded (CPU)."

  // Reusable scratch buffers to avoid allocations every camera frame.
  private val pixelBuffer = IntArray(INPUT_SIZE * INPUT_SIZE)
  private val floatInput = FloatArray(INPUT_SIZE * INPUT_SIZE * 3)
  private val croppedBitmap = Bitmap.createBitmap(INPUT_SIZE, INPUT_SIZE, Bitmap.Config.ARGB_8888)
  private val canvas = Canvas(croppedBitmap)
  private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
  private val srcRect = Rect()
  private val dstRect = Rect(0, 0, INPUT_SIZE, INPUT_SIZE)

  @Synchronized
  override fun classify(bitmap: Bitmap, boxFraction: Float): FrameClassification =
    runInference(bitmap, boxFraction, captureCrop = false).first

  @Synchronized
  override fun classifyWithDiagnostic(bitmap: Bitmap, boxFraction: Float): ClassifierDiagnostic {
    val (result, probs, cropCopy) = runInference(bitmap, boxFraction, captureCrop = true)
    return ClassifierDiagnostic(
      cropBitmap = cropCopy!!,
      result = result,
      probabilities = probs,
      labels = labels,
    )
  }

  private fun runInference(
    bitmap: Bitmap,
    boxFraction: Float,
    captureCrop: Boolean,
  ): Triple<FrameClassification, FloatArray, Bitmap?> {
    val startMs = SystemClock.elapsedRealtime()
    return try {
      centerCropAndScale(bitmap, boxFraction)
      croppedBitmap.getPixels(pixelBuffer, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)

      var outIdx = 0
      for (argb in pixelBuffer) {
        // Keep values strictly in 0f..255f RGB (matches PRD section 7 & include_preprocessing=True).
        floatInput[outIdx++] = ((argb shr 16) and 0xFF).toFloat()
        floatInput[outIdx++] = ((argb shr 8) and 0xFF).toFloat()
        floatInput[outIdx++] = (argb and 0xFF).toFloat()
      }

      inputBuffer.writeFloat(floatInput)
      model.run(listOf(inputBuffer), listOf(outputBuffer), 0)
      val probabilities = outputBuffer.readFloat()
      val elapsedMs = SystemClock.elapsedRealtime() - startMs
      val result = policy.evaluate(labels, probabilities, elapsedMs)
      val copy = if (captureCrop) {
        croppedBitmap.copy(Bitmap.Config.ARGB_8888, false)
      } else {
        null
      }
      Triple(result, probabilities, copy)
    } catch (t: Throwable) {
      val elapsedMs = SystemClock.elapsedRealtime() - startMs
      val copy = if (captureCrop) {
        croppedBitmap.copy(Bitmap.Config.ARGB_8888, false)
      } else {
        null
      }
      Triple(
        FrameClassification.ScanAgain("Inference error: ${t.message ?: "unknown"}", 0f, elapsedMs),
        FloatArray(labels.size),
        copy,
      )
    }
  }

  private fun centerCropAndScale(src: Bitmap, boxFraction: Float) {
    // Crop strictly to the centered square guide box drawn on ScanScreen (no stretching).
    val crop = GuideBoxCrop.computeSquareCrop(src.width, src.height, boxFraction)
    srcRect.set(crop.left, crop.top, crop.left + crop.size, crop.top + crop.size)
    canvas.drawBitmap(src, srcRect, dstRect, paint)
  }

  override fun close() {
    runCatching { inputBuffer.close() }
    runCatching { outputBuffer.close() }
    runCatching { model.close() }
    if (!croppedBitmap.isRecycled) {
      croppedBitmap.recycle()
    }
  }

  companion object {
    const val INPUT_SIZE = 224
    const val MODEL_ASSET_NAME = "cashvision.tflite"
    const val LABELS_ASSET_NAME = "labels.txt"

    fun createOrPlaceholder(
      context: Context,
      policy: RecognitionPolicy = RecognitionPolicy(),
    ): NoteClassifier {
      val assets = context.assets
      val rootFiles = runCatching { assets.list("")?.toSet().orEmpty() }.getOrDefault(emptySet())
      if (MODEL_ASSET_NAME !in rootFiles || LABELS_ASSET_NAME !in rootFiles) {
        return MissingModelClassifier()
      }
      return try {
        val labels = assets.open(LABELS_ASSET_NAME).bufferedReader().useLines { lines ->
          lines.map { it.trim() }.filter { it.isNotEmpty() }.toList()
        }
        if (labels != CurrencyClasses.EXPECTED_LABELS) {
          return MissingModelClassifier(
            "Placeholder: labels.txt does not match required order (${CurrencyClasses.EXPECTED_LABELS.joinToString(", ")}).",
          )
        }
        val model = CompiledModel.create(
          assets,
          MODEL_ASSET_NAME,
          CompiledModel.Options(Accelerator.CPU),
        )
        val inputs = model.createInputBuffers(0)
        val outputs = model.createOutputBuffers(0)
        if (inputs.isEmpty() || outputs.isEmpty()) {
          inputs.forEach { runCatching { it.close() } }
          outputs.forEach { runCatching { it.close() } }
          runCatching { model.close() }
          return MissingModelClassifier("Placeholder: cashvision.tflite has missing input/output tensors.")
        }
        LiteRtNoteClassifier(model, inputs[0], outputs[0], labels, policy)
      } catch (t: Throwable) {
        MissingModelClassifier(
          "Placeholder: could not load cashvision.tflite (${t.message ?: "unknown error"}).",
        )
      }
    }
  }
}
