package com.example.aslfast.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.Cameraswitch
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SpaceBar
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.aslfast.AslDetectionViewModel
import com.example.aslfast.AslHudUiState
import com.example.aslfast.ClassifierStatus
import com.example.ui.theme.SlateGlass
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun AslHudScreen(
  viewModel: AslDetectionViewModel,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()

  var hasCameraPermission by remember {
    mutableStateOf(hasCameraPermission(context))
  }
  var hasRequestedOnce by remember { mutableStateOf(false) }

  val permissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    hasCameraPermission = granted
    hasRequestedOnce = true
  }

  // Re-check permission when returning from system Settings.
  DisposableEffect(lifecycleOwner, context) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        hasCameraPermission = hasCameraPermission(context)
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background),
  ) {
    if (hasCameraPermission) {
      ActiveViewfinderContent(
        uiState = uiState,
        onFlipCamera = viewModel::toggleCameraLens,
        onToggleAutoSpeak = viewModel::toggleAutoSpeak,
        onSpace = viewModel::appendSpace,
        onDelete = viewModel::deleteLastChar,
        onClear = viewModel::clearText,
        onSpeakWord = viewModel::speakBuiltText,
        onLandmarks = viewModel::onHandLandmarks,
        onTrackerError = viewModel::onTrackerError,
      )
    } else {
      PermissionGate(
        wasDenied = hasRequestedOnce,
        onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
        onOpenSettings = { openAppSettings(context) },
      )
    }
  }
}

@Composable
private fun ActiveViewfinderContent(
  uiState: AslHudUiState,
  onFlipCamera: () -> Unit,
  onToggleAutoSpeak: () -> Unit,
  onSpace: () -> Unit,
  onDelete: () -> Unit,
  onClear: () -> Unit,
  onSpeakWord: () -> Unit,
  onLandmarks: (
    landmarks: List<NormalizedLandmark>?,
    imageWidth: Int,
    imageHeight: Int,
    timestampMs: Long,
  ) -> Unit,
  onTrackerError: (String) -> Unit,
) {
  val isFrontCamera = uiState.lensFacing == CameraSelector.LENS_FACING_FRONT
  val accentColor by animateColorAsState(
    targetValue = when {
      uiState.isMotionLetter -> MaterialTheme.colorScheme.secondary
      uiState.isHandDetected -> MaterialTheme.colorScheme.primary
      else -> MaterialTheme.colorScheme.outline
    },
    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
    label = "hud_accent",
  )

  Box(modifier = Modifier.fillMaxSize()) {
    CameraViewfinder(
      lensFacing = uiState.lensFacing,
      modifier = Modifier
        .fillMaxSize()
        .testTag("camera_preview"),
      onLandmarks = onLandmarks,
      onError = onTrackerError,
    )

    // Subtle edge vignette for crisp HUD legibility over bright backgrounds.
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            0f to Color(0xA6090D12),
            0.20f to Color.Transparent,
            0.55f to Color.Transparent,
            1f to Color(0xD9090D12),
          )
        ),
    )

    // Minimal optical viewfinder corner reticles.
    ViewfinderReticle(
      color = accentColor.copy(alpha = if (uiState.isHandDetected) 0.7f else 0.35f),
      modifier = Modifier
        .fillMaxSize()
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(start = 24.dp, end = 24.dp, top = 92.dp, bottom = 310.dp),
    )

    // Real-time 21-point hand skeleton overlay aligned to PreviewView FILL_CENTER.
    HandSkeletonOverlay(
      landmarks = uiState.landmarks,
      frameWidth = uiState.frameWidth,
      frameHeight = uiState.frameHeight,
      mirrorHorizontally = isFrontCamera,
      boneColor = MaterialTheme.colorScheme.primary,
      jointColor = MaterialTheme.colorScheme.onBackground,
      tipHighlightColor = if (uiState.isMotionLetter) {
        MaterialTheme.colorScheme.secondary
      } else {
        MaterialTheme.colorScheme.primary
      },
      modifier = Modifier.fillMaxSize(),
    )

    // Top HUD bar: status pill + Auto-Speak ON/OFF toggle + 48dp flip button.
    Row(
      modifier = Modifier
        .align(Alignment.TopCenter)
        .fillMaxWidth()
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(horizontal = 16.dp, vertical = 12.dp)
        .widthIn(max = 600.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      StatusTelemetryPill(
        uiState = uiState,
        modifier = Modifier.weight(1f, fill = false),
      )

      Spacer(modifier = Modifier.weight(1f))

      AutoSpeakTogglePill(
        enabled = uiState.autoSpeakEnabled,
        onToggle = onToggleAutoSpeak,
      )

      Surface(
        shape = CircleShape,
        color = SlateGlass,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      ) {
        IconButton(
          onClick = onFlipCamera,
          modifier = Modifier.testTag("flip_camera_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Cameraswitch,
            contentDescription = stringResource(R.string.cd_flip_camera),
            tint = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.size(22.dp),
          )
        }
      }
    }

    // Bottom glassmorphic focal readout + Word Builder strip & actions.
    BottomReadoutCard(
      uiState = uiState,
      accentColor = accentColor,
      onSpace = onSpace,
      onDelete = onDelete,
      onClear = onClear,
      onSpeakWord = onSpeakWord,
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .windowInsetsPadding(WindowInsets.navigationBars)
        .padding(horizontal = 16.dp, vertical = 14.dp)
        .fillMaxWidth()
        .widthIn(max = 540.dp),
    )
  }
}

