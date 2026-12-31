package com.cashvision.app.audio

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import com.cashvision.app.data.AppLanguage
import java.io.Closeable

/**
 * Strictly offline on-device SpeechRecognizer wrapper (PRD section 6 & F3/F8).
 * Never uses cloud speech recognition and requires NO INTERNET permission.
 * Logs permission, availability, errors, and recognised text under tag "CashVisionVoice".
 */
class VoiceCommandManager(
  private val context: Context,
  private val allowBareAmount: Boolean = false,
  private val onCommand: (VoiceCommand, String) -> Unit,
  private val onStatus: (String) -> Unit,
  private val onListeningChanged: (Boolean) -> Unit = {},
) : Closeable {
  private var recognizer: SpeechRecognizer? = null
  @Volatile private var hasLiveError: Boolean = false
  @Volatile private var supportSummary: String = ""
  @Volatile private var installedLangs: List<String> = emptyList()

  private fun hasMicPermission(): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
      PackageManager.PERMISSION_GRANTED

  private fun rawOnDeviceAvailable(): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
    } else {
      false
    }

  private fun diagnosticsLine(language: AppLanguage? = null): String {
    val mic = if (hasMicPermission()) "granted" else "denied"
    val avail = rawOnDeviceAvailable()
    val langPart = if (language != null) {
      val tag = if (language == AppLanguage.KANNADA) "kn-IN" else "en-IN"
      ", lang=$tag"
    } else {
      ""
    }
    return "sdk=${Build.VERSION.SDK_INT}, mic=$mic, onDevice=$avail$langPart"
  }

  fun unavailableReason(language: AppLanguage): String {
    val diag = diagnosticsLine(language)
    Log.w(TAG, "on-device recognizer unavailable ($diag)")
    return "Offline voice is not available on this phone ($diag). Use the large buttons."
  }

  fun isOnDeviceAvailable(): Boolean {
    val available = rawOnDeviceAvailable()
    Log.d(TAG, "check: ${diagnosticsLine()}")
    return available
  }

  fun startListening(language: AppLanguage) {
    startListeningInternal(language = language, overrideLangTag = null, allowEnglishFallback = true)
  }

  private fun startListeningInternal(
    language: AppLanguage,
    overrideLangTag: String?,
    allowEnglishFallback: Boolean,
  ) {
    val langTag = overrideLangTag ?: if (language == AppLanguage.KANNADA) "kn-IN" else "en-IN"
    if (!hasMicPermission()) {
      val reason = "Microphone permission is not granted (${diagnosticsLine(language)}). Allow microphone or use the large buttons."
      Log.w(TAG, "startListening blocked: $reason")
      onStatus(reason)
      return
    }
    if (!isOnDeviceAvailable() || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
      onStatus(unavailableReason(language))
      return
    }

    releaseRecognizerOnly()
    hasLiveError = false
    if (overrideLangTag == null) {
      supportSummary = ""
    }
    onListeningChanged(true)
    try {
      val sr = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
      recognizer = sr
      val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
      }

      // On Android 13+ (API 33), check whether the offline language pack is actually installed.
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        sr.checkRecognitionSupport(
          intent,
          ContextCompat.getMainExecutor(context),
          object : RecognitionSupportCallback {
            override fun onSupportResult(recognitionSupport: RecognitionSupport) {
              Log.d(
                TAG,
                "support($langTag): installed=${recognitionSupport.installedOnDeviceLanguages} " +
                  "supported=${recognitionSupport.supportedOnDeviceLanguages} " +
                  "pending=${recognitionSupport.pendingOnDeviceLanguages}",
              )
              val installed = recognitionSupport.installedOnDeviceLanguages
              installedLangs = installed
              supportSummary = "installed=${if (installed.isEmpty()) "none" else installed.joinToString("/")}"
              val hasLang = installed.any {
                it.equals(langTag, ignoreCase = true) ||
                  it.startsWith(language.code, ignoreCase = true)
              }
              if (!hasLiveError && installed.isNotEmpty() && !hasLang) {
                onStatus(
                  "Offline voice pack for ${language.displayName} is not downloaded " +
                    "[${diagnosticsLine(language)}, $supportSummary]. Use the large buttons.",
                )
              }
            }

            override fun onError(error: Int) {
              val name = errorName(error)
              supportSummary = "supportCheck=$name($error)"
              Log.w(TAG, "checkRecognitionSupport error: $name ($error)")
            }
          },
        )
      }

      sr.setRecognitionListener(
        object : RecognitionListener {
          override fun onReadyForSpeech(params: Bundle?) {
            Log.d(TAG, "onReadyForSpeech ($langTag)")
            onStatus(
              if (allowBareAmount) {
                "Listening offline… say a bill amount like \"50 rupees\"."
              } else {
                "Listening offline… say Undo, Repeat, Reset, or \"Pay 50 rupees\"."
              },
            )
          }
          override fun onBeginningOfSpeech() {
            Log.d(TAG, "onBeginningOfSpeech")
          }
          override fun onRmsChanged(rmsdB: Float) = Unit
          override fun onBufferReceived(buffer: ByteArray?) = Unit
          override fun onEndOfSpeech() {
            Log.d(TAG, "onEndOfSpeech")
            onStatus("Processing offline…")
          }
          override fun onError(error: Int) {
            // Strictly offline fallback: if en-IN pack is missing on device, retry ONCE with an installed en-* pack.
            if (allowEnglishFallback &&
              language == AppLanguage.ENGLISH &&
              overrideLangTag == null &&
              (error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE || error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED)
            ) {
              val fallbackEn = installedLangs.firstOrNull {
                it.startsWith("en-", ignoreCase = true) && !it.equals(langTag, ignoreCase = true)
              }
              if (fallbackEn != null) {
                Log.w(TAG, "en-IN unavailable offline; retrying strictly on-device with installed pack $fallbackEn")
                onStatus("Switching offline voice to installed $fallbackEn pack…")
                startListeningInternal(language = language, overrideLangTag = fallbackEn, allowEnglishFallback = false)
                return
              }
            }
            hasLiveError = true
            onListeningChanged(false)
            val name = errorName(error)
            val supportPart = if (supportSummary.isNotEmpty()) ", $supportSummary" else ""
            val details = "$name (code $error), activeLang=$langTag, ${diagnosticsLine(language)}$supportPart"
            Log.w(TAG, "onError: $details")
            val msg = when (error) {
              SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                "Microphone permission denied [$details]. Use the large buttons."
              SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
              SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ->
                "Offline voice pack for ${language.displayName} is unavailable [$details]. Use the large buttons."
              SpeechRecognizer.ERROR_NETWORK,
              SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                "Offline voice could not run without internet [$details]. Use the large buttons."
              SpeechRecognizer.ERROR_NO_MATCH,
              SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                "Did not catch a command [$details]. Tap Voice again or use the large buttons."
              else ->
                "Offline voice error [$details]. Use the large buttons."
            }
            onStatus(msg)
          }
          override fun onResults(results: Bundle?) {
            onListeningChanged(false)
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            Log.d(TAG, "onResults ($langTag): $matches")
            val command = NumberClipComposer.parseVoiceCommand(matches, allowBareAmount = allowBareAmount)
            val heard = matches.firstOrNull().orEmpty()
            Log.d(TAG, "parsed command=$command heard='$heard'")
            onCommand(command, heard)
          }
          override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            if (partial.isNotEmpty()) {
              Log.d(TAG, "onPartialResults: $partial")
            }
          }
          override fun onEvent(eventType: Int, params: Bundle?) = Unit
        },
      )
      Log.d(TAG, "startListening($langTag, allowBareAmount=$allowBareAmount)")
      sr.startListening(intent)
    } catch (t: Throwable) {
      hasLiveError = true
      onListeningChanged(false)
      val details = "${t::class.simpleName}: ${t.message ?: "unsupported"}, ${diagnosticsLine(language)}"
      Log.e(TAG, "startListening exception: $details", t)
      onStatus("Offline voice could not start [$details]. Use the large buttons.")
    }
  }

  private fun releaseRecognizerOnly() {
    runCatching { recognizer?.stopListening() }
    runCatching { recognizer?.cancel() }
    runCatching { recognizer?.destroy() }
    recognizer = null
  }

  fun stop() {
    hasLiveError = false
    releaseRecognizerOnly()
    onListeningChanged(false)
  }

  override fun close() = stop()

  companion object {
    const val TAG = "CashVisionVoice"

    fun errorName(error: Int): String = when (error) {
      SpeechRecognizer.ERROR_AUDIO -> "ERROR_AUDIO"
      SpeechRecognizer.ERROR_CLIENT -> "ERROR_CLIENT"
      SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "ERROR_INSUFFICIENT_PERMISSIONS"
      SpeechRecognizer.ERROR_NETWORK -> "ERROR_NETWORK"
      SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "ERROR_NETWORK_TIMEOUT"
      SpeechRecognizer.ERROR_NO_MATCH -> "ERROR_NO_MATCH"
      SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "ERROR_RECOGNIZER_BUSY"
      SpeechRecognizer.ERROR_SERVER -> "ERROR_SERVER"
      SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "ERROR_SPEECH_TIMEOUT"
      SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "ERROR_LANGUAGE_NOT_SUPPORTED"
      SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "ERROR_LANGUAGE_UNAVAILABLE"
      SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT -> "ERROR_CANNOT_CHECK_SUPPORT"
      else -> "ERROR_$error"
    }
  }
}
