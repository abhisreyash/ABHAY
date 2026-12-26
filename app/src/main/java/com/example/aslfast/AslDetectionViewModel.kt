package com.example.aslfast

import android.app.Application
import android.os.SystemClock
import androidx.camera.core.CameraSelector
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OverlayPoint(
  val x: Float,
  val y: Float,
)

data class AslHudUiState(
  val lensFacing: Int = CameraSelector.LENS_FACING_FRONT,
  val classifierStatus: ClassifierStatus = ClassifierStatus.MissingModel("Initializing"),
  val trackerError: String? = null,
  val landmarks: List<OverlayPoint> = emptyList(),
  val frameWidth: Int = 1,
  val frameHeight: Int = 1,
  val isHandDetected: Boolean = false,
  val displayLetter: String? = null,
  val confidence: Float = 0f,
  val isMotionLetter: Boolean = false,
  val inferenceMs: Float = 0f,
  val fps: Int = 0,
  val featureReady: Boolean = false,
  val builtText: String = "",
  val autoSpeakEnabled: Boolean = true,
  val stabilityFrames: Int = 0,
  val requiredStabilityFrames: Int = LetterStabilityTracker.DEFAULT_REQUIRED_FRAMES,
  val lastCommittedLetter: String? = null,
)

class AslDetectionViewModel(application: Application) : AndroidViewModel(application) {

  private val classifier = AslClassifier(application)
  private val motionDetector = MotionSignDetector()
  private val stabilityTracker = LetterStabilityTracker()
  private val featureBuffer = FloatArray(AslFeatureExtractor.FEATURE_COUNT)

  private val _uiState = MutableStateFlow(AslHudUiState())
  val uiState: StateFlow<AslHudUiState> = _uiState.asStateFlow()

  @Volatile
  private var speakCallback: ((String) -> Unit)? = null

  private var motionHoldUntilMs: Long = 0L
  private var motionDecayJob: Job? = null

  private var lastFrameTimestampMs: Long = 0L
  private var smoothedFps: Float = 0f

  init {
    viewModelScope.launch {
      classifier.status.collect { status ->
        _uiState.update { it.copy(classifierStatus = status) }
      }
    }
  }

  /**
   * Attaches the Activity-owned [AslSpeechEngine] speak callback (shut down in `onDestroy()`).
   */
  fun setSpeakCallback(callback: ((String) -> Unit)?) {
    speakCallback = callback
  }

  fun toggleAutoSpeak() {
    _uiState.update { current ->
      current.copy(autoSpeakEnabled = !current.autoSpeakEnabled)
    }
  }

  fun appendSpace() {
    stabilityTracker.resetDuplicateLock()
    _uiState.update { current ->
      if (current.builtText.isEmpty() || current.builtText.endsWith(" ")) {
        current.copy(stabilityFrames = 0)
      } else {
        current.copy(builtText = "${current.builtText} ", stabilityFrames = 0)
      }
    }
  }

  fun deleteLastChar() {
    stabilityTracker.resetDuplicateLock()
    _uiState.update { current ->
      if (current.builtText.isEmpty()) {
        current.copy(stabilityFrames = 0)
      } else {
        current.copy(
          builtText = current.builtText.dropLast(1),
          stabilityFrames = 0,
        )
      }
    }
  }

  fun clearText() {
    stabilityTracker.resetDuplicateLock()
    _uiState.update { current ->
      current.copy(
        builtText = "",
        stabilityFrames = 0,
        lastCommittedLetter = null,
      )
    }
  }

  fun speakBuiltText() {
    val text = _uiState.value.builtText.trim()
    if (text.isNotEmpty()) {
      speakCallback?.invoke(text)
    }
  }

  fun toggleCameraLens() {
    motionDetector.reset()
    stabilityTracker.resetDuplicateLock()
    motionHoldUntilMs = 0L
    motionDecayJob?.cancel()
    _uiState.update { current ->
      val nextLens = if (current.lensFacing == CameraSelector.LENS_FACING_FRONT) {
        CameraSelector.LENS_FACING_BACK
      } else {
        CameraSelector.LENS_FACING_FRONT
      }
      current.copy(
        lensFacing = nextLens,
        landmarks = emptyList(),
        isHandDetected = false,
        displayLetter = null,
        confidence = 0f,
        isMotionLetter = false,
        featureReady = false,
        stabilityFrames = 0,
      )
    }
  }

  fun onTrackerError(message: String) {
    _uiState.update { it.copy(trackerError = message) }
  }

