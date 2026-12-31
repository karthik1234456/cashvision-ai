package com.cashvision.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.cashvision.app.audio.HapticPattern
import com.cashvision.app.data.WalletSnapshot
import com.cashvision.app.safety.BatteryAlert
import com.cashvision.app.safety.BatteryMonitor
import com.cashvision.app.ui.components.LargeActionButton
import com.cashvision.app.ui.history.HistoryScreen
import com.cashvision.app.ui.home.HomeScreen
import com.cashvision.app.ui.lock.PrivacyLockScreen
import com.cashvision.app.ui.mrp.MrpScreen
import com.cashvision.app.ui.payment.PaymentScreen
import com.cashvision.app.ui.scan.ScanScreen
import com.cashvision.app.ui.settings.SettingsScreen
import com.cashvision.app.ui.tutorial.TutorialScreen
import com.cashvision.app.ui.wallet.WalletScreen

@Composable
fun MainNavigation() {
  val context = LocalContext.current
  val app = remember(context) { context.applicationContext as CashVisionApp }
  val walletRepository = app.walletRepository
  val settingsStore = app.settingsStore
  val feedback = app.feedback
  val wallet by walletRepository.observeWallet().collectAsStateWithLifecycle(initialValue = WalletSnapshot())
  val settings by settingsStore.settings.collectAsStateWithLifecycle()
  var batteryBanner by remember { mutableStateOf<String?>(null) }
  var isUnlocked by remember { mutableStateOf(!settingsStore.settings.value.privacyLockEnabled) }

  // Phase 13 Privacy Lock gate: locks app at startup whenever a PIN is enabled.
  if (settings.privacyLockEnabled && !isUnlocked) {
    PrivacyLockScreen(
      onVerifyPin = { pin -> settingsStore.verifyPrivacyPin(pin) },
      onUnlocked = { isUnlocked = true },
    )
    return
  }

  // Phase 9 (PRD F9): Spoken battery warnings at 30% and 15% across the entire app.
  DisposableEffect(Unit) {
    val monitor = BatteryMonitor(context) { alert, percent ->
      val currentSettings = settingsStore.settings.value
      val lang = currentSettings.language
      val pfx = lang.code
      when (alert) {
        BatteryAlert.WARN_30 -> {
          batteryBanner = "Battery is at $percent%. Please charge soon."
          feedback.vibrate(HapticPattern.BATTERY_ALERT, currentSettings.vibrationEnabled)
          feedback.playPhraseOrPlaceholder(lang, listOf("${pfx}_battery_30"), batteryBanner!!, forceRepeat = true)
        }
        BatteryAlert.WARN_15 -> {
          batteryBanner = "Low battery: $percent%. Please charge now."
          feedback.vibrate(HapticPattern.BATTERY_ALERT, currentSettings.vibrationEnabled)
          feedback.playPhraseOrPlaceholder(lang, listOf("${pfx}_battery_15"), batteryBanner!!, forceRepeat = true)
        }
        BatteryAlert.NONE -> Unit
      }
    }
    monitor.start()
    onDispose { monitor.close() }
  }

  val backStack = rememberNavBackStack(Home)

  NavDisplay(
    backStack = backStack,
    onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
    entryProvider =
      entryProvider {
        entry<Home> {
          HomeScreen(
            onOpenScan = { backStack.add(Scan) },
            onOpenWallet = { backStack.add(Wallet) },
            onOpenPayment = { backStack.add(Payment()) },
            onOpenMrp = { backStack.add(Mrp) },
            onOpenHistory = { backStack.add(History) },
            onLockNow = if (settings.privacyLockEnabled) { { isUnlocked = false } } else null,
            onOpenSettings = { backStack.add(Settings) },
            onOpenTutorial = { backStack.add(Tutorial) },
            walletSummary = "Saved wallet: Rs ${wallet.balanceRupees} | Language: ${settings.language.displayName}. Offline." +
              if (settings.earphoneModeEnabled) " Earphone mode ON." else "",
            statusBanner = batteryBanner,
          )
        }
        entry<Scan> {
          ScanScreen(
            walletRepository = walletRepository,
            settingsStore = settingsStore,
            feedback = feedback,
            onOpenPaymentWithAmount = { amount -> backStack.add(Payment(initialBillRupees = amount)) },
            onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
          )
        }
        entry<Wallet> {
          WalletScreen(
            walletRepository = walletRepository,
            onOpenScan = { backStack.add(Scan) },
            onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
          )
        }
        entry<Payment> { key ->
          PaymentScreen(
            walletRepository = walletRepository,
            settingsStore = settingsStore,
            feedback = feedback,
            initialBillRupees = key.initialBillRupees,
            onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
          )
        }
        entry<Settings> {
          SettingsScreen(
            settingsStore = settingsStore,
            feedback = feedback,
            onOpenTutorial = { backStack.add(Tutorial) },
            onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
          )
        }
        entry<Mrp> {
          MrpScreen(
            settingsStore = settingsStore,
            feedback = feedback,
            onOpenPaymentWithAmount = { amount -> backStack.add(Payment(initialBillRupees = amount)) },
            onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
          )
        }
        entry<History> {
          HistoryScreen(
            walletRepository = walletRepository,
            settingsStore = settingsStore,
            feedback = feedback,
            onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
          )
        }
        entry<Tutorial> {
          TutorialScreen(
            settingsStore = settingsStore,
            feedback = feedback,
            onDone = { if (backStack.size > 1) backStack.removeLastOrNull() },
          )
        }
      },
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaceholderScreen(
  title: String,
  message: String,
  onBack: () -> Unit,
) {
  Scaffold(
    topBar = {
      CenterAlignedTopAppBar(
        title = {
          Text(
            text = title,
            modifier = Modifier.semantics { heading() },
          )
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.primaryContainer,
          titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
      )
    }
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .padding(20.dp),
      verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
      Text(
        text = message,
        style = MaterialTheme.typography.titleMedium,
      )
      LargeActionButton(
        label = "Back to Home",
        spokenDescription = "Back to Home screen",
        onClick = onBack,
      )
    }
  }
}