@Composable
private fun AutoSpeakTogglePill(
  enabled: Boolean,
  onToggle: () -> Unit,
) {
  val description = stringResource(R.string.cd_auto_speak)
  val tint by animateColorAsState(
    targetValue = if (enabled) {
      MaterialTheme.colorScheme.secondary
    } else {
      MaterialTheme.colorScheme.onSurfaceVariant
    },
    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
    label = "auto_speak_tint",
  )

  Surface(
    onClick = onToggle,
    shape = CircleShape,
    color = if (enabled) {
      MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)
    } else {
      SlateGlass
    },
    border = BorderStroke(
      width = 1.dp,
      color = if (enabled) {
        MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)
      } else {
        MaterialTheme.colorScheme.outline
      },
    ),
    modifier = Modifier
      .heightIn(min = 48.dp)
      .semantics { contentDescription = description }
      .testTag("auto_speak_toggle"),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(
        imageVector = if (enabled) {
          Icons.AutoMirrored.Rounded.VolumeUp
        } else {
          Icons.AutoMirrored.Rounded.VolumeOff
        },
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(17.dp),
      )
      Text(
        text = stringResource(if (enabled) R.string.auto_speak_on else R.string.auto_speak_off),
        style = MaterialTheme.typography.labelMedium,
        color = tint,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun StatusTelemetryPill(
  uiState: AslHudUiState,
  modifier: Modifier = Modifier,
) {
  val statusLabel: String
  val statusColor: Color
  when {
    uiState.trackerError != null -> {
      statusLabel = stringResource(R.string.status_hand_error)
      statusColor = MaterialTheme.colorScheme.error
    }
    uiState.classifierStatus is ClassifierStatus.Error -> {
      statusLabel = stringResource(R.string.status_error)
      statusColor = MaterialTheme.colorScheme.error
    }
    uiState.classifierStatus is ClassifierStatus.MissingModel -> {
      statusLabel = stringResource(R.string.status_fallback)
      statusColor = MaterialTheme.colorScheme.tertiary
    }
    uiState.isHandDetected -> {
      statusLabel = stringResource(R.string.status_tracking)
      statusColor = MaterialTheme.colorScheme.secondary
    }
    else -> {
      statusLabel = stringResource(R.string.status_ready)
      statusColor = MaterialTheme.colorScheme.primary
    }
  }

  val pulseTransition = rememberInfiniteTransition(label = "status_pulse")
  val pulseAlpha by pulseTransition.animateFloat(
    initialValue = 1f,
    targetValue = 0.35f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 850),
      repeatMode = RepeatMode.Reverse,
    ),
    label = "pulse_alpha",
  )

  Surface(
    shape = CircleShape,
    color = SlateGlass,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    modifier = modifier.testTag("status_pill"),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
      Box(
        modifier = Modifier
          .size(8.dp)
          .alpha(if (uiState.isHandDetected) pulseAlpha else 1f)
          .clip(CircleShape)
          .background(statusColor),
      )
      Text(
        text = statusLabel,
        style = MaterialTheme.typography.labelMedium,
        color = statusColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (uiState.fps > 0) {
        Text(
          text = "${uiState.fps}fps",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
        )
      }
      if (uiState.inferenceMs > 0f && uiState.classifierStatus is ClassifierStatus.Ready) {
        Text(
          text = "${String.format(Locale.US, "%.1f", uiState.inferenceMs)}ms",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
        )
      }
    }
  }
}

