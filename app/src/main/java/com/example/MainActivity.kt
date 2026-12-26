package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.aslfast.AslDetectionViewModel
import com.example.aslfast.AslSpeechEngine
import com.example.aslfast.ui.AslHudScreen
import com.example.ui.theme.AslFastTheme

class MainActivity : ComponentActivity() {

  private val viewModel: AslDetectionViewModel by viewModels()
  private lateinit var speechEngine: AslSpeechEngine

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    speechEngine = AslSpeechEngine(this)
    viewModel.setSpeakCallback(speechEngine::speak)

    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
    )
    setContent {
      AslFastTheme {
        AslHudScreen(viewModel = viewModel)
      }
    }
  }

  override fun onDestroy() {
    viewModel.setSpeakCallback(null)
    if (::speechEngine.isInitialized) {
      speechEngine.shutdown()
    }
    super.onDestroy()
  }
}
