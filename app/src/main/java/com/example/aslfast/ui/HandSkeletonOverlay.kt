package com.example.aslfast.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.aslfast.OverlayPoint
import kotlin.math.max

private val HAND_CONNECTIONS: List<Pair<Int, Int>> = listOf(
  // Thumb
  0 to 1, 1 to 2, 2 to 3, 3 to 4,
  // Index
  0 to 5, 5 to 6, 6 to 7, 7 to 8,
  // Middle
  0 to 9, 9 to 10, 10 to 11, 11 to 12,
  // Ring
  0 to 13, 13 to 14, 14 to 15, 15 to 16,
  // Pinky
  0 to 17, 17 to 18, 18 to 19, 19 to 20,
  // Palm arch
  5 to 9, 9 to 13, 13 to 17,
)

private val FINGERTIP_INDICES = setOf(4, 8, 12, 16, 20)

@Composable
fun HandSkeletonOverlay(
  landmarks: List<OverlayPoint>,
  frameWidth: Int,
  frameHeight: Int,
  mirrorHorizontally: Boolean,
  boneColor: Color,
  jointColor: Color,
  tipHighlightColor: Color,
  modifier: Modifier = Modifier,
) {
  val description = stringResource(R.string.cd_hand_skeleton)

  Canvas(
    modifier = modifier.semantics { contentDescription = description }
  ) {
    if (landmarks.size < 21 || frameWidth <= 0 || frameHeight <= 0) return@Canvas

    // Match PreviewView ScaleType.FILL_CENTER crop transform.
    val scale = max(size.width / frameWidth.toFloat(), size.height / frameHeight.toFloat())
    val scaledWidth = frameWidth * scale
    val scaledHeight = frameHeight * scale
    val offsetX = (size.width - scaledWidth) * 0.5f
    val offsetY = (size.height - scaledHeight) * 0.5f

    val strokePx = 2.5.dp.toPx()
    val glowStrokePx = 6.dp.toPx()
    val jointRadius = 3.5.dp.toPx()
    val tipRadius = 5.dp.toPx()
    val tipHaloRadius = 9.dp.toPx()

    fun mapPoint(index: Int): Offset {
      val lm = landmarks[index]
      val nx = if (mirrorHorizontally) 1f - lm.x else lm.x
      return Offset(
        x = nx * scaledWidth + offsetX,
        y = lm.y * scaledHeight + offsetY,
      )
    }

    for ((startIdx, endIdx) in HAND_CONNECTIONS) {
      val p1 = mapPoint(startIdx)
      val p2 = mapPoint(endIdx)
      drawLine(
        color = boneColor.copy(alpha = 0.22f),
        start = p1,
        end = p2,
        strokeWidth = glowStrokePx,
        cap = StrokeCap.Round,
      )
      drawLine(
        color = boneColor.copy(alpha = 0.88f),
        start = p1,
        end = p2,
        strokeWidth = strokePx,
        cap = StrokeCap.Round,
      )
    }

    for (i in 0 until 21) {
      val point = mapPoint(i)
      if (i in FINGERTIP_INDICES) {
        drawCircle(
          color = tipHighlightColor.copy(alpha = 0.28f),
          radius = tipHaloRadius,
          center = point,
        )
        drawCircle(
          color = tipHighlightColor,
          radius = tipRadius,
          center = point,
        )
      } else {
        drawCircle(
          color = jointColor,
          radius = jointRadius,
          center = point,
        )
      }
    }
  }
}