  fun onHandLandmarks(
    rawLandmarks: List<NormalizedLandmark>?,
    imageWidth: Int,
    imageHeight: Int,
    timestampMs: Long,
  ) {
    val nowUptime = SystemClock.uptimeMillis()
    val fps = updateFps(nowUptime)

    if (rawLandmarks.isNullOrEmpty() || rawLandmarks.size < AslFeatureExtractor.LANDMARK_COUNT) {
      motionDetector.reset()
      stabilityTracker.onHandLost()
      val keepMotion = nowUptime < motionHoldUntilMs
      _uiState.update { current ->
        current.copy(
          trackerError = null,
          landmarks = emptyList(),
          frameWidth = imageWidth.coerceAtLeast(1),
          frameHeight = imageHeight.coerceAtLeast(1),
          isHandDetected = false,
          displayLetter = if (keepMotion) current.displayLetter else null,
          confidence = if (keepMotion) current.confidence else 0f,
          isMotionLetter = keepMotion && current.isMotionLetter,
          fps = fps,
          featureReady = false,
          stabilityFrames = 0,
        )
      }
      return
    }

    val overlayPoints = ArrayList<OverlayPoint>(AslFeatureExtractor.LANDMARK_COUNT)
    for (i in 0 until AslFeatureExtractor.LANDMARK_COUNT) {
      val lm = rawLandmarks[i]
      overlayPoints.add(OverlayPoint(x = lm.x(), y = lm.y()))
    }

    // 1. Extract the exact 80-float normalized feature vector.
    AslFeatureExtractor.extractInto(rawLandmarks, featureBuffer)

    // 2. Check dynamic J / Z motion trajectories with 750ms cooldown.
    val motionEvent = motionDetector.detect(rawLandmarks, timestampMs)
    if (motionEvent != null) {
      motionHoldUntilMs = nowUptime + MOTION_BADGE_HOLD_MS
      stabilityTracker.onMotionCommitted(motionEvent.letter)
      scheduleMotionDecay()
      val shouldSpeak = _uiState.value.autoSpeakEnabled
      _uiState.update { current ->
        current.copy(
          trackerError = null,
          landmarks = overlayPoints,
          frameWidth = imageWidth.coerceAtLeast(1),
          frameHeight = imageHeight.coerceAtLeast(1),
          isHandDetected = true,
          displayLetter = motionEvent.letter,
          confidence = 1f,
          isMotionLetter = true,
          fps = fps,
          featureReady = true,
          builtText = current.builtText + motionEvent.letter,
          stabilityFrames = LetterStabilityTracker.DEFAULT_REQUIRED_FRAMES,
          lastCommittedLetter = motionEvent.letter,
        )
      }
      if (shouldSpeak) {
        speakCallback?.invoke(motionEvent.letter)
      }
      return
    }

    // 3. Publish live landmarks immediately; keep active motion badge visible briefly.
    val holdingMotion = nowUptime < motionHoldUntilMs
    _uiState.update { current ->
      current.copy(
        trackerError = null,
        landmarks = overlayPoints,
        frameWidth = imageWidth.coerceAtLeast(1),
        frameHeight = imageHeight.coerceAtLeast(1),
        isHandDetected = true,
        fps = fps,
        featureReady = true,
        isMotionLetter = holdingMotion && current.isMotionLetter,
      )
    }

    // 4. Dispatch zero-allocation LiteRT classification when model assets are present.
    if (!holdingMotion) {
      classifier.classifyAsync(featureBuffer) { prediction ->
        if (SystemClock.uptimeMillis() < motionHoldUntilMs) return@classifyAsync
        val stability = stabilityTracker.onStaticPrediction(
          label = prediction.label,
          confidence = prediction.confidence,
        )
        val committed = stability.committedLetter
        val shouldSpeak = committed != null && _uiState.value.autoSpeakEnabled

        _uiState.update { current ->
          if (!current.isHandDetected) return@update current
          current.copy(
            displayLetter = prediction.label,
            confidence = prediction.confidence,
            inferenceMs = prediction.inferenceMs,
            isMotionLetter = false,
            stabilityFrames = stability.streakFrames,
            builtText = if (committed != null) current.builtText + committed else current.builtText,
            lastCommittedLetter = committed ?: current.lastCommittedLetter,
          )
        }
        if (shouldSpeak && committed != null) {
          speakCallback?.invoke(committed)
        }
      }
    }
  }

  private fun updateFps(nowMs: Long): Int {
    val prev = lastFrameTimestampMs
    lastFrameTimestampMs = nowMs
    if (prev == 0L || nowMs <= prev) return smoothedFps.toInt()
    val instant = 1000f / (nowMs - prev).coerceAtLeast(1L)
    smoothedFps = if (smoothedFps == 0f) instant else (smoothedFps * 0.8f + instant * 0.2f)
    return smoothedFps.toInt().coerceIn(0, 120)
  }

  private fun scheduleMotionDecay() {
    motionDecayJob?.cancel()
    motionDecayJob = viewModelScope.launch {
      delay(MOTION_BADGE_HOLD_MS)
      _uiState.update { current ->
        if (!current.isMotionLetter) return@update current
        val fallbackReset = current.classifierStatus !is ClassifierStatus.Ready
        current.copy(
          isMotionLetter = false,
          displayLetter = if (fallbackReset) null else current.displayLetter,
          confidence = if (fallbackReset) 0f else current.confidence,
          stabilityFrames = 0,
        )
      }
    }
  }

  override fun onCleared() {
    motionDecayJob?.cancel()
    speakCallback = null
    classifier.close()
    super.onCleared()
  }

  companion object {
    private const val MOTION_BADGE_HOLD_MS = 1100L
  }
}
