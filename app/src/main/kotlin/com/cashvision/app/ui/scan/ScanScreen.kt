package com.cashvision.app.ui.scan

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import com.cashvision.app.VolumeKeyVoiceHook
import java.util.concurrent.atomic.AtomicReference
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cashvision.app.audio.CashVisionFeedback
import com.cashvision.app.audio.HapticPattern
import com.cashvision.app.audio.NumberClipComposer
import com.cashvision.app.audio.VoiceCommand
import com.cashvision.app.audio.VoiceCommandManager
import com.cashvision.app.camera.CameraController
import com.cashvision.app.data.SettingsStore
import com.cashvision.app.data.WalletRepository
import com.cashvision.app.domain.CounterEvent
import com.cashvision.app.domain.CounterGateState
import com.cashvision.app.domain.CounterSnapshot
import com.cashvision.app.domain.FrameClassification
import com.cashvision.app.domain.NoteCounter
import com.cashvision.app.ml.GuideBoxCrop
import com.cashvision.app.ml.LiteRtNoteClassifier
import com.cashvision.app.ui.components.LargeActionButton
import com.cashvision.app.ui.components.LargeSecondaryButton
import kotlinx.coroutines.launch

/**
 * Scan & Count screen (Phases 4-8): CameraX + LiteRT + one-at-a-time counter + Room save +
 * recorded audio clips (TTS placeholder when missing) + vibration + optional offline voice commands.
 * Low-light torch and camera-blocked alerts are wired in Phase 9.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen(
  walletRepository: WalletRepository,
  settingsStore: SettingsStore,
  feedback: CashVisionFeedback,
  onOpenPaymentWithAmount: (Int) -> Unit = {},
  onBack: () -> Unit,
  onTorchStatusChanged: ((Boolean) -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val mainExecutor = remember { ContextCompat.getMainExecutor(context) }
  val scope = rememberCoroutineScope()
  val settings by settingsStore.settings.collectAsStateWithLifecycle()

  var hasCameraPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED,
    )
  }
  val cameraPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    hasCameraPermission = granted
  }

  val classifier = remember { LiteRtNoteClassifier.createOrPlaceholder(context) }
  val counter = remember { NoteCounter() }

  var baseBalanceRupees by remember { mutableIntStateOf(0) }
  var isWalletLoaded by remember { mutableStateOf(false) }
  var snapshot by remember { mutableStateOf(counter.snapshot()) }
  var spokenAnnouncement by remember { mutableStateOf("Loading wallet…") }
  var liveDiagLine by remember { mutableStateOf(classifier.statusMessage) }
  var lastEventFeedbackAtMs by remember { mutableLongStateOf(0L) }
  var waitingEnteredAtMs by remember { mutableLongStateOf(0L) }
  var waitingHintSpoken by remember { mutableStateOf(false) }
  var lastLatencyMs by remember { mutableLongStateOf(0L) }
  var cameraError by remember { mutableStateOf<String?>(null) }
  var torchOn by remember { mutableStateOf(false) }
  var tightGuideBox by remember { mutableStateOf(false) }
  val activeBoxFraction = if (tightGuideBox) GuideBoxCrop.TIGHT_GUIDE_BOX_FRACTION else GuideBoxCrop.GUIDE_BOX_FRACTION
  val activeBoxFractionRef = remember { AtomicReference(GuideBoxCrop.GUIDE_BOX_FRACTION) }
  var safetyAlert by remember { mutableStateOf<String?>(null) }
  var lastSafetyAlertAtMs by remember { mutableLongStateOf(0L) }
  var isVoiceListening by remember { mutableStateOf(false) }

  fun performNextNote() {
    val lang = settings.language
    val pfx = lang.code
    val event = counter.markReadyForNextNote()
    snapshot = when (event) {
      is CounterEvent.ReadyForNext -> event.snapshot
      else -> counter.snapshot()
    }
    Log.d("CashVisionScan", "Manual Next Note tapped -> state=${snapshot.gateState} total=${baseBalanceRupees + snapshot.totalRupees}")
    waitingEnteredAtMs = 0L
    waitingHintSpoken = false
    spokenAnnouncement = "Ready."
    feedback.vibrate(HapticPattern.READY_FOR_NEXT, settings.vibrationEnabled)
    feedback.playPhraseOrPlaceholder(
      lang,
      listOf("${pfx}_next_ready"),
      "Ready.",
      forceRepeat = true,
    )
  }

  fun performUndo() {
    if (!isWalletLoaded) return
    val lang = settings.language
    val pfx = lang.code
    val event = counter.undo()
    snapshot = when (event) {
      is CounterEvent.Undone -> {
        val newTotal = baseBalanceRupees + event.snapshot.totalRupees
        scope.launch {
          walletRepository.saveSessionNotes(event.snapshot.countedNotes, baseBalanceRupees)
        }
        val clips = listOf("${pfx}_removed") + NumberClipComposer.amountClipNames(lang, event.removedRupees) +
          listOf("${pfx}_total") + NumberClipComposer.amountClipNames(lang, newTotal)
        waitingEnteredAtMs = 0L
        waitingHintSpoken = false
        feedback.vibrate(HapticPattern.NOTE_COUNTED, settings.vibrationEnabled)
        spokenAnnouncement = "Undid ${event.removedRupees}. Total $newTotal."
        feedback.playPhraseOrPlaceholder(lang, clips, "Undid ${event.removedRupees}. Total $newTotal.", forceRepeat = true)
        event.snapshot
      }
      is CounterEvent.NothingToUndo -> {
        feedback.vibrate(HapticPattern.WARNING_OR_SCAN_AGAIN, settings.vibrationEnabled)
        spokenAnnouncement = "Nothing to undo."
        feedback.playPhraseOrPlaceholder(lang, listOf("${pfx}_nothing_to_undo"), "Nothing to undo.", forceRepeat = true)
        event.snapshot
      }
      else -> counter.snapshot()
    }
  }

  fun performRepeat() {
    val lang = settings.language
    val pfx = lang.code
    val event = counter.repeat()
    if (event is CounterEvent.RepeatSummary) {
      snapshot = event.snapshot
      val walletTotal = baseBalanceRupees + event.snapshot.totalRupees
      val clips = listOf("${pfx}_total") + NumberClipComposer.amountClipNames(lang, walletTotal)
      spokenAnnouncement = "Total Rs $walletTotal. ${event.message}"
      feedback.playPhraseOrPlaceholder(lang, clips, "Total rupees $walletTotal. ${event.message}", forceRepeat = true)
    }
  }

  fun performReset() {
    if (!isWalletLoaded) return
    val lang = settings.language
    val pfx = lang.code
    val event = counter.reset()
    if (event is CounterEvent.ResetDone) {
      baseBalanceRupees = 0
      snapshot = event.snapshot
      waitingEnteredAtMs = 0L
      waitingHintSpoken = false
      scope.launch { walletRepository.resetWallet() }
      feedback.vibrate(HapticPattern.READY_FOR_NEXT, settings.vibrationEnabled)
      spokenAnnouncement = "Reset. Total 0."
      feedback.playPhraseOrPlaceholder(lang, listOf("${pfx}_reset_done"), "Reset. Total 0.", forceRepeat = true)
    }
  }

  val voiceManager = remember {
    VoiceCommandManager(
      context = context,
      allowBareAmount = false,
      onCommand = { cmd, heard ->
        mainExecutor.execute {
          when (cmd) {
            VoiceCommand.Undo -> performUndo()
            VoiceCommand.Repeat -> performRepeat()
            VoiceCommand.Reset -> performReset()
            VoiceCommand.NextNote -> performNextNote()
            is VoiceCommand.PayAmount -> {
              spokenAnnouncement = "Heard pay ${cmd.amountRupees} rupees. Opening payment to confirm."
              feedback.playPhraseOrPlaceholder(
                settings.language,
                emptyList(),
                spokenAnnouncement,
                forceRepeat = true,
              )
              onOpenPaymentWithAmount(cmd.amountRupees)
            }
            VoiceCommand.Unknown -> {
              spokenAnnouncement = "Heard \"$heard\". Say Undo, Repeat, Next, Reset, or Pay 50 rupees."
              feedback.playPhraseOrPlaceholder(settings.language, emptyList(), spokenAnnouncement, forceRepeat = true)
            }
          }
        }
      },
      onStatus = { status ->
        mainExecutor.execute {
          spokenAnnouncement = status
        }
      },
      onListeningChanged = { listening ->
        mainExecutor.execute {
          isVoiceListening = listening
          if (!listening) {
            feedback.setMutedForVoice(false)
          }
        }
      },
    )
  }

  val audioPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    if (granted) {
      feedback.prepareForVoiceListening(settings.vibrationEnabled) {
        voiceManager.startListening(settings.language)
      }
    } else {
      feedback.setMutedForVoice(false)
      spokenAnnouncement = "Microphone denied. Use buttons."
    }
  }

  fun triggerVoiceCommand() {
    feedback.stopAll()
    if (!voiceManager.isOnDeviceAvailable()) {
      feedback.setMutedForVoice(false)
      spokenAnnouncement = voiceManager.unavailableReason(settings.language)
      feedback.playPhraseOrPlaceholder(settings.language, emptyList(), spokenAnnouncement, forceRepeat = true)
      return
    }
    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
      PackageManager.PERMISSION_GRANTED
    if (granted) {
      // Stop ALL speech immediately, short beep + vibe, wait for beep to end, THEN listen silently.
      feedback.prepareForVoiceListening(settings.vibrationEnabled) {
        voiceManager.startListening(settings.language)
      }
    } else {
      audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
  }

  LaunchedEffect(Unit) {
    val saved = walletRepository.getWallet()
    if (saved.scannedNotes.isNotEmpty()) {
      baseBalanceRupees = saved.balanceRupees - saved.scannedNotes.sum()
      counter.restoreNotes(saved.scannedNotes)
    } else {
      baseBalanceRupees = saved.balanceRupees
    }
    snapshot = counter.snapshot()
    isWalletLoaded = true
    spokenAnnouncement = "Ready."
  }

  val cameraController = remember {
    CameraController(
      context = context,
      onFrame = { bitmap, quality ->
        val boxFraction = activeBoxFractionRef.get()
        val result = classifier.classify(bitmap, boxFraction)
        mainExecutor.execute {
          if (!isWalletLoaded) {
            return@execute
          }
          val lang = settings.language
          val pfx = lang.code
          lastLatencyMs = result.inferenceMs
          val now = System.currentTimeMillis()

          val predSummary = when (result) {
            is FrameClassification.Note -> "note=${result.rupees}"
            is FrameClassification.Other -> "other"
            is FrameClassification.Empty -> "empty"
            is FrameClassification.ScanAgain -> "scan_again(top=${result.topLabel.ifEmpty { "?" }})"
          }

          // While listening for a voice command, never talk over the microphone.
          if (isVoiceListening) {
            liveDiagLine = "Listening… ($predSummary ${(result.confidence * 100).toInt()}%)"
            return@execute
          }

          // Phase 9 safety hook: camera-blocked, glare, or low-light warning (throttled).
          if (quality.isLikelyBlocked) {
            safetyAlert = "Camera blocked."
            if (now - lastSafetyAlertAtMs > 6000L) {
              lastSafetyAlertAtMs = now
              feedback.vibrate(HapticPattern.WARNING_OR_SCAN_AGAIN, settings.vibrationEnabled)
              feedback.playPhraseOrPlaceholder(lang, listOf("${pfx}_camera_blocked"), "Camera blocked.")
            }
          } else if (quality.isOverexposed) {
            safetyAlert = "Too much glare."
            if (now - lastSafetyAlertAtMs > 6000L) {
              lastSafetyAlertAtMs = now
              feedback.playPhraseOrPlaceholder(lang, emptyList(), "Too much glare.")
            }
          } else if (quality.isTooDark) {
            safetyAlert = "Low light. Turn on torch."
            if (now - lastSafetyAlertAtMs > 8000L) {
              lastSafetyAlertAtMs = now
              feedback.playPhraseOrPlaceholder(lang, listOf("${pfx}_low_light"), "Low light.")
            }
          } else {
            safetyAlert = null
          }

          val event = counter.onFrame(result)
          val s = counter.snapshot()
          Log.d(
            "CashVisionScan",
            "pred=$predSummary conf=${"%.3f".format(result.confidence)} ms=${result.inferenceMs} " +
              "luma=${"%.1f".format(quality.meanLuma)} state=${s.gateState} " +
              "pending=${s.pendingNoteCandidate}x${s.pendingStreak} emptyStreak=${s.emptyStreak} " +
              "event=${event::class.simpleName} total=${baseBalanceRupees + s.totalRupees}",
          )

          // Update quiet diagnostic line (NOT a TalkBack liveRegion so it never spams/repeats!).
          liveDiagLine = "Model: $predSummary (${(result.confidence * 100).toInt()}%) | " +
            "${result.inferenceMs} ms | Gate: ${s.gateState} (e=${s.emptyStreak}/3)"
          snapshot = s

          // Short gentle reminder only if stuck waiting for empty for >= 5 s.
          if (s.gateState == CounterGateState.WAITING_FOR_EMPTY &&
            event is CounterEvent.None &&
            waitingEnteredAtMs > 0L &&
            !waitingHintSpoken &&
            now - waitingEnteredAtMs >= 5000L
          ) {
            waitingHintSpoken = true
            spokenAnnouncement = "Remove note."
            feedback.playPhraseOrPlaceholder(lang, listOf("${pfx}_remove_note"), "Remove note.", forceRepeat = true)
          }

          when (event) {
            is CounterEvent.NoteCounted -> {
              val newTotal = baseBalanceRupees + event.snapshot.totalRupees
              waitingEnteredAtMs = now
              waitingHintSpoken = false
              spokenAnnouncement = "${event.rupees}. Total $newTotal."
              lastEventFeedbackAtMs = now
              scope.launch {
                walletRepository.saveSessionNotes(event.snapshot.countedNotes, baseBalanceRupees)
              }
              val clips = listOf("${pfx}_added") + NumberClipComposer.amountClipNames(lang, event.rupees) +
                listOf("${pfx}_total") + NumberClipComposer.amountClipNames(lang, newTotal)
              feedback.vibrate(HapticPattern.NOTE_COUNTED, settings.vibrationEnabled)
              feedback.playPhraseOrPlaceholder(
                lang,
                clips,
                spokenAnnouncement,
                forceRepeat = true,
              )
            }
            is CounterEvent.ReadyForNext -> {
              waitingEnteredAtMs = 0L
              waitingHintSpoken = false
              spokenAnnouncement = "Ready."
              lastEventFeedbackAtMs = now
              feedback.vibrate(HapticPattern.READY_FOR_NEXT, settings.vibrationEnabled)
              feedback.playPhraseOrPlaceholder(lang, listOf("${pfx}_next_ready"), "Ready.", forceRepeat = true)
            }
            is CounterEvent.OtherDetected -> {
              if (now - lastEventFeedbackAtMs > 2500L) {
                lastEventFeedbackAtMs = now
                spokenAnnouncement = "Not supported."
                feedback.vibrate(HapticPattern.WARNING_OR_SCAN_AGAIN, settings.vibrationEnabled)
                feedback.playPhraseOrPlaceholder(lang, listOf("${pfx}_not_supported"), "Not supported.")
              }
            }
            is CounterEvent.ScanAgain -> {
              if (classifier.isModelReady && now - lastEventFeedbackAtMs > 2500L) {
                lastEventFeedbackAtMs = now
                spokenAnnouncement = "Scan again."
                feedback.vibrate(HapticPattern.WARNING_OR_SCAN_AGAIN, settings.vibrationEnabled)
                feedback.playPhraseOrPlaceholder(lang, listOf("${pfx}_scan_again"), "Scan again.")
              }
            }
            is CounterEvent.None -> Unit
            else -> Unit
          }
        }
      },
      onCameraError = { err -> mainExecutor.execute { cameraError = err } },
    )
  }

  DisposableEffect(Unit) {
    VolumeKeyVoiceHook.onTrigger = { triggerVoiceCommand() }
    onDispose {
      VolumeKeyVoiceHook.onTrigger = null
      feedback.setMutedForVoice(false)
      voiceManager.close()
      cameraController.release()
      classifier.close()
    }
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    topBar = {
      CenterAlignedTopAppBar(
        title = {
          Text(
            text = "Count Notes",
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
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (!classifier.isModelReady) {
        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
          ),
        ) {
          Text(
            text = classifier.statusMessage,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(14.dp),
          )
        }
      }

      if (safetyAlert != null) {
        Card(
          modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Assertive },
          colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
          ),
        ) {
          Text(
            text = safetyAlert!!,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(14.dp),
          )
        }
      }

      if (!hasCameraPermission) {
        Card(modifier = Modifier.fillMaxWidth()) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
              text = "Camera permission is needed to scan notes offline. Photos stay on your phone.",
              fontSize = 17.sp,
            )
            LargeActionButton(
              label = "Allow Camera",
              spokenDescription = "Allow camera permission to scan notes offline",
              onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
            )
          }
        }
      } else {
        // Square PreviewView (FILL_CENTER) + matching 0.72 centered square guide box:
        // only pixels inside the yellow box are cropped and classified.
        Box(
          modifier = Modifier.fillMaxWidth(),
          contentAlignment = Alignment.Center,
        ) {
          Box(
            modifier = Modifier
              .widthIn(max = 300.dp)
              .fillMaxWidth()
              .aspectRatio(1f)
              .semantics {
                contentDescription = "Camera preview with centered yellow guide box. Place one note inside the box."
              },
          ) {
            AndroidView(
              modifier = Modifier.fillMaxSize(),
              factory = { ctx ->
                PreviewView(ctx).apply {
                  scaleType = PreviewView.ScaleType.FILL_CENTER
                }.also { previewView ->
                  cameraController.start(lifecycleOwner, previewView)
                }
              },
            )
            GuideBoxOverlay(boxFraction = activeBoxFraction, modifier = Modifier.fillMaxSize())
            Text(
              text = if (tightGuideBox) "Closer box: ONE note inside" else "Place ONE note inside yellow box",
              color = Color.White,
              fontSize = 13.sp,
              fontWeight = FontWeight.Bold,
              modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp)
                .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp),
            )
          }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          LargeSecondaryButton(
            label = if (torchOn) "Torch OFF" else "Torch ON",
            spokenDescription = if (torchOn) "Turn off camera flashlight" else "Turn on camera flashlight for low light",
            modifier = Modifier.weight(1f),
            onClick = {
              val desired = !torchOn
              if (cameraController.setTorchEnabled(desired)) {
                torchOn = desired
                onTorchStatusChanged?.invoke(desired)
              } else {
                spokenAnnouncement = "Torch is not available on this device or camera is still starting."
              }
            },
          )
          LargeSecondaryButton(
            label = if (tightGuideBox) "Box: Closer" else "Box: Normal",
            spokenDescription = if (tightGuideBox) {
              "Closer guide box active to ignore nearby objects. Tap to switch to normal box."
            } else {
              "Normal guide box active. Tap for closer box to ignore nearby objects."
            },
            modifier = Modifier.weight(1f),
            onClick = {
              tightGuideBox = !tightGuideBox
              activeBoxFractionRef.set(
                if (tightGuideBox) GuideBoxCrop.TIGHT_GUIDE_BOX_FRACTION else GuideBoxCrop.GUIDE_BOX_FRACTION,
              )
              spokenAnnouncement = if (tightGuideBox) {
                "Closer guide box on. Helps ignore nearby objects."
              } else {
                "Normal guide box on."
              }
            },
          )
        }
      }

      CountingSummaryCard(
        snapshot = snapshot,
        totalWalletRupees = baseBalanceRupees + snapshot.totalRupees,
        spokenAnnouncement = cameraError ?: spokenAnnouncement,
        diagLine = liveDiagLine,
      )

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LargeActionButton(
          label = "Undo",
          spokenDescription = "Undo last counted note",
          modifier = Modifier.weight(1f),
          containerColor = MaterialTheme.colorScheme.secondary,
          contentColor = MaterialTheme.colorScheme.onSecondary,
          onClick = { performUndo() },
        )
        LargeActionButton(
          label = "Repeat",
          spokenDescription = "Repeat current total and last note",
          modifier = Modifier.weight(1f),
          containerColor = MaterialTheme.colorScheme.tertiary,
          contentColor = MaterialTheme.colorScheme.onTertiary,
          onClick = { performRepeat() },
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LargeSecondaryButton(
          label = "Voice (or Vol btn)",
          spokenDescription = "Stop speech and start offline voice command. You can also press a volume button.",
          modifier = Modifier.weight(1f),
          onClick = { triggerVoiceCommand() },
        )
        LargeSecondaryButton(
          label = "Reset All",
          spokenDescription = "Reset counted notes and saved wallet balance to zero",
          modifier = Modifier.weight(1f),
          onClick = { performReset() },
        )
      }

      // Quiet backup button (normal use resets automatically when the note is removed).
      if (snapshot.gateState == CounterGateState.WAITING_FOR_EMPTY) {
        LargeSecondaryButton(
          label = "Next Note (Backup)",
          spokenDescription = "Backup button. Tap only if the app does not unlock after removing the previous note.",
          onClick = { performNextNote() },
        )
      }

      LargeSecondaryButton(
        label = "Back to Home",
        spokenDescription = "Back to Home screen",
        onClick = onBack,
      )
    }
  }
}

@Composable
private fun CountingSummaryCard(
  snapshot: CounterSnapshot,
  totalWalletRupees: Int,
  spokenAnnouncement: String,
  diagLine: String,
) {
  val gateText = if (snapshot.gateState == CounterGateState.WAITING_FOR_EMPTY) {
    "Remove note"
  } else {
    "Ready"
  }

  // IMPORTANT: Do NOT put liveRegion on the whole card — diagLine updates every frame and would spam TalkBack!
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(
      containerColor = MaterialTheme.colorScheme.secondaryContainer,
      contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ),
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(
        text = "Wallet Total: Rs $totalWalletRupees (${snapshot.noteCount} scanned)",
        fontSize = 23.sp,
        fontWeight = FontWeight.Bold,
      )
      Text(text = gateText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
      Text(
        text = spokenAnnouncement,
        fontSize = 15.sp,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
      )
      if (snapshot.countsByDenomination.isNotEmpty()) {
        val breakdown = snapshot.countsByDenomination.entries.joinToString(", ") { (v, c) -> "Rs $v x $c" }
        Text(text = breakdown, fontSize = 14.sp)
      }
      Text(text = diagLine, fontSize = 13.sp)
    }
  }
}

@Composable
private fun GuideBoxOverlay(
  boxFraction: Float,
  modifier: Modifier = Modifier,
) {
  Canvas(modifier = modifier) {
    val side = size.minDimension * boxFraction
    val left = (size.width - side) / 2f
    val top = (size.height - side) / 2f
    val right = left + side
    val bottom = top + side
    val shade = Color.Black.copy(alpha = 0.56f)

    // Dim outer region so the classified area is obvious.
    drawRect(color = shade, topLeft = Offset.Zero, size = Size(size.width, top))
    drawRect(color = shade, topLeft = Offset(0f, bottom), size = Size(size.width, size.height - bottom))
    drawRect(color = shade, topLeft = Offset(0f, top), size = Size(left, side))
    drawRect(color = shade, topLeft = Offset(right, top), size = Size(size.width - right, side))

    // High-contrast yellow guide border + corner brackets matching the exact crop sent to LiteRT.
    val borderColor = Color(0xFFFFD600)
    val strokePx = 3.dp.toPx()
    drawRect(
      color = borderColor,
      topLeft = Offset(left, top),
      size = Size(side, side),
      style = Stroke(width = strokePx),
    )
    val tick = side * 0.14f
    val bracketStroke = 5.dp.toPx()
    drawLine(borderColor, Offset(left, top), Offset(left + tick, top), bracketStroke)
    drawLine(borderColor, Offset(left, top), Offset(left, top + tick), bracketStroke)
    drawLine(borderColor, Offset(right, top), Offset(right - tick, top), bracketStroke)
    drawLine(borderColor, Offset(right, top), Offset(right, top + tick), bracketStroke)
    drawLine(borderColor, Offset(left, bottom), Offset(left + tick, bottom), bracketStroke)
    drawLine(borderColor, Offset(left, bottom), Offset(left, bottom - tick), bracketStroke)
    drawLine(borderColor, Offset(right, bottom), Offset(right - tick, bottom), bracketStroke)
    drawLine(borderColor, Offset(right, bottom), Offset(right, bottom - tick), bracketStroke)
  }
}
