package com.example.aslfast.ui

import android.content.Context
import android.view.ViewGroup
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.aslfast.HandLandmarkTracker
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import java.util.concurrent.Executors

@Composable
fun CameraViewfinder(
  lensFacing: Int,
  modifier: Modifier = Modifier,
  onLandmarks: (
    landmarks: List<NormalizedLandmark>?,
    imageWidth: Int,
    imageHeight: Int,
    timestampMs: Long,
  ) -> Unit,
  onError: (String) -> Unit,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  val currentOnLandmarks by rememberUpdatedState(onLandmarks)
  val currentOnError by rememberUpdatedState(onError)

  val analyzerExecutor = remember {
    Executors.newSingleThreadExecutor { runnable ->
      Thread(runnable, "asl-camera-analyzer").apply { isDaemon = true }
    }
  }

  val previewView = remember(context) {
    PreviewView(context).apply {
      layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
      )
      scaleType = PreviewView.ScaleType.FILL_CENTER
      implementationMode = PreviewView.ImplementationMode.COMPATIBLE
    }
  }

  val tracker = remember(context) {
    HandLandmarkTracker(
      context = context,
      onLandmarks = { landmarks, width, height, timestampMs ->
        currentOnLandmarks(landmarks, width, height, timestampMs)
      },
      onError = { message ->
        currentOnError(message)
      },
    )
  }

  DisposableEffect(Unit) {
    onDispose {
      tracker.close()
      analyzerExecutor.shutdown()
    }
  }

  LaunchedEffect(lensFacing, lifecycleOwner, previewView, tracker) {
    bindCameraUseCases(
      context = context,
      lifecycleOwner = lifecycleOwner,
      previewView = previewView,
      lensFacing = lensFacing,
      analyzerExecutor = analyzerExecutor,
      tracker = tracker,
      onError = { currentOnError(it) },
    )
  }

  AndroidView(
    factory = { previewView },
    modifier = modifier,
  )
}

private fun bindCameraUseCases(
  context: Context,
  lifecycleOwner: androidx.lifecycle.LifecycleOwner,
  previewView: PreviewView,
  lensFacing: Int,
  analyzerExecutor: java.util.concurrent.ExecutorService,
  tracker: HandLandmarkTracker,
  onError: (String) -> Unit,
) {
  val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
  cameraProviderFuture.addListener(
    {
      try {
        val cameraProvider = cameraProviderFuture.get()
        val preview = Preview.Builder()
          .build()
          .also { it.surfaceProvider = previewView.surfaceProvider }

        val imageAnalysis = ImageAnalysis.Builder()
          .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
          .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
          .build()
          .also { analysis ->
            analysis.setAnalyzer(analyzerExecutor) { imageProxy ->
              tracker.analyze(imageProxy)
            }
          }

        val preferredSelector = CameraSelector.Builder()
          .requireLensFacing(lensFacing)
          .build()

        val selector = if (cameraProvider.hasCamera(preferredSelector)) {
          preferredSelector
        } else {
          CameraSelector.DEFAULT_BACK_CAMERA
        }

        cameraProvider.unbindAll()
        cameraProvider.bindToLifecycle(
          lifecycleOwner,
          selector,
          preview,
          imageAnalysis,
        )
      } catch (t: Throwable) {
        onError(t.message ?: "Unable to start camera preview")
      }
    },
    ContextCompat.getMainExecutor(context),
  )
}
