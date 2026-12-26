package com.example.aslfast

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import java.io.Closeable
import java.io.IOException

/**
 * Lightweight live-stream wrapper around MediaPipe [HandLandmarker].
 * Bundles and reads `hand_landmarker.task` from app assets and emits single-hand
 * 21-landmark updates without blocking CameraX's capture pipeline.
 */
class HandLandmarkTracker(
  context: Context,
  private val modelAssetName: String = DEFAULT_HAND_MODEL_ASSET,
  private val onLandmarks: (
    landmarks: List<NormalizedLandmark>?,
    imageWidth: Int,
    imageHeight: Int,
    timestampMs: Long,
  ) -> Unit,
  private val onError: (String) -> Unit,
) : Closeable {

  private var landmarker: HandLandmarker? = null
  private val rotationMatrix = Matrix()
  private var reusableBitmap: Bitmap? = null
  private var reusableWidth = 0
  private var reusableHeight = 0

  @Volatile
  private var closed = false

  @Volatile
  private var lastFrameWidth = 1

  @Volatile
  private var lastFrameHeight = 1

  val isAvailable: Boolean
    get() = landmarker != null

  init {
    initialize(context.applicationContext)
  }

  private fun initialize(context: Context) {
    val rootAssets = try {
      context.assets.list("")?.toSet().orEmpty()
    } catch (_: IOException) {
      emptySet()
    }

    if (modelAssetName !in rootAssets) {
      onError("Missing $modelAssetName in app/src/main/assets/")
      return
    }

    try {
      val baseOptions = BaseOptions.builder()
        .setModelAssetPath(modelAssetName)
        .setDelegate(Delegate.CPU)
        .build()

      val options = HandLandmarker.HandLandmarkerOptions.builder()
        .setBaseOptions(baseOptions)
        .setRunningMode(RunningMode.LIVE_STREAM)
        .setNumHands(1)
        .setMinHandDetectionConfidence(0.55f)
        .setMinHandPresenceConfidence(0.5f)
        .setMinTrackingConfidence(0.5f)
        .setResultListener { result: HandLandmarkerResult, _ ->
          if (closed) return@setResultListener
          val hand = result.landmarks().firstOrNull()
          onLandmarks(hand, lastFrameWidth, lastFrameHeight, result.timestampMs())
        }
        .setErrorListener { error ->
          if (!closed) {
            onError(error.message ?: "Hand tracking error")
          }
        }
        .build()

      landmarker = HandLandmarker.createFromOptions(context, options)
    } catch (t: Throwable) {
      onError(t.message ?: "Failed to initialize HandLandmarker")
    }
  }

  /**
   * Analyzes a CameraX RGBA [ImageProxy], rotates it upright, and sends it to MediaPipe.
   * Always closes [imageProxy] before returning.
   */
  fun analyze(imageProxy: ImageProxy) {
    try {
      val activeLandmarker = landmarker ?: return
      if (closed) return

      val sourceBitmap = imageProxy.toBitmap()
      val rotationDegrees = imageProxy.imageInfo.rotationDegrees

      val orientedBitmap = if (rotationDegrees != 0) {
        rotationMatrix.reset()
        rotationMatrix.postRotate(rotationDegrees.toFloat())
        val rotated = Bitmap.createBitmap(
          sourceBitmap,
          0,
          0,
          sourceBitmap.width,
          sourceBitmap.height,
          rotationMatrix,
          false,
        )
        if (rotated !== sourceBitmap) {
          sourceBitmap.recycle()
        }
        rotated
      } else {
        sourceBitmap
      }

      lastFrameWidth = orientedBitmap.width
      lastFrameHeight = orientedBitmap.height

      val mpImage = BitmapImageBuilder(orientedBitmap).build()
      activeLandmarker.detectAsync(mpImage, SystemClock.uptimeMillis())
    } catch (t: Throwable) {
      if (!closed) {
        onError(t.message ?: "Frame analysis error")
      }
    } finally {
      imageProxy.close()
    }
  }

  override fun close() {
    if (closed) return
    closed = true
    try {
      landmarker?.close()
    } catch (_: Throwable) {
      // Ignore close errors.
    }
    landmarker = null
    reusableBitmap?.recycle()
    reusableBitmap = null
    reusableWidth = 0
    reusableHeight = 0
  }

  companion object {
    const val DEFAULT_HAND_MODEL_ASSET = "hand_landmarker.task"
  }
}
