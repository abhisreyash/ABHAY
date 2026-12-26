package com.example.aslfast

import android.content.Context
import android.os.SystemClock
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.TensorBuffer
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class StaticPrediction(
  val label: String,
  val confidence: Float,
  val inferenceMs: Float,
  val isFallback: Boolean = false,
)

sealed interface ClassifierStatus {
  data class Ready(val labelCount: Int) : ClassifierStatus
  data class MissingModel(val reason: String) : ClassifierStatus
  data class Error(val message: String) : ClassifierStatus
}

/**
 * Zero-allocation static ASL alphabet classifier backed by LiteRT [CompiledModel] on CPU.
 *
 * Locked 1:1 Kaggle training contract:
 * - Asset model: `asl_static.tflite` (`[1, 80]` float32 input -> `[1, 24]` float32 probabilities)
 * - Asset labels: `labels.txt` (24 lines: `A-I, K-Y`)
 *
 * All model creation, buffer read/write, inference, and disposal are confined to a single
 * dedicated executor thread. If `asl_static.tflite` or `labels.txt` are not yet present in
 * `assets/`, the classifier degrades gracefully into [ClassifierStatus.MissingModel].
 */
class AslClassifier(
  context: Context,
  private val modelAssetName: String = DEFAULT_MODEL_ASSET,
  private val labelsAssetName: String = DEFAULT_LABELS_ASSET,
) : Closeable {

  private val appContext = context.applicationContext
  private val executor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
    Thread(runnable, "asl-litert-cpu").apply { isDaemon = true }
  }

  private val isClosed = AtomicBoolean(false)
  private val isBusy = AtomicBoolean(false)

  // Confined exclusively to `executor`
  private var compiledModel: CompiledModel? = null
  private var inputBuffers: List<TensorBuffer> = emptyList()
  private var outputBuffers: List<TensorBuffer> = emptyList()
  private var labels: List<String> = emptyList()
  private val inputScratch = FloatArray(EXPECTED_INPUT_SIZE)

  private val _status = MutableStateFlow<ClassifierStatus>(
    ClassifierStatus.MissingModel("Initializing classifier")
  )
  val status: StateFlow<ClassifierStatus> = _status.asStateFlow()

  init {
    executor.execute { initializeOnWorker() }
  }

  private fun initializeOnWorker() {
    if (isClosed.get()) return

    val assetManager = appContext.assets
    val rootAssets = try {
      assetManager.list("")?.toSet().orEmpty()
    } catch (_: IOException) {
      emptySet()
    }

    val missingFiles = buildList {
      if (modelAssetName !in rootAssets) add(modelAssetName)
      if (labelsAssetName !in rootAssets) add(labelsAssetName)
    }

    if (missingFiles.isNotEmpty()) {
      _status.value = ClassifierStatus.MissingModel(
        "Missing ${missingFiles.joinToString(" & ")} in assets/"
      )
      return
    }

    try {
      val loadedLabels = assetManager.open(labelsAssetName).bufferedReader().useLines { lines ->
        lines.map { it.trim() }.filter { it.isNotEmpty() }.toList()
      }
      if (loadedLabels.size != EXPECTED_CLASS_COUNT) {
        _status.value = ClassifierStatus.Error(
          "$labelsAssetName must have $EXPECTED_CLASS_COUNT lines (A-I, K-Y), found ${loadedLabels.size}"
        )
        return
      }
      if (loadedLabels != EXPECTED_STATIC_LABELS) {
        _status.value = ClassifierStatus.Error(
          "$labelsAssetName order must match A-I, K-Y (24 static letters)"
        )
        return
      }

      val model = CompiledModel.create(
        assetManager,
        modelAssetName,
        CompiledModel.Options(Accelerator.CPU),
      )
      val inputs = model.createInputBuffers()
      val outputs = model.createOutputBuffers()
      if (inputs.isEmpty() || outputs.isEmpty()) {
        model.close()
        _status.value = ClassifierStatus.Error("$modelAssetName has invalid I/O tensor buffers")
        return
      }

      compiledModel = model
      inputBuffers = inputs
      outputBuffers = outputs
      labels = loadedLabels
      _status.value = ClassifierStatus.Ready(loadedLabels.size)
    } catch (t: Throwable) {
      releaseNativeResources()
      _status.value = ClassifierStatus.Error(t.message ?: "Failed to load $modelAssetName")
    }
  }

  /**
   * Dispatches a non-blocking classification request onto the confined CPU executor.
   * Frames arriving while a previous inference is still running are dropped immediately
   * to keep end-to-end latency minimal.
   */
  fun classifyAsync(features: FloatArray, onResult: (StaticPrediction) -> Unit) {
    if (isClosed.get() || features.size != EXPECTED_INPUT_SIZE) return
    if (_status.value !is ClassifierStatus.Ready) return
    if (!isBusy.compareAndSet(false, true)) return

    // Copy into pre-allocated scratch buffer before handing off to the worker thread.
    System.arraycopy(features, 0, inputScratch, 0, EXPECTED_INPUT_SIZE)

    executor.execute {
      try {
        val model = compiledModel ?: return@execute
        if (inputBuffers.isEmpty() || outputBuffers.isEmpty() || labels.isEmpty()) return@execute

        val startNanos = SystemClock.elapsedRealtimeNanos()
        inputBuffers[0].writeFloat(inputScratch)
        model.run(inputBuffers, outputBuffers)
        val scores = outputBuffers[0].readFloat()
        val elapsedMs = (SystemClock.elapsedRealtimeNanos() - startNanos) / 1_000_000f

        if (scores.size != EXPECTED_CLASS_COUNT) {
          _status.value = ClassifierStatus.Error(
            "Expected $EXPECTED_CLASS_COUNT output probabilities, got ${scores.size}"
          )
          return@execute
        }

        var bestIndex = 0
        var bestScore = scores[0]
        for (i in 1 until EXPECTED_CLASS_COUNT) {
          val score = scores[i]
          if (score > bestScore) {
            bestScore = score
            bestIndex = i
          }
        }

        onResult(
          StaticPrediction(
            label = labels[bestIndex],
            confidence = bestScore.coerceIn(0f, 1f),
            inferenceMs = elapsedMs,
            isFallback = false,
          )
        )
      } catch (_: Throwable) {
        // Keep the pipeline alive if a single frame fails.
      } finally {
        isBusy.set(false)
      }
    }
  }

  private fun releaseNativeResources() {
    compiledModel?.let { model ->
      try {
        model.close()
      } catch (_: Throwable) {
        // Ignore close errors during teardown.
      }
    }
    compiledModel = null
    inputBuffers = emptyList()
    outputBuffers = emptyList()
    labels = emptyList()
  }

  override fun close() {
    if (!isClosed.compareAndSet(false, true)) return
    executor.execute {
      releaseNativeResources()
    }
    executor.shutdown()
  }

  companion object {
    const val DEFAULT_MODEL_ASSET = "asl_static.tflite"
    const val DEFAULT_LABELS_ASSET = "labels.txt"
    const val EXPECTED_INPUT_SIZE = AslFeatureExtractor.FEATURE_COUNT
    const val EXPECTED_CLASS_COUNT = 24

    val EXPECTED_STATIC_LABELS: List<String> = listOf(
      "A", "B", "C", "D", "E", "F", "G", "H", "I",
      "K", "L", "M", "N", "O", "P", "Q", "R", "S",
      "T", "U", "V", "W", "X", "Y",
    )
  }
}
