package com.example.aslfast

import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AslContractUnitTest {

  private fun syntheticLandmarks(): List<NormalizedLandmark> {
    // Simple deterministic 21-point hand shifted away from origin to test wrist centering.
    return List(21) { i ->
      val x = 0.25f + (i % 5) * 0.04f
      val y = 0.30f + (i / 5) * 0.07f
      val z = -0.01f * (i % 3)
      NormalizedLandmark.create(x, y, z)
    }
  }

  @Test
  fun featureExtractor_matchesExact80FloatKaggleContract() {
    val lms = syntheticLandmarks()
    val features = AslFeatureExtractor.extract(lms)

    assertEquals(80, features.size)
    // Wrist (index 0) is centered at origin.
    assertEquals(0f, features[0], 1e-6f)
    assertEquals(0f, features[1], 1e-6f)
    assertEquals(0f, features[2], 1e-6f)

    // Max Euclidean norm across the 21 centered points is scaled to 1.0 (minus epsilon effect).
    var maxNorm = 0f
    for (i in 0 until 21) {
      val b = i * 3
      val norm = sqrt(
        features[b] * features[b] +
          features[b + 1] * features[b + 1] +
          features[b + 2] * features[b + 2]
      )
      if (norm > maxNorm) maxNorm = norm
    }
    assertTrue("Expected maxNorm ~ 1.0f, got $maxNorm", abs(maxNorm - 1f) < 1e-4f)

    // Verify exact 17 distance pair order at indices 63..79.
    val expectedPairs = listOf(
      4 to 8, 4 to 12, 4 to 16, 4 to 20,
      4 to 5, 4 to 9, 4 to 13, 4 to 17,
      0 to 4, 0 to 8, 0 to 12, 0 to 16, 0 to 20,
      8 to 12, 12 to 16, 16 to 20, 5 to 8,
    )
    expectedPairs.forEachIndexed { idx, (a, b) ->
      val ab = a * 3
      val bb = b * 3
      val dx = features[ab] - features[bb]
      val dy = features[ab + 1] - features[bb + 1]
      val dz = features[ab + 2] - features[bb + 2]
      val expectedDist = sqrt(dx * dx + dy * dy + dz * dz)
      assertEquals("Pair $idx ($a,$b)", expectedDist, features[63 + idx], 1e-6f)
    }
  }

  @Test
  fun classifierContract_matchesExact24StaticLabels() {
    assertEquals(80, AslClassifier.EXPECTED_INPUT_SIZE)
    assertEquals(24, AslClassifier.EXPECTED_CLASS_COUNT)
    val expected = listOf(
      "A", "B", "C", "D", "E", "F", "G", "H", "I",
      "K", "L", "M", "N", "O", "P", "Q", "R", "S",
      "T", "U", "V", "W", "X", "Y",
    )
    assertEquals(expected, AslClassifier.EXPECTED_STATIC_LABELS)
    assertTrue("J" !in AslClassifier.EXPECTED_STATIC_LABELS)
    assertTrue("Z" !in AslClassifier.EXPECTED_STATIC_LABELS)
  }

  @Test
  fun stabilityTracker_requires7ConsecutiveFramesAndPreventsDuplicates() {
    val tracker = LetterStabilityTracker(confidenceThreshold = 0.86f, requiredFrames = 7)

    // 6 frames below threshold commit count.
    repeat(6) {
      val update = tracker.onStaticPrediction("A", 0.90f)
      assertNull(update.committedLetter)
    }
    // 7th frame commits "A".
    val commit = tracker.onStaticPrediction("A", 0.92f)
    assertEquals("A", commit.committedLetter)

    // Holding "A" past commit does NOT emit duplicates.
    repeat(10) {
      assertNull(tracker.onStaticPrediction("A", 0.95f).committedLetter)
    }

    // Sub-threshold frame resets pending streak for a new letter "B".
    repeat(4) {
      assertNull(tracker.onStaticPrediction("B", 0.91f).committedLetter)
    }
    assertNull(tracker.onStaticPrediction("B", 0.80f).committedLetter)
    repeat(6) {
      assertNull(tracker.onStaticPrediction("B", 0.91f).committedLetter)
    }
    assertEquals("B", tracker.onStaticPrediction("B", 0.91f).committedLetter)

    // Dropping hand resets duplicate lock so "B" can be signed again.
    tracker.onHandLost()
    repeat(6) {
      assertNull(tracker.onStaticPrediction("B", 0.90f).committedLetter)
    }
    assertNotNull(tracker.onStaticPrediction("B", 0.90f).committedLetter)
  }
}
