package com.cashvision.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cashvision.app.audio.CashVisionFeedback
import com.cashvision.app.audio.EarphoneMonitor
import com.cashvision.app.audio.HapticPattern
import com.cashvision.app.audio.VoiceCommandManager
import com.cashvision.app.data.AppLanguage
import com.cashvision.app.data.PrivacyPinHasher
import com.cashvision.app.data.SettingsStore
import com.cashvision.app.ui.components.LargeActionButton
import com.cashvision.app.ui.components.LargeSecondaryButton

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
  settingsStore: SettingsStore,
  feedback: CashVisionFeedback,
  onOpenTutorial: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val settings by settingsStore.settings.collectAsStateWithLifecycle()
  val earphoneMonitor = remember(context) { EarphoneMonitor(context) }
  var earphonesConnected by remember { mutableStateOf(earphoneMonitor.isHeadsetConnected()) }
  var pinFlowMode by remember { mutableStateOf<String?>(null) } // "SET_1", "SET_2", "DISABLE"
  var firstPin by remember { mutableStateOf("") }
  var pinDigits by remember { mutableStateOf("") }
  val voiceAvailable = remember {
    VoiceCommandManager(context, allowBareAmount = false, onCommand = { _, _ -> }, onStatus = {}).use {
      it.isOnDeviceAvailable()
    }
  }
  var statusMessage by remember { mutableStateOf("Choose your language and audio options.") }
  val clipsInstalled = remember(settings.language) {
    feedback.hasRecordedClip("${settings.language.code}_ready")
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    topBar = {
      CenterAlignedTopAppBar(
        title = {
          Text(
            text = "Language & Settings",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() },
          )
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.primaryContainer,
          titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
      )
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .verticalScroll(rememberScrollState())
        .padding(20.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Card(
        modifier = Modifier
          .fillMaxWidth()
          .semantics { liveRegion = LiveRegionMode.Polite },
        colors = CardDefaults.cardColors(
          containerColor = MaterialTheme.colorScheme.secondaryContainer,
          contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(text = "Active language: ${settings.language.displayName}", fontSize = 18.sp, fontWeight = FontWeight.Bold)
          Text(
            text = if (clipsInstalled) {
              "Recorded audio clips found."
            } else {
              "Placeholder: recorded ${settings.language.displayName} clips not installed in res/raw/ yet. Using Android TextToSpeech temporarily."
            },
            fontSize = 15.sp,
          )
          Text(
            text = if (voiceAvailable) {
              "On-device voice commands: Available on this phone."
            } else {
              "On-device voice commands: Not available on this phone (Android 12+ and offline language pack required). Large buttons always work."
            },
            fontSize = 15.sp,
          )
          Text(text = statusMessage, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
        }
      }

      Text(text = "Language", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LargeActionButton(
          label = "English",
          spokenDescription = "Switch app language to English",
          modifier = Modifier.weight(1f),
          containerColor = if (settings.language == AppLanguage.ENGLISH) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
          onClick = {
            settingsStore.setLanguage(AppLanguage.ENGLISH)
            val usedReal = feedback.playPhraseOrPlaceholder(AppLanguage.ENGLISH, listOf("en_ready"), "English selected. Ready.", forceRepeat = true)
            statusMessage = if (usedReal) "Played recorded en_ready clip." else "Spoke via temporary TTS placeholder."
          },
        )
        LargeActionButton(
          label = "ಕನ್ನಡ",
          spokenDescription = "Switch app language to Kannada",
          modifier = Modifier.weight(1f),
          containerColor = if (settings.language == AppLanguage.KANNADA) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
          onClick = {
            settingsStore.setLanguage(AppLanguage.KANNADA)
            val usedReal = feedback.playPhraseOrPlaceholder(AppLanguage.KANNADA, listOf("kn_ready"), "Kannada selected. Ready.", forceRepeat = true)
            statusMessage = if (usedReal) "Played recorded kn_ready clip." else "Spoke via temporary TTS placeholder."
          },
        )
      }

      LargeSecondaryButton(
        label = if (settings.vibrationEnabled) "Vibration: ON (tap to turn off)" else "Vibration: OFF (tap to turn on)",
        spokenDescription = if (settings.vibrationEnabled) "Vibration is on. Tap to turn off." else "Vibration is off. Tap to turn on.",
        onClick = {
          val next = !settings.vibrationEnabled
          settingsStore.setVibrationEnabled(next)
          if (next) feedback.vibrate(HapticPattern.NOTE_COUNTED, enabled = true)
          statusMessage = "Vibration turned ${if (next) "ON" else "OFF"}."
        },
      )

      LargeSecondaryButton(
        label = if (settings.earphoneModeEnabled) {
          "Earphone Mode: ON (${if (earphonesConnected) "Connected" else "No earphones"})"
        } else {
          "Earphone Mode: OFF"
        },
        spokenDescription = if (settings.earphoneModeEnabled) {
          "Earphone mode is on. Amounts stay silent on loudspeaker. Tap to turn off."
        } else {
          "Earphone mode is off. Tap to keep cash amounts silent unless earphones are plugged in."
        },
        onClick = {
          earphonesConnected = earphoneMonitor.isHeadsetConnected()
          val next = !settings.earphoneModeEnabled
          settingsStore.setEarphoneModeEnabled(next)
          statusMessage = if (next) {
            if (earphonesConnected) {
              "Earphone mode ON. Earphones connected."
            } else {
              "Earphone mode ON. Loudspeaker muted until earphones connect."
            }
          } else {
            "Earphone mode OFF."
          }
        },
      )

      Text(text = "Privacy Lock (4-digit PIN)", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
      if (pinFlowMode == null) {
        if (!settings.privacyLockEnabled) {
          LargeSecondaryButton(
            label = "Set 4-Digit Privacy PIN",
            spokenDescription = "Enable privacy lock with a 4 digit offline PIN",
            onClick = {
              pinFlowMode = "SET_1"
              pinDigits = ""
              firstPin = ""
              statusMessage = "Enter a new 4-digit PIN."
            },
          )
        } else {
          LargeSecondaryButton(
            label = "Turn Off Privacy Lock",
            spokenDescription = "Enter current PIN to turn off privacy lock",
            onClick = {
              pinFlowMode = "DISABLE"
              pinDigits = ""
              statusMessage = "Enter your current 4-digit PIN to disable lock."
            },
          )
        }
      } else {
        Card(modifier = Modifier.fillMaxWidth()) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val prompt = when (pinFlowMode) {
              "SET_1" -> "New PIN (${pinDigits.length}/4)"
              "SET_2" -> "Confirm PIN (${pinDigits.length}/4)"
              else -> "Current PIN to disable (${pinDigits.length}/4)"
            }
            Text(text = prompt, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            val dots = "● ".repeat(pinDigits.length) + "○ ".repeat(PrivacyPinHasher.PIN_LENGTH - pinDigits.length)
            Text(text = dots.trim(), fontSize = 26.sp, fontWeight = FontWeight.Bold)
            listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9")).forEach { row ->
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { d ->
                  LargeSecondaryButton(
                    label = d,
                    spokenDescription = "Digit $d",
                    modifier = Modifier.weight(1f),
                    onClick = {
                      if (pinDigits.length >= PrivacyPinHasher.PIN_LENGTH) return@LargeSecondaryButton
                      val next = pinDigits + d
                      pinDigits = next
                      if (next.length == PrivacyPinHasher.PIN_LENGTH) {
                        when (pinFlowMode) {
                          "SET_1" -> {
                            firstPin = next
                            pinDigits = ""
                            pinFlowMode = "SET_2"
                            statusMessage = "Re-enter the same 4 digits to confirm."
                          }
                          "SET_2" -> {
                            if (next == firstPin) {
                              settingsStore.setPrivacyPin(next)
                              pinFlowMode = null
                              pinDigits = ""
                              firstPin = ""
                              statusMessage = "Privacy lock enabled offline."
                            } else {
                              pinDigits = ""
                              firstPin = ""
                              pinFlowMode = "SET_1"
                              statusMessage = "PINs did not match. Start again."
                            }
                          }
                          "DISABLE" -> {
                            if (settingsStore.verifyPrivacyPin(next)) {
                              settingsStore.disablePrivacyLock()
                              pinFlowMode = null
                              pinDigits = ""
                              statusMessage = "Privacy lock turned off."
                            } else {
                              pinDigits = ""
                              statusMessage = "Wrong PIN. Privacy lock is still ON."
                            }
                          }
                        }
                      }
                    },
                  )
                }
              }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              LargeSecondaryButton(
                label = "Cancel",
                spokenDescription = "Cancel PIN setup",
                modifier = Modifier.weight(1f),
                onClick = {
                  pinFlowMode = null
                  pinDigits = ""
                  firstPin = ""
                  statusMessage = "PIN change cancelled."
                },
              )
              LargeSecondaryButton(
                label = "0",
                spokenDescription = "Digit 0",
                modifier = Modifier.weight(1f),
                onClick = {
                  if (pinDigits.length < PrivacyPinHasher.PIN_LENGTH) {
                    val next = pinDigits + "0"
                    pinDigits = next
                    if (next.length == PrivacyPinHasher.PIN_LENGTH) {
                      when (pinFlowMode) {
                        "SET_1" -> {
                          firstPin = next
                          pinDigits = ""
                          pinFlowMode = "SET_2"
                          statusMessage = "Re-enter the same 4 digits to confirm."
                        }
                        "SET_2" -> {
                          if (next == firstPin) {
                            settingsStore.setPrivacyPin(next)
                            pinFlowMode = null
                            pinDigits = ""
                            firstPin = ""
                            statusMessage = "Privacy lock enabled offline."
                          } else {
                            pinDigits = ""
                            firstPin = ""
                            pinFlowMode = "SET_1"
                            statusMessage = "PINs did not match. Start again."
                          }
                        }
                        "DISABLE" -> {
                          if (settingsStore.verifyPrivacyPin(next)) {
                            settingsStore.disablePrivacyLock()
                            pinFlowMode = null
                            pinDigits = ""
                            statusMessage = "Privacy lock turned off."
                          } else {
                            pinDigits = ""
                            statusMessage = "Wrong PIN. Privacy lock is still ON."
                          }
                        }
                      }
                    }
                  }
                },
              )
              LargeSecondaryButton(
                label = "Del",
                spokenDescription = "Delete last PIN digit",
                modifier = Modifier.weight(1f),
                onClick = { if (pinDigits.isNotEmpty()) pinDigits = pinDigits.dropLast(1) },
              )
            }
          }
        }
      }

      LargeSecondaryButton(
        label = "Test Audio & Vibration",
        spokenDescription = "Test audio voice and vibration feedback",
        onClick = {
          val lang = settings.language
          feedback.vibrate(HapticPattern.EXACT_OR_SAVED, settings.vibrationEnabled)
          val usedReal = feedback.playPhraseOrPlaceholder(
            lang,
            listOf("${lang.code}_ready"),
            "CashVision audio test. Ready.",
            forceRepeat = true,
          )
          statusMessage = if (usedReal) "Played real recorded clip." else "Played temporary TTS placeholder (record clips in docs/AUDIO_CLIPS_TO_RECORD.md)."
        },
      )

      LargeSecondaryButton(
        label = "Open Spoken Tutorial",
        spokenDescription = "Open spoken step by step tutorial",
        onClick = onOpenTutorial,
      )

      LargeSecondaryButton(
        label = "Back to Home",
        spokenDescription = "Back to Home screen",
        onClick = onBack,
      )
    }
  }
}