@Composable
private fun BottomReadoutCard(
  uiState: AslHudUiState,
  accentColor: Color,
  onSpace: () -> Unit,
  onDelete: () -> Unit,
  onClear: () -> Unit,
  onSpeakWord: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val letterDescription = stringResource(R.string.cd_detected_letter)
  val builtTextDescription = stringResource(R.string.cd_built_text)
  val idleGlyph = stringResource(R.string.idle_glyph)
  val shownGlyph = uiState.displayLetter ?: idleGlyph

  val animatedConfidence by animateFloatAsState(
    targetValue = if (uiState.displayLetter != null) uiState.confidence.coerceIn(0f, 1f) else 0f,
    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
    label = "confidence_bar",
  )

  val helperText = when {
    uiState.trackerError != null -> uiState.trackerError
    uiState.classifierStatus is ClassifierStatus.MissingModel && !uiState.isMotionLetter ->
      stringResource(R.string.hint_missing_tflite)
    uiState.classifierStatus is ClassifierStatus.Error ->
      uiState.classifierStatus.message
    !uiState.isHandDetected -> stringResource(R.string.hint_show_hand)
    uiState.featureReady && uiState.displayLetter == null -> stringResource(R.string.hint_features_ready)
    else -> null
  }

  val scrollState = rememberScrollState()
  LaunchedEffect(uiState.builtText) {
    scrollState.animateScrollTo(scrollState.maxValue)
  }

  val hasText = uiState.builtText.isNotEmpty()
  val hasSpeakableText = uiState.builtText.isNotBlank()

  Surface(
    shape = RoundedCornerShape(24.dp),
    color = SlateGlass,
    border = BorderStroke(
      width = 1.dp,
      color = if (uiState.isMotionLetter) {
        MaterialTheme.colorScheme.secondary.copy(alpha = 0.8f)
      } else {
        MaterialTheme.colorScheme.outline
      },
    ),
    modifier = modifier.testTag("readout_card"),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Live letter focal readout row
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Box(
          modifier = Modifier
            .size(76.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
              if (uiState.displayLetter != null) {
                accentColor.copy(alpha = 0.14f)
              } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
              }
            )
            .border(
              width = 1.dp,
              color = accentColor.copy(alpha = if (uiState.displayLetter != null) 0.55f else 0.25f),
              shape = RoundedCornerShape(16.dp),
            )
            .semantics { contentDescription = letterDescription }
            .testTag("detected_letter_text"),
          contentAlignment = Alignment.Center,
        ) {
          AnimatedContent(
            targetState = shownGlyph,
            transitionSpec = {
              (fadeIn(tween(110)) + scaleIn(initialScale = 0.82f)) togetherWith fadeOut(tween(90))
            },
            label = "letter_glyph",
          ) { glyph ->
            Text(
              text = glyph,
              style = MaterialTheme.typography.displayLarge.copy(
                fontSize = MaterialTheme.typography.displayLarge.fontSize * 0.78f,
                lineHeight = MaterialTheme.typography.displayLarge.lineHeight * 0.78f,
              ),
              color = if (glyph == idleGlyph) {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
              } else {
                MaterialTheme.colorScheme.onBackground
              },
              maxLines = 1,
            )
          }
        }

        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            val modeLabel = if (uiState.isMotionLetter) {
              stringResource(R.string.badge_motion)
            } else {
              stringResource(R.string.badge_static)
            }
            val modeColor = if (uiState.isMotionLetter) {
              MaterialTheme.colorScheme.secondary
            } else {
              MaterialTheme.colorScheme.primary
            }

            Row(
              modifier = Modifier
                .clip(CircleShape)
                .background(modeColor.copy(alpha = 0.15f))
                .padding(horizontal = 9.dp, vertical = 3.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Icon(
                imageVector = if (uiState.isMotionLetter) {
                  Icons.Rounded.AutoAwesome
                } else {
                  Icons.Rounded.PanTool
                },
                contentDescription = null,
                tint = modeColor,
                modifier = Modifier.size(12.dp),
              )
              Text(
                text = modeLabel,
                style = MaterialTheme.typography.labelSmall,
                color = modeColor,
                fontWeight = FontWeight.SemiBold,
              )
            }

            val percentText = if (uiState.displayLetter != null) {
              "${(animatedConfidence * 100f).roundToInt()}%"
            } else {
              "--%"
            }
            Text(
              text = percentText,
              style = MaterialTheme.typography.labelLarge,
              color = if (uiState.displayLetter != null) {
                MaterialTheme.colorScheme.onBackground
              } else {
                MaterialTheme.colorScheme.onSurfaceVariant
              },
            )
          }

          // Confidence bar
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(6.dp)
              .clip(CircleShape)
              .background(MaterialTheme.colorScheme.surfaceVariant),
          ) {
            Box(
              modifier = Modifier
                .fillMaxWidth(animatedConfidence)
                .height(6.dp)
                .clip(CircleShape)
                .background(accentColor),
            )
          }

          // 7-frame stability lock segments or subtle helper text
          if (uiState.classifierStatus is ClassifierStatus.Ready && uiState.isHandDetected) {
            StabilityLockMeter(
              currentFrames = uiState.stabilityFrames,
              requiredFrames = uiState.requiredStabilityFrames,
              activeColor = accentColor,
            )
          } else if (helperText != null) {
            Text(
              text = helperText,
              style = MaterialTheme.typography.bodySmall,
              color = when {
                uiState.trackerError != null || uiState.classifierStatus is ClassifierStatus.Error ->
                  MaterialTheme.colorScheme.error
                uiState.classifierStatus is ClassifierStatus.MissingModel ->
                  MaterialTheme.colorScheme.tertiary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
              },
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }

      HorizontalDivider(
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
      )

      // Word Builder Strip
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 44.dp)
          .clip(RoundedCornerShape(12.dp))
          .background(MaterialTheme.colorScheme.background.copy(alpha = 0.72f))
          .border(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.8f),
            shape = RoundedCornerShape(12.dp),
          )
          .padding(horizontal = 14.dp, vertical = 10.dp)
          .semantics { contentDescription = builtTextDescription }
          .testTag("built_text_strip"),
        contentAlignment = Alignment.CenterStart,
      ) {
        Row(
          modifier = Modifier.horizontalScroll(scrollState),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (hasText) {
            Text(
              text = uiState.builtText,
              style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.SemiBold,
                letterSpacing = MaterialTheme.typography.labelLarge.letterSpacing,
              ),
              color = MaterialTheme.colorScheme.onBackground,
              maxLines = 1,
            )
          } else {
            Text(
              text = stringResource(R.string.word_builder_placeholder),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
              maxLines = 1,
            )
          }
        }
      }

      // Word Builder Actions: Space / Delete / Clear
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        WordActionButton(
          label = stringResource(R.string.action_space),
          icon = Icons.Rounded.SpaceBar,
          enabled = hasText && !uiState.builtText.endsWith(" "),
          onClick = onSpace,
          modifier = Modifier
            .weight(1f)
            .testTag("space_button"),
        )
        WordActionButton(
          label = stringResource(R.string.action_delete),
          icon = Icons.AutoMirrored.Rounded.Backspace,
          enabled = hasText,
          onClick = onDelete,
          modifier = Modifier
            .weight(1f)
            .testTag("delete_button"),
        )
        WordActionButton(
          label = stringResource(R.string.action_clear),
          icon = Icons.Rounded.Close,
          enabled = hasText,
          onClick = onClear,
          modifier = Modifier
            .weight(1f)
            .testTag("clear_button"),
        )
      }

      // Primary Speak Word control
      Button(
        onClick = onSpeakWord,
        enabled = hasSpeakableText,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
          containerColor = MaterialTheme.colorScheme.primary,
          contentColor = MaterialTheme.colorScheme.onPrimary,
          disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
          disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("speak_word_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = stringResource(R.string.action_speak_word),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
        )
      }
    }
  }
}

