package com.example.aslfast

/**
 * Pure Kotlin 7-frame stability gate that prevents flickering letters and duplicate repeats
 * before committing a sign to the word builder and triggering Auto-Speak.
 */
class LetterStabilityTracker(
  private val confidenceThreshold: Float = DEFAULT_CONFIDENCE_THRESHOLD,
  private val requiredFrames: Int = DEFAULT_REQUIRED_FRAMES,
) {

  data class StabilityUpdate(
    val committedLetter: String? = null,
    val candidateLetter: String? = null,
    val streakFrames: Int = 0,
  )

  private var candidateLetter: String? = null
  private var streakFrames: Int = 0
  private var lastCommittedLetter: String? = null

  /**
   * Evaluates one static prediction frame.
   * Commits when [confidence] >= `0.86f` for `7` consecutive frames with the same [label],
   * provided it is not a duplicate of the most recently committed letter.
   */
  fun onStaticPrediction(label: String, confidence: Float): StabilityUpdate {
    if (label.isBlank() || confidence < confidenceThreshold) {
      candidateLetter = null
      streakFrames = 0
      return StabilityUpdate(committedLetter = null, candidateLetter = null, streakFrames = 0)
    }

    if (label == lastCommittedLetter) {
      candidateLetter = label
      streakFrames = 0
      return StabilityUpdate(committedLetter = null, candidateLetter = label, streakFrames = 0)
    }

    if (label == candidateLetter) {
      streakFrames++
    } else {
      candidateLetter = label
      streakFrames = 1
    }

    return if (streakFrames >= requiredFrames) {
      lastCommittedLetter = label
      streakFrames = 0
      StabilityUpdate(committedLetter = label, candidateLetter = label, streakFrames = requiredFrames)
    } else {
      StabilityUpdate(
        committedLetter = null,
        candidateLetter = candidateLetter,
        streakFrames = streakFrames,
      )
    }
  }

  /**
   * Records a committed dynamic motion letter ("J" or "Z") and clears pending static frames.
   */
  fun onMotionCommitted(letter: String) {
    lastCommittedLetter = letter
    candidateLetter = null
    streakFrames = 0
  }

  /**
   * Resets pending streak and duplicate lock when no hand is detected in frame,
   * so re-raising the same letter can be committed intentionally.
   */
  fun onHandLost() {
    candidateLetter = null
    streakFrames = 0
    lastCommittedLetter = null
  }

  /**
   * Clears the duplicate lock after explicit word-builder edits (Space, Delete, Clear)
   * or lens switches.
   */
  fun resetDuplicateLock() {
    candidateLetter = null
    streakFrames = 0
    lastCommittedLetter = null
  }

  companion object {
    const val DEFAULT_CONFIDENCE_THRESHOLD = 0.86f
    const val DEFAULT_REQUIRED_FRAMES = 7
  }
}
