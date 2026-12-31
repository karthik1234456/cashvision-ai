package com.cashvision.app.ui.mrp

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.cashvision.app.VolumeKeyVoiceHook
import com.cashvision.app.audio.CashVisionFeedback
import com.cashvision.app.audio.HapticPattern
import com.cashvision.app.audio.VoiceCommand
import com.cashvision.app.audio.VoiceCommandManager
import com.cashvision.app.camera.CameraController
import com.cashvision.app.data.SettingsStore
import com.cashvision.app.domain.MrpAmount
import com.cashvision.app.domain.MrpComparison
import com.cashvision.app.domain.MrpParseResult
import com.cashvision.app.domain.MrpParser
import com.cashvision.app.ml.GuideBoxCrop
import com.cashvision.app.ui.components.LargeActionButton
import com.cashvision.app.ui.components.LargeSecondaryButton
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/**
 * Offline printed MRP reader & price checker (PRD V1.5, Phase 12).
 * Uses bundled ML Kit Latin Text Recognition (no internet/cloud download).
 * Always asks the user to confirm the detected MRP, warns if asked price is higher,
 * and says "I can't read the price." whenever the label is unclear or ambiguous.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MrpScreen(
  settingsStore: SettingsStore,
  feedback: CashVisionFeedback,
  onOpenPaymentWithAmount: (Int) -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val mainExecutor = remember { ContextCompat.getMainExecutor(context) }
  val settings by settingsStore.settings.collectAsStateWithLifecycle()

  var hasCameraPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED,
    )
  }
  val cameraPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted -> hasCameraPermission = granted }

  val textRecognizer = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

  var isReading by remember { mutableStateOf(false) }
  var torchOn by remember { mutableStateOf(false) }
  var candidateMrp by remember { mutableStateOf<MrpAmount?>(null) }
  var confirmedMrp by remember { mutableStateOf<MrpAmount?>(null) }
  var matchedSnippet by remember { mutableStateOf("") }
  var askedDigits by remember { mutableStateOf("") }
  var statusMessage by remember { mutableStateOf("Point the yellow box at the printed MRP label, then tap Read MRP.") }
  var voiceStatus by remember { mutableStateOf("") }

  fun announce(text: String, pattern: HapticPattern? = null) {
    statusMessage = text
    if (pattern != null) {
      feedback.vibrate(pattern, settings.vibrationEnabled)
    }
    feedback.playPhraseOrPlaceholder(settings.language, emptyList(), text, forceRepeat = true)
  }

  val cameraController = remember {
    CameraController(
      context = context,
      onFrame = { _, _ -> },
      onCameraError = { err -> mainExecutor.execute { statusMessage = err } },
    )
  }

  val voiceManager = remember {
    VoiceCommandManager(
      context = context,
      allowBareAmount = true,
      onCommand = { cmd, heard ->
        mainExecutor.execute {
          when (cmd) {
            is VoiceCommand.PayAmount -> {
              askedDigits = cmd.amountRupees.toString()
              val mrp = confirmedMrp
              if (mrp != null) {
                val cmp = MrpParser.compareAskedPrice(mrp, cmd.amountRupees)
                val msg = "Heard rupees ${cmd.amountRupees}. ${MrpParser.describeComparison(cmp)}"
                voiceStatus = msg
                announce(
                  msg,
                  if (cmp is MrpComparison.Higher) HapticPattern.WARNING_OR_SCAN_AGAIN else HapticPattern.EXACT_OR_SAVED,
                )
              } else {
                voiceStatus = "Heard \"$heard\". First scan and confirm the printed MRP."
              }
            }
            VoiceCommand.Reset -> {
              askedDigits = ""
              voiceStatus = "Cleared asked price."
            }
            else -> {
              voiceStatus = "Heard \"$heard\". Say the asked price like \"50 rupees\", or use buttons."
            }
          }
        }
      },
      onStatus = { s -> mainExecutor.execute { voiceStatus = s } },
      onListeningChanged = { listening ->
        mainExecutor.execute {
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
      voiceStatus = "Microphone denied. Use the large number buttons."
    }
  }

  fun triggerVoiceCommand() {
    feedback.stopAll()
    if (!voiceManager.isOnDeviceAvailable()) {
      feedback.setMutedForVoice(false)
      val reason = voiceManager.unavailableReason(settings.language)
      voiceStatus = reason
      feedback.playPhraseOrPlaceholder(settings.language, emptyList(), reason, forceRepeat = true)
      return
    }
    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
      PackageManager.PERMISSION_GRANTED
    if (granted) {
      feedback.prepareForVoiceListening(settings.vibrationEnabled) {
        voiceManager.startListening(settings.language)
      }
    } else {
      audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
  }

  fun readMrpNow() {
    if (isReading) return
    isReading = true
    statusMessage = "Reading printed label offline…"
    cameraController.requestCroppedCapture(GuideBoxCrop.GUIDE_BOX_FRACTION) { bitmap ->
      try {
        val image = InputImage.fromBitmap(bitmap, 0)
        textRecognizer.process(image)
          .addOnSuccessListener(mainExecutor) { visionText ->
            val raw = visionText.text
            Log.d("CashVisionMRP", "OCR text: ${raw.replace('\n', ' ')}")
            when (val parsed = MrpParser.parse(raw)) {
              is MrpParseResult.Found -> {
                candidateMrp = parsed.amount
                matchedSnippet = parsed.matchedLine
                announce(
                  "Found MRP ${parsed.amount.spokenText()}. Please tap Confirm MRP to continue, or try again.",
                  HapticPattern.NOTE_COUNTED,
                )
              }
              is MrpParseResult.Unclear -> {
                candidateMrp = null
                matchedSnippet = ""
                Log.d("CashVisionMRP", "Unclear MRP: ${parsed.reason}")
                announce(
                  "${MrpParser.UNCLEAR_MESSAGE} Move closer, turn on torch, or try again.",
                  HapticPattern.WARNING_OR_SCAN_AGAIN,
                )
              }
            }
          }
          .addOnFailureListener(mainExecutor) { exc ->
            Log.w("CashVisionMRP", "ML Kit OCR failed", exc)
            candidateMrp = null
            matchedSnippet = ""
            announce(
              "${MrpParser.UNCLEAR_MESSAGE} Move closer, turn on torch, or try again.",
              HapticPattern.WARNING_OR_SCAN_AGAIN,
            )
          }
          .addOnCompleteListener(mainExecutor) {
            if (!bitmap.isRecycled) bitmap.recycle()
            isReading = false
          }
      } catch (t: Throwable) {
        Log.w("CashVisionMRP", "MRP recognizer closed or failed before start", t)
        if (!bitmap.isRecycled) bitmap.recycle()
        mainExecutor.execute {
          isReading = false
          announce(
            "${MrpParser.UNCLEAR_MESSAGE} Move closer, turn on torch, or try again.",
            HapticPattern.WARNING_OR_SCAN_AGAIN,
          )
        }
      }
    }
  }

  DisposableEffect(Unit) {
    VolumeKeyVoiceHook.onTrigger = { triggerVoiceCommand() }
    onDispose {
      VolumeKeyVoiceHook.onTrigger = null
      feedback.setMutedForVoice(false)
      voiceManager.close()
      cameraController.release()
      textRecognizer.close()
    }
  }

  val askedAmount = askedDigits.toIntOrNull() ?: 0
  val comparison = if (confirmedMrp != null && askedAmount > 0) {
    MrpParser.compareAskedPrice(confirmedMrp!!, askedAmount)
  } else {
    null
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    topBar = {
      CenterAlignedTopAppBar(
        title = {
          Text(
            text = "Read MRP & Check Price",
            fontSize = 21.sp,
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
      Card(
        modifier = Modifier
          .fillMaxWidth()
          .semantics { liveRegion = LiveRegionMode.Polite },
        colors = CardDefaults.cardColors(
          containerColor = if (comparison is MrpComparison.Higher) {
            MaterialTheme.colorScheme.error
          } else {
            MaterialTheme.colorScheme.secondaryContainer
          },
          contentColor = if (comparison is MrpComparison.Higher) {
            MaterialTheme.colorScheme.onError
          } else {
            MaterialTheme.colorScheme.onSecondaryContainer
          },
        ),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(text = statusMessage, fontSize = 16.sp, fontWeight = FontWeight.Bold)
          if (matchedSnippet.isNotEmpty() && confirmedMrp == null) {
            Text(text = "Detected text: $matchedSnippet", fontSize = 13.sp)
          }
          if (voiceStatus.isNotEmpty()) {
            Text(text = voiceStatus, fontSize = 14.sp)
          }
        }
      }

      // STEP 1: Scan & confirm printed MRP
      if (confirmedMrp == null) {
        if (!hasCameraPermission) {
          LargeActionButton(
            label = "Allow Camera",
            spokenDescription = "Allow camera permission to read printed MRP offline",
            onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
          )
        } else {
          Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
          ) {
            Box(
              modifier = Modifier
                .widthIn(max = 280.dp)
                .fillMaxWidth()
                .aspectRatio(1f)
                .semantics {
                  contentDescription = "Camera preview for MRP label. Place the printed MRP inside the yellow box."
                },
            ) {
              AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                  PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                  }.also { cameraController.start(lifecycleOwner, it) }
                },
              )
              MrpGuideBox(modifier = Modifier.fillMaxSize())
            }
          }

          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LargeActionButton(
              label = if (isReading) "Reading…" else "Read MRP",
              spokenDescription = "Read printed MRP label inside the yellow box",
              modifier = Modifier.weight(1f),
              enabled = !isReading,
              onClick = { readMrpNow() },
            )
            LargeSecondaryButton(
              label = if (torchOn) "Torch OFF" else "Torch ON",
              spokenDescription = if (torchOn) "Turn off flashlight" else "Turn on flashlight for small print",
              modifier = Modifier.weight(1f),
              onClick = {
                val desired = !torchOn
                if (cameraController.setTorchEnabled(desired)) {
                  torchOn = desired
                } else {
                  statusMessage = "Torch is not available on this phone."
                }
              },
            )
          }
        }

        val found = candidateMrp
        if (found != null) {
          LargeActionButton(
            label = "Confirm MRP: ${found.format()}",
            spokenDescription = "Confirm printed MRP ${found.spokenText()}",
            containerColor = MaterialTheme.colorScheme.secondary,
            contentColor = MaterialTheme.colorScheme.onSecondary,
            onClick = {
              confirmedMrp = found
              announce("MRP confirmed, ${found.spokenText()}. Now enter the price asked by the shopkeeper.", HapticPattern.EXACT_OR_SAVED)
            },
          )
          LargeSecondaryButton(
            label = "Wrong — Scan Again",
            spokenDescription = "Discard detected MRP and scan again",
            onClick = {
              candidateMrp = null
              matchedSnippet = ""
              statusMessage = "Cleared. Point the yellow box at the printed MRP and tap Read MRP."
            },
          )
        }
      } else {
        // STEP 2: Enter asked price and warn if higher than MRP
        val mrp = confirmedMrp!!
        Card(modifier = Modifier.fillMaxWidth()) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = "Confirmed MRP: ${mrp.format()}", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(text = "Asked price: Rs $askedAmount", fontSize = 28.sp, fontWeight = FontWeight.Bold)
            if (comparison != null) {
              Text(
                text = MrpParser.describeComparison(comparison),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
              )
            }
          }
        }

        LargeSecondaryButton(
          label = "Voice (or Vol btn)",
          spokenDescription = "Stop speech and say the shopkeeper asked price offline",
          onClick = { triggerVoiceCommand() },
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf(10, 50, 100).forEach { add ->
            LargeSecondaryButton(
              label = "+$add",
              spokenDescription = "Add $add rupees to asked price",
              modifier = Modifier.weight(1f),
              onClick = {
                val updated = (askedAmount + add).coerceAtMost(99999)
                askedDigits = updated.toString()
                val cmp = MrpParser.compareAskedPrice(mrp, updated)
                announce(
                  MrpParser.describeComparison(cmp),
                  if (cmp is MrpComparison.Higher) HapticPattern.WARNING_OR_SCAN_AGAIN else HapticPattern.NOTE_COUNTED,
                )
              },
            )
          }
        }
        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9")).forEach { row ->
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { d ->
              LargeSecondaryButton(
                label = d,
                spokenDescription = "Digit $d",
                modifier = Modifier.weight(1f),
                onClick = { if (askedDigits.length < 5) askedDigits += d },
              )
            }
          }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          LargeSecondaryButton(
            label = "Clear",
            spokenDescription = "Clear asked price",
            modifier = Modifier.weight(1f),
            onClick = { askedDigits = "" },
          )
          LargeSecondaryButton(
            label = "0",
            spokenDescription = "Digit 0",
            modifier = Modifier.weight(1f),
            onClick = { if (askedDigits.isNotEmpty() && askedDigits.length < 5) askedDigits += "0" },
          )
          LargeSecondaryButton(
            label = "Del",
            spokenDescription = "Delete last digit",
            modifier = Modifier.weight(1f),
            onClick = { if (askedDigits.isNotEmpty()) askedDigits = askedDigits.dropLast(1) },
          )
        }

        if (askedAmount > 0) {
          LargeActionButton(
            label = "Check Asked Price: Rs $askedAmount",
            spokenDescription = "Compare asked price rupees $askedAmount with MRP ${mrp.spokenText()}",
            onClick = {
              val cmp = MrpParser.compareAskedPrice(mrp, askedAmount)
              announce(
                MrpParser.describeComparison(cmp),
                if (cmp is MrpComparison.Higher) HapticPattern.WARNING_OR_SCAN_AGAIN else HapticPattern.EXACT_OR_SAVED,
              )
            },
          )
          LargeActionButton(
            label = "Open Payment for Rs $askedAmount",
            spokenDescription = "Open payment screen with asked price rupees $askedAmount to confirm",
            containerColor = MaterialTheme.colorScheme.secondary,
            contentColor = MaterialTheme.colorScheme.onSecondary,
            onClick = { onOpenPaymentWithAmount(askedAmount) },
          )
        }

        LargeSecondaryButton(
          label = "Scan Another MRP",
          spokenDescription = "Clear confirmed MRP and scan another product label",
          onClick = {
            confirmedMrp = null
            candidateMrp = null
            matchedSnippet = ""
            askedDigits = ""
            statusMessage = "Point the yellow box at the printed MRP label, then tap Read MRP."
          },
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
private fun MrpGuideBox(modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val side = size.minDimension * GuideBoxCrop.GUIDE_BOX_FRACTION
    val left = (size.width - side) / 2f
    val top = (size.height - side) / 2f
    val shade = Color.Black.copy(alpha = 0.50f)
    drawRect(color = shade, topLeft = Offset.Zero, size = Size(size.width, top))
    drawRect(color = shade, topLeft = Offset(0f, top + side), size = Size(size.width, size.height - (top + side)))
    drawRect(color = shade, topLeft = Offset(0f, top), size = Size(left, side))
    drawRect(color = shade, topLeft = Offset(left + side, top), size = Size(size.width - (left + side), side))
    drawRect(
      color = Color(0xFFFFD600),
      topLeft = Offset(left, top),
      size = Size(side, side),
      style = Stroke(width = 3.dp.toPx()),
    )
  }
}
