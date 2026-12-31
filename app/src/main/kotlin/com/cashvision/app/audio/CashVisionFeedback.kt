package com.cashvision.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.cashvision.app.data.AppLanguage
import java.io.Closeable

enum class HapticPattern {
  NOTE_COUNTED,
  READY_FOR_NEXT,
  WARNING_OR_SCAN_AGAIN,
  EXACT_OR_SAVED,
  BATTERY_ALERT,
}

/**
 * Plays recorded English/Kannada audio clips from res/raw/ when present.
 * Falls back to TempTtsSpeaker ONLY as a clearly marked placeholder when clips are missing.
 */
class CashVisionFeedback(
  private val context: Context,
  private val earphoneModeEnabled: () -> Boolean = { false },
  private val isEarphoneConnected: () -> Boolean = { true },
) : Closeable {
  private val appContext = context.applicationContext
  private val ttsFallback = TempTtsSpeaker(appContext)
  private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
  private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
    vm?.defaultVibrator
  } else {
    @Suppress("DEPRECATION")
    appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
  }

  private val focusAttributes = AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
    .build()

  private var activePlayer: MediaPlayer? = null
  private var activeFocusRequest: AudioFocusRequest? = null
  private var toneGenerator: ToneGenerator? = null
  private val mainHandler = Handler(Looper.getMainLooper())
  @Volatile private var mutedForVoice: Boolean = false

  fun setMutedForVoice(muted: Boolean) {
    mutedForVoice = muted
    if (muted) stopAll()
  }

  fun stopAll() {
    stopActivePlayer()
    releaseAudioFocus()
    ttsFallback.stop()
  }

  /**
   * Stops all app speech immediately, plays a short cue beep + vibration, then calls [onReady]
   * after the beep ends so the microphone never records the app's own speech or beep.
   */
  fun prepareForVoiceListening(vibrationEnabled: Boolean, onReady: () -> Unit) {
    setMutedForVoice(true)
    vibrateShort(60L, vibrationEnabled)
    runCatching {
      val tg = toneGenerator ?: ToneGenerator(AudioManager.STREAM_MUSIC, 80).also { toneGenerator = it }
      tg.startTone(ToneGenerator.TONE_PROP_BEEP, 90)
    }
    mainHandler.removeCallbacksAndMessages(null)
    mainHandler.postDelayed({ onReady() }, 260L)
  }

  private fun vibrateShort(durationMs: Long, enabled: Boolean) {
    if (!enabled) return
    val vib = vibrator ?: return
    if (!vib.hasVibrator()) return
    vib.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
  }

  fun hasRecordedClip(clipName: String): Boolean =
    appContext.resources.getIdentifier(clipName, "raw", appContext.packageName) != 0

  /**
   * Returns true if real recorded clips were played, false if suppressed or TTS fallback ran.
   */
  fun playPhraseOrPlaceholder(
    language: AppLanguage,
    clipNames: List<String>,
    fallbackText: String,
    forceRepeat: Boolean = false,
  ): Boolean {
    // Never speak over the microphone while voice command listening is active.
    if (mutedForVoice) {
      return false
    }
    // Phase 13 Earphone Mode: never speak cash amounts aloud on the phone loudspeaker.
    if (earphoneModeEnabled() && !isEarphoneConnected()) {
      stopActivePlayer()
      vibrate(HapticPattern.READY_FOR_NEXT, enabled = true)
      return false
    }
    ttsFallback.setLanguage(language == AppLanguage.KANNADA)
    val resIds = clipNames.map { appContext.resources.getIdentifier(it, "raw", appContext.packageName) }
    val allClipsPresent = resIds.isNotEmpty() && resIds.all { it != 0 }

    if (allClipsPresent) {
      playClipSequence(resIds, 0)
      return true
    }
    ttsFallback.speak(fallbackText, forceRepeat = forceRepeat)
    return false
  }

  private fun playClipSequence(resIds: List<Int>, index: Int) {
    if (index >= resIds.size) {
      releaseAudioFocus()
      return
    }
    if (index == 0) {
      stopActivePlayer()
      requestAudioFocus()
    }
    val player = MediaPlayer.create(appContext, resIds[index]) ?: run {
      releaseAudioFocus()
      return
    }
    activePlayer = player
    player.setAudioAttributes(focusAttributes)
    player.setOnCompletionListener { mp ->
      mp.release()
      if (activePlayer === mp) activePlayer = null
      playClipSequence(resIds, index + 1)
    }
    player.setOnErrorListener { mp, _, _ ->
      mp.release()
      if (activePlayer === mp) activePlayer = null
      releaseAudioFocus()
      true
    }
    player.start()
  }

  fun vibrate(pattern: HapticPattern, enabled: Boolean = true) {
    if (!enabled) return
    val vib = vibrator ?: return
    if (!vib.hasVibrator()) return
    val effect = when (pattern) {
      HapticPattern.NOTE_COUNTED -> VibrationEffect.createOneShot(120L, VibrationEffect.DEFAULT_AMPLITUDE)
      HapticPattern.READY_FOR_NEXT -> VibrationEffect.createWaveform(longArrayOf(0, 45, 70, 45), -1)
      HapticPattern.WARNING_OR_SCAN_AGAIN -> VibrationEffect.createWaveform(longArrayOf(0, 220, 120, 220), -1)
      HapticPattern.EXACT_OR_SAVED -> VibrationEffect.createWaveform(longArrayOf(0, 70, 60, 70, 60, 140), -1)
      HapticPattern.BATTERY_ALERT -> VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300, 150, 300), -1)
    }
    vib.vibrate(effect)
  }

  private fun requestAudioFocus() {
    val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
      .setAudioAttributes(focusAttributes)
      .build()
    activeFocusRequest = req
    audioManager.requestAudioFocus(req)
  }

  private fun releaseAudioFocus() {
    activeFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
    activeFocusRequest = null
  }

  private fun stopActivePlayer() {
    runCatching {
      activePlayer?.stop()
      activePlayer?.release()
    }
    activePlayer = null
  }

  override fun close() {
    mainHandler.removeCallbacksAndMessages(null)
    stopActivePlayer()
    releaseAudioFocus()
    runCatching { toneGenerator?.release() }
    toneGenerator = null
    ttsFallback.close()
  }
}
