package com.cashvision.app.ui.history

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
import com.cashvision.app.audio.CashVisionFeedback
import com.cashvision.app.data.ChangeStatuses
import com.cashvision.app.data.SettingsStore
import com.cashvision.app.data.WalletRepository
import com.cashvision.app.domain.TransactionFormatter
import com.cashvision.app.ui.components.LargeActionButton
import com.cashvision.app.ui.components.LargeSecondaryButton
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local offline transaction history screen (Phase 13).
 * Clearing history never wipes the current saved wallet balance.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
  walletRepository: WalletRepository,
  settingsStore: SettingsStore,
  feedback: CashVisionFeedback,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val entries by walletRepository.observeTransactions().collectAsStateWithLifecycle(initialValue = emptyList())
  val settings by settingsStore.settings.collectAsStateWithLifecycle()
  val scope = rememberCoroutineScope()
  val summary = remember(entries) { TransactionFormatter.summarize(entries) }
  var confirmClear by remember { mutableStateOf(false) }
  var statusMessage by remember { mutableStateOf("") }
  val dateFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    topBar = {
      CenterAlignedTopAppBar(
        title = {
          Text(
            text = "Transaction History",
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
          Text(text = "Payments: ${summary.paymentCount} | Net spent: Rs ${summary.totalNetSpentRupees}", fontSize = 18.sp, fontWeight = FontWeight.Bold)
          Text(text = "Total records: ${summary.totalEntries} | Short-change alerts: ${summary.shortChangeCount}", fontSize = 15.sp)
          if (statusMessage.isNotEmpty()) {
            Text(text = statusMessage, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
          }
        }
      }

      if (entries.isNotEmpty()) {
        LargeActionButton(
          label = "Read Latest Transaction",
          spokenDescription = "Speak the most recent transaction",
          onClick = {
            val latest = entries.first()
            val spoken = TransactionFormatter.spokenSummary(latest)
            statusMessage = spoken
            feedback.playPhraseOrPlaceholder(settings.language, emptyList(), spoken, forceRepeat = true)
          },
        )
      } else {
        Card(modifier = Modifier.fillMaxWidth()) {
          Text(
            text = "No saved transactions yet. Confirmed payments and wallet edits will appear here automatically.",
            fontSize = 16.sp,
            modifier = Modifier.padding(16.dp),
          )
        }
      }

      entries.forEach { entry ->
        val isShort = entry.changeStatus == ChangeStatuses.SHORT
        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(
            containerColor = if (isShort) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.surface,
            contentColor = if (isShort) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onSurface,
          ),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = TransactionFormatter.titleFor(entry), fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(text = dateFmt.format(Date(entry.timestampMillis)), fontSize = 13.sp)
            Text(text = TransactionFormatter.detailsFor(entry), fontSize = 15.sp)
          }
        }
      }

      if (entries.isNotEmpty()) {
        if (!confirmClear) {
          LargeSecondaryButton(
            label = "Clear History",
            spokenDescription = "Clear transaction history without changing wallet balance",
            onClick = { confirmClear = true },
          )
        } else {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LargeActionButton(
              label = "Confirm Clear",
              spokenDescription = "Confirm clear all history entries",
              modifier = Modifier.weight(1f),
              containerColor = MaterialTheme.colorScheme.error,
              contentColor = MaterialTheme.colorScheme.onError,
              onClick = {
                confirmClear = false
                scope.launch { walletRepository.clearHistory() }
                statusMessage = "History cleared. Current wallet balance unchanged."
              },
            )
            LargeSecondaryButton(
              label = "Cancel",
              spokenDescription = "Cancel clearing history",
              modifier = Modifier.weight(1f),
              onClick = { confirmClear = false },
            )
          }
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