@Composable
private fun StabilityLockMeter(
  currentFrames: Int,
  requiredFrames: Int,
  activeColor: Color,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Row(
      modifier = Modifier.weight(1f),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      for (step in 1..requiredFrames) {
        val filled = step <= currentFrames
        Box(
          modifier = Modifier
            .weight(1f)
            .height(4.dp)
            .clip(CircleShape)
            .background(
              if (filled) activeColor else MaterialTheme.colorScheme.surfaceVariant
            ),
        )
      }
    }
    Text(
      text = stringResource(R.string.lock_progress, currentFrames.coerceIn(0, requiredFrames), requiredFrames),
      style = MaterialTheme.typography.labelSmall,
      color = if (currentFrames >= requiredFrames) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
    )
  }
}

@Composable
private fun WordActionButton(
  label: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  enabled: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  OutlinedButton(
    onClick = onClick,
    enabled = enabled,
    shape = RoundedCornerShape(12.dp),
    border = BorderStroke(
      width = 1.dp,
      color = if (enabled) {
        MaterialTheme.colorScheme.outline
      } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
      },
    ),
    colors = ButtonDefaults.outlinedButtonColors(
      containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
      contentColor = MaterialTheme.colorScheme.onBackground,
      disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
      disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
    ),
    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
    modifier = modifier.heightIn(min = 48.dp),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      modifier = Modifier.size(16.dp),
    )
    Spacer(modifier = Modifier.width(4.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      fontWeight = FontWeight.Medium,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun ViewfinderReticle(
  color: Color,
  modifier: Modifier = Modifier,
) {
  Canvas(modifier = modifier) {
    val arm = 22.dp.toPx()
    val stroke = 2.dp.toPx()
    val w = size.width
    val h = size.height

    if (w < arm * 2 || h < arm * 2) return@Canvas

    // Top-left
    drawLine(color, Offset(0f, arm), Offset(0f, 0f), stroke, StrokeCap.Round)
    drawLine(color, Offset(0f, 0f), Offset(arm, 0f), stroke, StrokeCap.Round)
    // Top-right
    drawLine(color, Offset(w - arm, 0f), Offset(w, 0f), stroke, StrokeCap.Round)
    drawLine(color, Offset(w, 0f), Offset(w, arm), stroke, StrokeCap.Round)
    // Bottom-left
    drawLine(color, Offset(0f, h - arm), Offset(0f, h), stroke, StrokeCap.Round)
    drawLine(color, Offset(0f, h), Offset(arm, h), stroke, StrokeCap.Round)
    // Bottom-right
    drawLine(color, Offset(w - arm, h), Offset(w, h), stroke, StrokeCap.Round)
    drawLine(color, Offset(w, h), Offset(w, h - arm), stroke, StrokeCap.Round)
  }
}

@Composable
private fun PermissionGate(
  wasDenied: Boolean,
  onRequestPermission: () -> Unit,
  onOpenSettings: () -> Unit,
) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(
        Brush.radialGradient(
          colors = listOf(
            Color(0xFF0E222B),
            MaterialTheme.colorScheme.background,
          ),
          radius = 900f,
        )
      )
      .windowInsetsPadding(WindowInsets.safeDrawing)
      .padding(24.dp),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      shape = RoundedCornerShape(28.dp),
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      modifier = Modifier
        .fillMaxWidth()
        .widthIn(max = 420.dp),
    ) {
      Column(
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Box(
          modifier = Modifier
            .size(64.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), CircleShape),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Outlined.Videocam,
            contentDescription = stringResource(R.string.cd_camera_permission_icon),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(30.dp),
          )
        }

        Text(
          text = stringResource(R.string.permission_title),
          style = MaterialTheme.typography.headlineMedium,
          color = MaterialTheme.colorScheme.onBackground,
          textAlign = TextAlign.Center,
        )

        Text(
          text = if (wasDenied) {
            stringResource(R.string.permission_denied_hint)
          } else {
            stringResource(R.string.permission_body)
          },
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(4.dp))

        Button(
          onClick = onRequestPermission,
          shape = RoundedCornerShape(14.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .testTag("enable_camera_button"),
        ) {
          Text(
            text = stringResource(R.string.permission_button_enable),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
          )
        }

        if (wasDenied) {
          OutlinedButton(
            onClick = onOpenSettings,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("open_settings_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Settings,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = stringResource(R.string.permission_button_settings),
              style = MaterialTheme.typography.bodyMedium,
            )
          }
        }
      }
    }
  }
}

private fun hasCameraPermission(context: Context): Boolean =
  ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
    PackageManager.PERMISSION_GRANTED

private fun openAppSettings(context: Context) {
  val intent = Intent(
    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
    Uri.fromParts("package", context.packageName, null),
  ).apply {
    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  }
  context.startActivity(intent)
}
