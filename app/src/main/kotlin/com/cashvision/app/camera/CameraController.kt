package com.cashvision.app.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.cashvision.app.ml.GuideBoxCrop
import com.cashvision.app.ml.ImageQuality
import com.cashvision.app.ml.ImageQualityAnalyzer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

/**
 * Wraps CameraX Preview and frame analysis on a single background thread.
 * Provides a torch toggle hook for Phase 9 low-light safety.
 */
class CameraController(
  private val context: Context,
  private val onFrame: (Bitmap, ImageQuality) -> Unit,
  private val onCameraError: (String) -> Unit,
) {
  private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
  private var cameraProvider: ProcessCameraProvider? = null
  private var activeCamera: Camera? = null
  private val pendingCapture = AtomicReference<Pair<Float, (Bitmap) -> Unit>?>(null)

  /**
   * Captures the next camera frame cropped to the centered square guide box.
   * Caller owns the delivered Bitmap and must recycle it when finished.
   */
  fun requestCroppedCapture(
    boxFraction: Float = GuideBoxCrop.GUIDE_BOX_FRACTION,
    onCaptured: (Bitmap) -> Unit,
  ) {
    pendingCapture.set(boxFraction to onCaptured)
  }

  fun start(lifecycleOwner: LifecycleOwner, previewView: PreviewView) {
    val providerFuture = ProcessCameraProvider.getInstance(context)
    providerFuture.addListener(
      {
        try {
          val provider = providerFuture.get()
          cameraProvider = provider

          val preview = Preview.Builder().build().also {
            it.surfaceProvider = previewView.surfaceProvider
          }

          val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .build()

          analysis.setAnalyzer(analysisExecutor) { imageProxy ->
            var rawBitmap: Bitmap? = null
            var rotatedBitmap: Bitmap? = null
            try {
              rawBitmap = imageProxy.toBitmap()
              val rotation = imageProxy.imageInfo.rotationDegrees
              rotatedBitmap = if (rotation != 0) {
                val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
              } else {
                rawBitmap
              }
              val captureReq = pendingCapture.getAndSet(null)
              if (captureReq != null) {
                val (fraction, callback) = captureReq
                val crop = GuideBoxCrop.computeSquareCrop(rotatedBitmap.width, rotatedBitmap.height, fraction)
                val croppedCopy = Bitmap.createBitmap(rotatedBitmap, crop.left, crop.top, crop.size, crop.size)
                callback(croppedCopy)
              }
              val quality = sampleQuality(rotatedBitmap)
              onFrame(rotatedBitmap, quality)
            } catch (t: Throwable) {
              onCameraError("Camera frame error: ${t.message ?: "unknown"}")
            } finally {
              if (rotatedBitmap != null && rotatedBitmap !== rawBitmap && !rotatedBitmap.isRecycled) {
                rotatedBitmap.recycle()
              }
              if (rawBitmap != null && !rawBitmap.isRecycled) {
                rawBitmap.recycle()
              }
              imageProxy.close()
            }
          }

          provider.unbindAll()
          activeCamera = provider.bindToLifecycle(
            lifecycleOwner,
            CameraSelector.DEFAULT_BACK_CAMERA,
            preview,
            analysis,
          )
        } catch (t: Throwable) {
          onCameraError("Could not start camera: ${t.message ?: "unknown error"}")
        }
      },
      ContextCompat.getMainExecutor(context),
    )
  }

  fun setTorchEnabled(enabled: Boolean): Boolean {
    val cam = activeCamera ?: return false
    if (!cam.cameraInfo.hasFlashUnit()) return false
    cam.cameraControl.enableTorch(enabled)
    return true
  }

  fun hasFlashUnit(): Boolean = activeCamera?.cameraInfo?.hasFlashUnit() == true

  fun stop() {
    runCatching { activeCamera?.cameraControl?.enableTorch(false) }
    runCatching { cameraProvider?.unbindAll() }
    activeCamera = null
  }

  fun release() {
    stop()
    analysisExecutor.shutdown()
  }

  private fun sampleQuality(bitmap: Bitmap): ImageQuality {
    val full = sampleRegionQuality(bitmap, 0, 0, bitmap.width, bitmap.height)
    val crop = GuideBoxCrop.computeSquareCrop(bitmap.width, bitmap.height)
    val center = sampleRegionQuality(bitmap, crop.left, crop.top, crop.size, crop.size)
    return ImageQuality(
      meanLuma = center.meanLuma,
      stdDevLuma = center.stdDevLuma,
      isTooDark = center.isTooDark,
      isLikelyBlocked = full.isLikelyBlocked,
      isOverexposed = center.isOverexposed,
    )
  }

  private fun sampleRegionQuality(
    bitmap: Bitmap,
    left: Int,
    top: Int,
    regionWidth: Int,
    regionHeight: Int,
  ): ImageQuality {
    val grid = 16
    val samples = IntArray(grid * grid)
    val stepX = (regionWidth / grid).coerceAtLeast(1)
    val stepY = (regionHeight / grid).coerceAtLeast(1)
    var idx = 0
    for (gy in 0 until grid) {
      val y = (top + gy * stepY).coerceIn(0, bitmap.height - 1)
      for (gx in 0 until grid) {
        val x = (left + gx * stepX).coerceIn(0, bitmap.width - 1)
        val px = bitmap.getPixel(x, y)
        val r = (px shr 16) and 0xFF
        val g = (px shr 8) and 0xFF
        val b = px and 0xFF
        samples[idx++] = (0.299 * r + 0.587 * g + 0.114 * b).toInt()
      }
    }
    return ImageQualityAnalyzer.analyzeLumaSamples(samples)
  }
}
