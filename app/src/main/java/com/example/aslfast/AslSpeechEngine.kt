package com.example.aslfast

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lightweight wrapper around Android [TextToSpeech] tuned for low-latency ASL readout.
 * Uses [Locale.US] and speech rate `1.05f`, flushing queued utterances for zero lag.
 * Must be shut down from the host Activity's `onDestroy()`.
 */
class AslSpeechEngine(context: Context) {

  private val _isReady = MutableStateFlow(false)
  val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

  private var tts: TextToSpeech? = null
  private var isShutdown = false

  init {
    tts = TextToSpeech(context.applicationContext) { status ->
      if (isShutdown) return@TextToSpeech
      if (status == TextToSpeech.SUCCESS) {
        val engine = tts ?: return@TextToSpeech
        val langResult = engine.setLanguage(Locale.US)
        engine.setSpeechRate(SPEECH_RATE)
        _isReady.value = langResult != TextToSpeech.LANG_MISSING_DATA &&
          langResult != TextToSpeech.LANG_NOT_SUPPORTED
      } else {
        _isReady.value = false
      }
    }
  }

  /**
   * Speaks a single ASL letter or full word immediately using [TextToSpeech.QUEUE_FLUSH].
   */
  fun speak(text: String) {
    if (isShutdown || !_isReady.value) return
    val cleaned = text.trim()
    if (cleaned.isEmpty()) return
    tts?.speak(cleaned, TextToSpeech.QUEUE_FLUSH, null, "asl_${System.nanoTime()}")
  }

  /**
   * Stops any in-flight utterance and releases native TTS resources.
   */
  fun shutdown() {
    if (isShutdown) return
    isShutdown = true
    _isReady.value = false
    try {
      tts?.stop()
      tts?.shutdown()
    } catch (_: Throwable) {
      // Ignore teardown errors from platform TTS service.
    }
    tts = null
  }

  companion object {
    const val SPEECH_RATE = 1.05f
  }
}
