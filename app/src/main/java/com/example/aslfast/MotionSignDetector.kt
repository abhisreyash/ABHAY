package com.example.aslfast

import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import kotlin.math.abs
import kotlin.math.hypot

data class MotionEvent(
  val letter: String,
  val timestampMs: Long,
)

/**
 * Detects the two dynamic ASL alphabet letters ("J" and "Z") from a rolling fingertip
 * trajectory buffer with a 750ms cooldown between triggers.
 */
class MotionSignDetector(
  private val cooldownMs: Long = DEFAULT_COOLDOWN_MS,
  private val maxHistoryMs: Long = DEFAULT_HISTORY_WINDOW_MS,
  private val maxSamples: Int = DEFAULT_MAX_SAMPLES,
) {

  private data class Sample(
    val timestampMs: Long,
    val x: Float,
    val y: Float,
  )

  private val pinkyHistory = ArrayDeque<Sample>(maxSamples)
  private val indexHistory = ArrayDeque<Sample>(maxSamples)
  private var lastTriggerMs: Long = Long.MIN_VALUE / 2

  /**
   * Feeds the latest 21 normalized hand landmarks and returns a [MotionEvent] for `"J"` or `"Z"`
   * when motion criteria are met outside the cooldown window.
   */
  fun detect(landmarks: List<NormalizedLandmark>, timestampMs: Long): MotionEvent? {
    if (landmarks.size < AslFeatureExtractor.LANDMARK_COUNT) {
      reset()
      return null
    }

    val indexExtended = isFingerExtended(landmarks, tip = 8, pip = 6)
    val middleExtended = isFingerExtended(landmarks, tip = 12, pip = 10)
    val ringExtended = isFingerExtended(landmarks, tip = 16, pip = 14)
    val pinkyExtended = isFingerExtended(landmarks, tip = 20, pip = 18)

    val isJPosture = pinkyExtended && !indexExtended && !middleExtended && !ringExtended
    val isZPosture = indexExtended && !middleExtended && !ringExtended && !pinkyExtended

    if (isJPosture) {
      val tip = landmarks[20]
      appendSample(pinkyHistory, timestampMs, tip.x(), tip.y())
    } else {
      pinkyHistory.clear()
    }

    if (isZPosture) {
      val tip = landmarks[8]
      appendSample(indexHistory, timestampMs, tip.x(), tip.y())
    } else {
      indexHistory.clear()
    }

    if (timestampMs - lastTriggerMs < cooldownMs) {
      return null
    }

    if (isJPosture && detectsJ(pinkyHistory)) {
      lastTriggerMs = timestampMs
      pinkyHistory.clear()
      indexHistory.clear()
      return MotionEvent(letter = "J", timestampMs = timestampMs)
    }

    if (isZPosture && detectsZ(indexHistory)) {
      lastTriggerMs = timestampMs
      pinkyHistory.clear()
      indexHistory.clear()
      return MotionEvent(letter = "Z", timestampMs = timestampMs)
    }

    return null
  }

  /**
   * Clears fingertip trajectories (call when hand leaves frame or camera lens flips).
   */
  fun reset() {
    pinkyHistory.clear()
    indexHistory.clear()
  }

  private fun appendSample(buffer: ArrayDeque<Sample>, timestampMs: Long, x: Float, y: Float) {
    buffer.addLast(Sample(timestampMs = timestampMs, x = x, y = y))
    while (buffer.size > maxSamples) {
      buffer.removeFirst()
    }
    val cutoff = timestampMs - maxHistoryMs
    while (buffer.isNotEmpty() && buffer.first().timestampMs < cutoff) {
      buffer.removeFirst()
    }
  }

  private fun detectsJ(history: ArrayDeque<Sample>): Boolean {
    if (history.size < MIN_J_SAMPLES) return false

    val first = history.first()
    val last = history.last()
    val dy = last.y - first.y
    val dx = last.x - first.x

    if (dy <= J_MIN_DOWNWARD_DY || abs(dx) <= J_MIN_HORIZONTAL_DX) return false

    // Confirm downward arc with horizontal curve rather than straight diagonal jitter.
    var maxY = first.y
    for (sample in history) {
      if (sample.y > maxY) {
        maxY = sample.y
      }
    }
    return (maxY - first.y) > J_MIN_DOWNWARD_DY
  }

  private fun detectsZ(history: ArrayDeque<Sample>): Boolean {
    if (history.size < MIN_Z_SAMPLES) return false

    val first = history.first()
    val last = history.last()
    val totalDy = last.y - first.y
    if (totalDy <= Z_MIN_TOTAL_DY) return false

    var minX = first.x
    var maxX = first.x
    for (sample in history) {
      if (sample.x < minX) minX = sample.x
      if (sample.x > maxX) maxX = sample.x
    }
    val horizontalSpan = maxX - minX
    if (horizontalSpan <= Z_MIN_HORIZONTAL_SPAN) return false

    var lastDirection = 0
    var reversals = 0
    var prevX = first.x
    for (i in 1 until history.size) {
      val stepDx = history[i].x - prevX
      if (abs(stepDx) < Z_MIN_STEP_DX) continue
      val direction = if (stepDx > 0f) 1 else -1
      if (lastDirection != 0 && direction != lastDirection) {
        reversals++
      }
      lastDirection = direction
      prevX = history[i].x
    }

    return reversals >= Z_MIN_REVERSALS
  }

  private fun isFingerExtended(
    landmarks: List<NormalizedLandmark>,
    tip: Int,
    pip: Int,
  ): Boolean {
    val wrist = landmarks[0]
    val tipDist = hypot(landmarks[tip].x() - wrist.x(), landmarks[tip].y() - wrist.y())
    val pipDist = hypot(landmarks[pip].x() - wrist.x(), landmarks[pip].y() - wrist.y())
    return tipDist > pipDist * EXTENSION_RATIO
  }

  companion object {
    const val DEFAULT_COOLDOWN_MS = 750L
    const val DEFAULT_HISTORY_WINDOW_MS = 900L
    const val DEFAULT_MAX_SAMPLES = 24

    private const val MIN_J_SAMPLES = 5
    private const val MIN_Z_SAMPLES = 8

    private const val J_MIN_DOWNWARD_DY = 0.08f
    private const val J_MIN_HORIZONTAL_DX = 0.05f

    private const val Z_MIN_TOTAL_DY = 0.05f
    private const val Z_MIN_HORIZONTAL_SPAN = 0.12f
    private const val Z_MIN_STEP_DX = 0.015f
    private const val Z_MIN_REVERSALS = 2

    private const val EXTENSION_RATIO = 1.08f
  }
}
