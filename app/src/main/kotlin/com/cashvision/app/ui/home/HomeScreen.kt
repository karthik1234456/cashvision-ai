package com.cashvision.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cashvision.app.R
import com.cashvision.app.ui.components.LargeActionButton
import com.cashvision.app.ui.components.LargeSecondaryButton
import com.cashvision.app.ui.theme.CashVisionTheme

/**
 * Simple, high-contrast home screen with large TalkBack-friendly buttons.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
  onOpenScan: () -> Unit,
  onOpenWallet: () -> Unit,
  onOpenPayment: () -> Unit,
  onOpenMrp: () -> Unit = {},
  onOpenHistory: () -> Unit = {},
  onLockNow: (() -> Unit)? = null,
  onOpenSettings: () -> Unit,
  onOpenTutorial: () -> Unit,
  walletSummary: String? = null,
  statusBanner: String? = null,
  modifier: Modifier = Modifier,
) {
  Scaffold(
    modifier = modifier.fillMaxSize(),
    topBar = {
      CenterAlignedTopAppBar(
        title = {
          Text(
            text = stringResource(R.string.app_name),
            fontSize = 24.sp,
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
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
          containerColor = MaterialTheme.colorScheme.secondaryContainer,
          contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
      ) {
        Column(modifier = Modifier.padding(16.dp)) {
          Text(
            text = "Offline Cash Assistant",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() },
          )
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = walletSummary ?: "Works offline. No internet permission.",
            fontSize = 16.sp,
          )
        }
      }

      if (statusBanner != null) {
        Card(
          modifier = Modifier.fillMaxWidth(),
          colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
          ),
        ) {
          Text(
            text = statusBanner,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(16.dp),
          )
        }
      }

      LargeActionButton(
        label = "Count Notes",
        spokenDescription = "Count Notes. Opens the camera scanner.",
        onClick = onOpenScan,
      )

      LargeActionButton(
        label = "My Wallet",
        spokenDescription = "My Wallet. Check saved notes and balance.",
        onClick = onOpenWallet,
        containerColor = MaterialTheme.colorScheme.secondary,
        contentColor = MaterialTheme.colorScheme.onSecondary,
      )

      LargeActionButton(
        label = "Pay & Check Change",
        spokenDescription = "Pay and Check Change. Enter bill amount and check change returned.",
        onClick = onOpenPayment,
        containerColor = MaterialTheme.colorScheme.tertiary,
        contentColor = MaterialTheme.colorScheme.onTertiary,
      )

      LargeSecondaryButton(
        label = "Read MRP & Check Price",
        spokenDescription = "Read printed MRP offline and warn if asked price is higher.",
        onClick = onOpenMrp,
      )

      LargeSecondaryButton(
        label = "Transaction History",
        spokenDescription = "View past payments, change checks, and wallet adjustments.",
        onClick = onOpenHistory,
      )

      if (onLockNow != null) {
        LargeSecondaryButton(
          label = "Lock App Now",
          spokenDescription = "Lock CashVision immediately with your privacy PIN.",
          onClick = onLockNow,
        )
      }

      LargeSecondaryButton(
        label = "Language & Settings",
        spokenDescription = "Language and Settings. Switch English or Kannada and manage audio or voice.",
        onClick = onOpenSettings,
      )

      LargeSecondaryButton(
        label = "Spoken Tutorial",
        spokenDescription = "Spoken Tutorial. Learn how to use CashVision step by step.",
        onClick = onOpenTutorial,
      )
    }
  }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun HomeScreenPreview() {
  CashVisionTheme {
    HomeScreen(
      onOpenScan = {},
      onOpenWallet = {},
      onOpenPayment = {},
      onOpenSettings = {},
      onOpenTutorial = {},
    )
  }
}
