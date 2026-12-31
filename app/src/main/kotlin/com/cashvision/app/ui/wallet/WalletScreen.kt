package com.cashvision.app.ui.wallet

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
import androidx.compose.runtime.rememberCoroutineScope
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
import com.cashvision.app.data.WalletRepository
import com.cashvision.app.data.WalletSnapshot
import com.cashvision.app.ui.components.LargeActionButton
import com.cashvision.app.ui.components.LargeSecondaryButton
import kotlinx.coroutines.launch

/**
 * Offline wallet memory screen ("I'm going out", PRD F4).
 * Saved immediately in Room SQLite after every scan, edit, or payment.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletScreen(
  walletRepository: WalletRepository,
  onOpenScan: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val wallet by walletRepository.observeWallet().collectAsStateWithLifecycle(initialValue = WalletSnapshot())
  val scope = rememberCoroutineScope()
  var confirmReset by remember { mutableStateOf(false) }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    topBar = {
      CenterAlignedTopAppBar(
        title = {
          Text(
            text = "My Wallet",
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
          containerColor = if (wallet.balanceRupees < 0) {
            MaterialTheme.colorScheme.error
          } else {
            MaterialTheme.colorScheme.secondaryContainer
          },
          contentColor = if (wallet.balanceRupees < 0) {
            MaterialTheme.colorScheme.onError
          } else {
            MaterialTheme.colorScheme.onSecondaryContainer
          },
        ),
      ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(text = "Saved Balance (survives restart)", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
          Text(
            text = "Rs ${wallet.balanceRupees}",
            fontSize = 36.sp,
            fontWeight = FontWeight.Bold,
          )
          if (wallet.balanceRupees < 0) {
            Text(
              text = "Warning: wallet balance is below zero. Add notes or reset if needed.",
              fontSize = 15.sp,
              fontWeight = FontWeight.Bold,
            )
          }
          if (wallet.countsByDenomination.isNotEmpty()) {
            val breakdown = wallet.countsByDenomination.entries.joinToString(", ") { (v, c) -> "Rs $v x $c" }
            Text(text = "Last counted notes: $breakdown", fontSize = 15.sp)
          } else {
            Text(text = "Scan notes to build your wallet before going out.", fontSize = 15.sp)
          }
        }
      }

      LargeActionButton(
        label = "Count Notes Into Wallet",
        spokenDescription = "Count notes into wallet using camera",
        onClick = onOpenScan,
      )

      Text(
        text = "Manual quick adjust (if you skipped scanning):",
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.semantics { heading() },
      )
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        LargeSecondaryButton(
          label = "+10",
          spokenDescription = "Add 10 rupees manually to wallet",
          modifier = Modifier.weight(1f),
          onClick = { scope.launch { walletRepository.adjustManualBalance(10) } },
        )
        LargeSecondaryButton(
          label = "+50",
          spokenDescription = "Add 50 rupees manually to wallet",
          modifier = Modifier.weight(1f),
          onClick = { scope.launch { walletRepository.adjustManualBalance(50) } },
        )
        LargeSecondaryButton(
          label = "+100",
          spokenDescription = "Add 100 rupees manually to wallet",
          modifier = Modifier.weight(1f),
          onClick = { scope.launch { walletRepository.adjustManualBalance(100) } },
        )
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        LargeSecondaryButton(
          label = "+500",
          spokenDescription = "Add 500 rupees manually to wallet",
          modifier = Modifier.weight(1f),
          onClick = { scope.launch { walletRepository.adjustManualBalance(500) } },
        )
        LargeSecondaryButton(
          label = "-10",
          spokenDescription = "Subtract 10 rupees manually from wallet",
          modifier = Modifier.weight(1f),
          onClick = { scope.launch { walletRepository.adjustManualBalance(-10) } },
        )
        LargeSecondaryButton(
          label = "-50",
          spokenDescription = "Subtract 50 rupees manually from wallet",
          modifier = Modifier.weight(1f),
          onClick = { scope.launch { walletRepository.adjustManualBalance(-50) } },
        )
      }

      if (!confirmReset) {
        LargeSecondaryButton(
          label = "Reset Wallet to Rs 0",
          spokenDescription = "Reset wallet balance to zero",
          onClick = { confirmReset = true },
        )
      } else {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          LargeActionButton(
            label = "Confirm Reset",
            spokenDescription = "Confirm reset wallet balance to zero",
            modifier = Modifier.weight(1f),
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
            onClick = {
              confirmReset = false
              scope.launch { walletRepository.resetWallet() }
            },
          )
          LargeSecondaryButton(
            label = "Cancel",
            spokenDescription = "Cancel wallet reset",
            modifier = Modifier.weight(1f),
            onClick = { confirmReset = false },
          )
        }
      }

      LargeSecondaryButton(
        label = "Back to Home",
        spokenDescription = "Back to Home screen",
        onClick = onBack,
      )
    }
  }
}
