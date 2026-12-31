package com.cashvision.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppLanguage(val code: String, val displayName: String) {
  ENGLISH("en", "English"),
  KANNADA("kn", "ಕನ್ನಡ (Kannada)"),
}

data class AppSettings(
  val language: AppLanguage = AppLanguage.ENGLISH,
  val vibrationEnabled: Boolean = true,
  val voiceCommandsEnabled: Boolean = true,
  val tutorialCompleted: Boolean = false,
  val earphoneModeEnabled: Boolean = false,
  val privacyLockEnabled: Boolean = false,
  val privacyPinSaltHex: String = "",
  val privacyPinHashHex: String = "",
)

/**
 * Local offline settings stored in SharedPreferences (never synced to cloud).
 */
class SettingsStore(context: Context) {
  private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  private val _settings = MutableStateFlow(load())
  val settings: StateFlow<AppSettings> = _settings.asStateFlow()

  private fun load(): AppSettings {
    val langCode = prefs.getString(KEY_LANGUAGE, AppLanguage.ENGLISH.code)
    val lang = if (langCode == AppLanguage.KANNADA.code) AppLanguage.KANNADA else AppLanguage.ENGLISH
    return AppSettings(
      language = lang,
      vibrationEnabled = prefs.getBoolean(KEY_VIBRATION, true),
      voiceCommandsEnabled = prefs.getBoolean(KEY_VOICE_ENABLED, true),
      tutorialCompleted = prefs.getBoolean(KEY_TUTORIAL_DONE, false),
      earphoneModeEnabled = prefs.getBoolean(KEY_EARPHONE_MODE, false),
      privacyLockEnabled = prefs.getBoolean(KEY_PRIVACY_LOCK, false),
      privacyPinSaltHex = prefs.getString(KEY_PIN_SALT, "").orEmpty(),
      privacyPinHashHex = prefs.getString(KEY_PIN_HASH, "").orEmpty(),
    )
  }

  fun setLanguage(language: AppLanguage) {
    prefs.edit().putString(KEY_LANGUAGE, language.code).apply()
    _settings.value = _settings.value.copy(language = language)
  }

  fun setVibrationEnabled(enabled: Boolean) {
    prefs.edit().putBoolean(KEY_VIBRATION, enabled).apply()
    _settings.value = _settings.value.copy(vibrationEnabled = enabled)
  }

  fun setVoiceCommandsEnabled(enabled: Boolean) {
    prefs.edit().putBoolean(KEY_VOICE_ENABLED, enabled).apply()
    _settings.value = _settings.value.copy(voiceCommandsEnabled = enabled)
  }

  fun setTutorialCompleted(completed: Boolean) {
    prefs.edit().putBoolean(KEY_TUTORIAL_DONE, completed).apply()
    _settings.value = _settings.value.copy(tutorialCompleted = completed)
  }

  fun setEarphoneModeEnabled(enabled: Boolean) {
    prefs.edit().putBoolean(KEY_EARPHONE_MODE, enabled).apply()
    _settings.value = _settings.value.copy(earphoneModeEnabled = enabled)
  }

  fun setPrivacyPin(pin: String) {
    val salt = PrivacyPinHasher.generateSaltHex()
    val hash = PrivacyPinHasher.hashPinHex(pin, salt)
    prefs.edit()
      .putBoolean(KEY_PRIVACY_LOCK, true)
      .putString(KEY_PIN_SALT, salt)
      .putString(KEY_PIN_HASH, hash)
      .apply()
    _settings.value = _settings.value.copy(
      privacyLockEnabled = true,
      privacyPinSaltHex = salt,
      privacyPinHashHex = hash,
    )
  }

  fun disablePrivacyLock() {
    prefs.edit()
      .putBoolean(KEY_PRIVACY_LOCK, false)
      .remove(KEY_PIN_SALT)
      .remove(KEY_PIN_HASH)
      .apply()
    _settings.value = _settings.value.copy(
      privacyLockEnabled = false,
      privacyPinSaltHex = "",
      privacyPinHashHex = "",
    )
  }

  fun verifyPrivacyPin(pin: String): Boolean {
    val s = _settings.value
    return PrivacyPinHasher.verifyPin(pin, s.privacyPinSaltHex, s.privacyPinHashHex)
  }

  companion object {
    private const val PREFS_NAME = "cashvision_settings"
    private const val KEY_LANGUAGE = "language"
    private const val KEY_VIBRATION = "vibration_enabled"
    private const val KEY_VOICE_ENABLED = "voice_commands_enabled"
    private const val KEY_TUTORIAL_DONE = "tutorial_completed"
    private const val KEY_EARPHONE_MODE = "earphone_mode_enabled"
    private const val KEY_PRIVACY_LOCK = "privacy_lock_enabled"
    private const val KEY_PIN_SALT = "privacy_pin_salt"
    private const val KEY_PIN_HASH = "privacy_pin_hash"
  }
}
