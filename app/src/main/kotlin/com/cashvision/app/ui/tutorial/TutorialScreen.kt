package com.cashvision.app.ui.tutorial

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cashvision.app.audio.CashVisionFeedback
import com.cashvision.app.data.SettingsStore
import com.cashvision.app.ui.components.LargeActionButton
import com.cashvision.app.ui.components.LargeSecondaryButton

private data class TutorialStep(
  val title: String,
  val body: String,
  val clipSuffix: String? = null,
)

private val TUTORIAL_STEPS = listOf(
  TutorialStep(
    title = "1. Offline & Private",
    body = "Welcome to CashVision. It works completely offline with no internet permission. Everything stays on your phone.",
    clipSuffix = "tutorial_welcome",
  ),
  TutorialStep(
    title = "2. Count Notes One at a Time",
    body = "Open Count Notes and hold one note steady inside the yellow box. After you hear the value and feel a buzz, move the note away until you hear Ready. If unsure, the app says Scan again and never guesses.",
  ),
  TutorialStep(
    title = "3. Undo, Repeat, Reset & Voice",
    body = "Large Undo, Repeat, and Reset buttons are always on screen. Tap Voice or press a volume button to stop speech and speak Undo, Repeat, Next, Reset, or Pay an amount offline. If voice is unavailable on your phone, use the buttons.",
  ),
  TutorialStep(
    title = "4. Wallet Memory (I'm going out)",
    body = "Every counted note is saved to My Wallet immediately, so your balance survives closing or restarting the phone. You can also adjust or reset it manually.",
  ),
  TutorialStep(
    title = "5. Paying & Checking Change",
    body = "In Pay & Check Change, enter and confirm the bill amount, add the notes you paid, and enter the change returned. The app says correct, short by X, or extra by X, and reminds you to check coins separately. Your wallet updates only after you confirm.",
  ),
  TutorialStep(
    title = "6. Read MRP & Transaction History",
    body = "Use Read MRP & Check Price to read a printed MRP label offline and warn if the shopkeeper asks more. Open Transaction History to review past payments, change checks, and wallet updates.",
  ),
  TutorialStep(
    title = "7. Low Light, Blocked Lens & Battery",
    body = "In dim light, tap Torch ON. Use Box: Closer if nearby objects distract the scanner. If your finger covers the camera, CashVision warns you. It also speaks warnings at 30 percent and 15 percent battery.",
  ),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TutorialScreen(
  settingsStore: SettingsStore,
  feedback: CashVisionFeedback,
  onDone: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val settings by settingsStore.settings.collectAsStateWithLifecycle()
  var stepIndex by remember { mutableIntStateOf(0) }
  val step = TUTORIAL_STEPS[stepIndex]

  fun speakStep(index: Int) {
    val s = TUTORIAL_STEPS[index]
    val clips = s.clipSuffix?.let { listOf("${settings.language.code}_$it") }.orEmpty()
    feedback.playPhraseOrPlaceholder(
      settings.language,
      clips,
      "${s.title}. ${s.body}",
      forceRepeat = true,
    )
  }

  LaunchedEffect(stepIndex) {
    speakStep(stepIndex)
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    topBar = {
      CenterAlignedTopAppBar(
        title = {
          Text(
            text = "Spoken Tutorial",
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
      verticalArrangement = Arrangement.spacedBy(16.dp),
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
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "Step ${stepIndex + 1} of ${TUTORIAL_STEPS.size}",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = step.title,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() },
          )
          Text(
            text = step.body,
            fontSize = 17.sp,
          )
        }
      }

      LargeActionButton(
        label = "Repeat Step",
        spokenDescription = "Repeat this tutorial step aloud",
        onClick = { speakStep(stepIndex) },
      )

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LargeSecondaryButton(
          label = "Previous",
          spokenDescription = "Previous tutorial step",
          enabled = stepIndex > 0,
          modifier = Modifier.weight(1f),
          onClick = { if (stepIndex > 0) stepIndex -= 1 },
        )
        if (stepIndex < TUTORIAL_STEPS.lastIndex) {
          LargeActionButton(
            label = "Next Step",
            spokenDescription = "Go to next tutorial step",
            modifier = Modifier.weight(1f),
            containerColor = MaterialTheme.colorScheme.secondary,
            contentColor = MaterialTheme.colorScheme.onSecondary,
            onClick = { stepIndex += 1 },
          )
        } else {
          LargeActionButton(
            label = "Finish",
            spokenDescription = "Finish tutorial and return home",
            modifier = Modifier.weight(1f),
            containerColor = MaterialTheme.colorScheme.secondary,
            contentColor = MaterialTheme.colorScheme.onSecondary,
            onClick = {
              settingsStore.setTutorialCompleted(true)
              onDone()
            },
          )
        }
      }

      LargeSecondaryButton(
        label = "Back to Home",
        spokenDescription = "Close tutorial and go back to Home",
        onClick = onDone,
      )
    }
  }
}
