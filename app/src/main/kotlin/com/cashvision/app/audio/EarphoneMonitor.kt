package com.cashvision.app.audio

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager

/**
 * Detects whether wired, USB, or Bluetooth earphones/headset are currently connected.
 * Used by Earphone Mode (Phase 13) so cash amounts are never spoken aloud on the loudspeaker.
 */
class EarphoneMonitor(context: Context) {
  private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

  fun isHeadsetConnected(): Boolean {
    val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    return outputs.any { info ->
      when (info.type) {
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_BLE_HEADSET -> true
        else -> false
      }
    }
  }
}
