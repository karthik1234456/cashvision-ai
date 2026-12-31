package com.cashvision.app.ui.lock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.mutableStateOf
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
import com.cashvision.app.data.PrivacyPinHasher
import com.cashvision.app.ui.components.LargeSecondaryButton
import kotlinx.coroutines.delay

/**
 * Offline 4-digit PIN lock screen (Phase 13 Privacy Lock).
 * Never speaks or shows actual PIN digits on screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyLockScreen(
  title: String = "CashVision Locked",
  subtitle: String = "Enter your 4-digit PIN to unlock.",
  onVerifyPin: (String) -> Boolean,
  onUnlocked: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var digits by remember { mutableStateOf("") }
  var message by remember { mutableStateOf(subtitle) }
  var wrongAttempts by remember { mutableIntStateOf(0) }
  var cooldownSeconds by remember { mutableIntStateOf(0) }

  LaunchedEffect(cooldownSeconds) {
    if (cooldownSeconds > 0) {
      delay(1000L)
      cooldownSeconds -= 1
      if (cooldownSeconds == 0) {
        message = subtitle
      }
    }
  }

  fun pressDigit(d: String) {
    if (cooldownSeconds > 0 || digits.length >= PrivacyPinHasher.PIN_LENGTH) return
    val next = digits + d
    digits = next
    message = "Entered ${next.length} of ${PrivacyPinHasher.PIN_LENGTH} digits."
    if (next.length == PrivacyPinHasher.PIN_LENGTH) {
      if (onVerifyPin(next)) {
        wrongAttempts = 0
        digits = ""
        onUnlocked()
      } else {
        digits = ""
        wrongAttempts += 1
        if (wrongAttempts >= 5) {
          cooldownSeconds = 5
          message = "Wrong PIN 5 times. Wait 5 seconds and try again."
        } else {
          message = "Wrong PIN. Try again."
        }
      }
    }
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    topBar = {
      CenterAlignedTopAppBar(
        title = {
          Text(
            text = title,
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
        .padding(20.dp),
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
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          val dots = "● ".repeat(digits.length) + "○ ".repeat(PrivacyPinHasher.PIN_LENGTH - digits.length)
          Text(text = dots.trim(), fontSize = 32.sp, fontWeight = FontWeight.Bold)
          Text(text = message, fontSize = 16.sp)
        }
      }

      listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9")).forEach { row ->
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          row.forEach { d ->
            LargeSecondaryButton(
              label = d,
              spokenDescription = "PIN digit $d",
              modifier = Modifier.weight(1f),
              enabled = cooldownSeconds == 0,
              onClick = { pressDigit(d) },
            )
          }
        }
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        LargeSecondaryButton(
          label = "Clear",
          spokenDescription = "Clear entered PIN digits",
          modifier = Modifier.weight(1f),
          enabled = cooldownSeconds == 0,
          onClick = {
            digits = ""
            message = "PIN cleared."
          },
        )
        LargeSecondaryButton(
          label = "0",
          spokenDescription = "PIN digit 0",
          modifier = Modifier.weight(1f),
          enabled = cooldownSeconds == 0,
          onClick = { pressDigit("0") },
        )
        LargeSecondaryButton(
          label = "Del",
          spokenDescription = "Delete last PIN digit",
          modifier = Modifier.weight(1f),
          enabled = cooldownSeconds == 0,
          onClick = {
            if (digits.isNotEmpty()) {
              digits = digits.dropLast(1)
              message = "Entered ${digits.length} of ${PrivacyPinHasher.PIN_LENGTH} digits."
            }
          },
        )
      }
    }
  }
}
