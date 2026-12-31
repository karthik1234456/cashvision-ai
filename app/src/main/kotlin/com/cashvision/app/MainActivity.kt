package com.cashvision.app

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.cashvision.app.ui.theme.CashVisionTheme

/**
 * Lightweight hook so Scan, Payment, and MRP screens can let Volume Up/Down start voice commands
 * while leaving volume buttons normal on every other screen.
 */
object VolumeKeyVoiceHook {
  @Volatile var onTrigger: (() -> Unit)? = null
}

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    enableEdgeToEdge()
    setContent {
      CashVisionTheme { Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { MainNavigation() } }
    }
  }

  override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
    if (event != null && event.repeatCount == 0 &&
      (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
    ) {
      val trigger = VolumeKeyVoiceHook.onTrigger
      if (trigger != null) {
        trigger.invoke()
        return true
      }
    }
    return super.onKeyDown(keyCode, event)
  }
}
