package com.cashvision.app.audio

import android.content.Context
import android.speech.tts.TextToSpeech
import java.io.Closeable
import java.util.Locale

/**
 * TEMPORARY PLACEHOLDER for recorded English/Kannada audio clips (PRD section 6 & AGENTS.md).
 * Replaced automatically whenever recorded clips are installed in res/raw/ (Phase 8).
 */
class TempTtsSpeaker(context: Context) : Closeable {
  private var tts: TextToSpeech? = null
  private var isReady: Boolean = false
  private var lastSpoken: String = ""
  private var lastSpokenAtMs: Long = 0L
  private var pendingText: String? = null
  private var pendingForceRepeat: Boolean = false
  private var pendingIsKannada: Boolean = false

  init {
    tts = TextToSpeech(context.applicationContext) { status ->
      isReady = status == TextToSpeech.SUCCESS
      if (isReady) {
        setLanguage(pendingIsKannada)
        val queued = pendingText
        pendingText = null
        if (!queued.isNullOrBlank()) {
          speak(queued, forceRepeat = pendingForceRepeat)
        }
      }
    }
  }

  fun setLanguage(isKannada: Boolean) {
    pendingIsKannada = isKannada
    if (!isReady) return
    val locale = if (isKannada) Locale.forLanguageTag("kn-IN") else Locale.forLanguageTag("en-IN")
    val result = tts?.setLanguage(locale)
    if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
      // Fallback only when device lacks Kannada TTS voice.
      tts?.language = Locale.ENGLISH
    }
  }

  fun speak(text: String, forceRepeat: Boolean = false) {
    if (text.isBlank()) return
    if (!isReady) {
      // Queue the latest prompt so screen-entry readbacks are not silently dropped during TTS init.
      pendingText = text
      pendingForceRepeat = forceRepeat
      return
    }
    val now = System.currentTimeMillis()
    if (!forceRepeat && text == lastSpoken && now - lastSpokenAtMs < 1800L) return
    lastSpoken = text
    lastSpokenAtMs = now
    tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "cv_${now}")
  }

  fun stop() {
    pendingText = null
    runCatching { tts?.stop() }
  }

  override fun close() {
    pendingText = null
    runCatching { tts?.stop() }
    runCatching { tts?.shutdown() }
    tts = null
    isReady = false
  }
}
