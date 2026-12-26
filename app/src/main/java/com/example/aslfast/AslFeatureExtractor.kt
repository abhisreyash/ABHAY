package com.example.aslfast

import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import kotlin.math.sqrt

/**
 * Converts 21 MediaPipe hand landmarks into a translation- and scale-invariant
 * 80-float feature vector:
 * - Indices 0..62: 21 wrist-centered, max-norm-scaled (x, y, z) coordinates.
 * - Indices 63..79: 17 normalized Euclidean distances between key landmark pairs.
 */
object AslFeatureExtractor {

  const val LANDMARK_COUNT = 21
  const val COORD_FEATURE_COUNT = LANDMARK_COUNT * 3
  const val DISTANCE_FEATURE_COUNT = 17
  const val FEATURE_COUNT = COORD_FEATURE_COUNT + DISTANCE_FEATURE_COUNT

  private const val EPSILON = 1e-6f

  private val DISTANCE_PAIRS: Array<IntArray> = arrayOf(
    intArrayOf(4, 8),
    intArrayOf(4, 12),
    intArrayOf(4, 16),
    intArrayOf(4, 20),
    intArrayOf(4, 5),
    intArrayOf(4, 9),
    intArrayOf(4, 13),
    intArrayOf(4, 17),
    intArrayOf(0, 4),
    intArrayOf(0, 8),
    intArrayOf(0, 12),
    intArrayOf(0, 16),
    intArrayOf(0, 20),
    intArrayOf(8, 12),
    intArrayOf(12, 16),
    intArrayOf(16, 20),
    intArrayOf(5, 8),
  )

  /**
   * Allocates and returns a new [FloatArray] of length 80 for the given 21 landmarks.
   */
  fun extract(landmarks: List<NormalizedLandmark>): FloatArray {
    val output = FloatArray(FEATURE_COUNT)
    extractInto(landmarks, output)
    return output
  }

  /**
   * Zero-allocation variant that writes the 80 normalized features directly into [out].
   */
  fun extractInto(landmarks: List<NormalizedLandmark>, out: FloatArray) {
    require(landmarks.size >= LANDMARK_COUNT) {
      "Expected at least $LANDMARK_COUNT landmarks, got ${landmarks.size}"
    }
    require(out.size >= FEATURE_COUNT) {
      "Output buffer must hold at least $FEATURE_COUNT floats, got ${out.size}"
    }

    val wrist = landmarks[0]
    val wristX = wrist.x()
    val wristY = wrist.y()
    val wristZ = wrist.z()

    var maxNorm = 0f
    for (i in 0 until LANDMARK_COUNT) {
      val lm = landmarks[i]
      val cx = lm.x() - wristX
      val cy = lm.y() - wristY
      val cz = lm.z() - wristZ
      val base = i * 3
      out[base] = cx
      out[base + 1] = cy
      out[base + 2] = cz

      val norm = sqrt(cx * cx + cy * cy + cz * cz)
      if (norm > maxNorm) {
        maxNorm = norm
      }
    }

    val invScale = 1f / (maxNorm + EPSILON)
    for (i in 0 until COORD_FEATURE_COUNT) {
      out[i] *= invScale
    }

    for (pairIndex in DISTANCE_PAIRS.indices) {
      val a = DISTANCE_PAIRS[pairIndex][0] * 3
      val b = DISTANCE_PAIRS[pairIndex][1] * 3
      val dx = out[a] - out[b]
      val dy = out[a + 1] - out[b + 1]
      val dz = out[a + 2] - out[b + 2]
      out[COORD_FEATURE_COUNT + pairIndex] = sqrt(dx * dx + dy * dy + dz * dz)
    }
  }
}
