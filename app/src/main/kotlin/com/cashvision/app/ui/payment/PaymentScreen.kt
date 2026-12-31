package com.cashvision.app.ui.payment

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cashvision.app.VolumeKeyVoiceHook
import com.cashvision.app.audio.CashVisionFeedback
import com.cashvision.app.audio.HapticPattern
import com.cashvision.app.audio.NumberClipComposer
import com.cashvision.app.audio.VoiceCommand
import com.cashvision.app.audio.VoiceCommandManager
import com.cashvision.app.data.ChangeStatuses
import com.cashvision.app.data.SettingsStore
import com.cashvision.app.data.WalletRepository
import com.cashvision.app.data.WalletSnapshot
import com.cashvision.app.domain.ChangeCheckStatus
import com.cashvision.app.domain.ChangeDueResult
import com.cashvision.app.domain.PaymentCalculator
import com.cashvision.app.ui.components.LargeActionButton
import com.cashvision.app.ui.components.LargeSecondaryButton
import kotlinx.coroutines.launch

/**
 * Payment, bill confirmation, change check, and confirmed wallet update screen (PRD F5, F6, F7).
 * Supports strictly offline voice amount entry (reads back and ALWAYS asks to confirm — never auto-confirms).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentScreen(
  walletRepository: WalletRepository,
  settingsStore: SettingsStore,
  feedback: CashVisionFeedback,
  initialBillRupees: Int? = null,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val mainExecutor = remember { ContextCompat.getMainExecutor(context) }
  val scope = rememberCoroutineScope()
  val wallet by walletRepository.observeWallet().collectAsStateWithLifecycle(initialValue = WalletSnapshot())
  val settings by settingsStore.settings.collectAsStateWithLifecycle()

  var billDigits by remember {
    mutableStateOf(
      if (initialBillRupees != null && initialBillRupees in 1..99999) initialBillRupees.toString() else "",
    )
  }
  var confirmedBill by remember { mutableIntStateOf(0) }
  val paidNotes = remember { mutableStateListOf<Int>() }
  // Each entry is Pair(rupees, isCoin) so Undo removes the exact last note or coin.
  val changeEntries = remember { mutableStateListOf<Pair<Int, Boolean>>() }
  var completedMessage by remember { mutableStateOf<String?>(null) }
  var isSavingPayment by remember { mutableStateOf(false) }
  var lastPaymentAnnouncement by remember { mutableStateOf("") }
  var voiceStatus by remember {
    mutableStateOf(
      if (initialBillRupees != null && initialBillRupees in 1..99999) {
        "Heard rupees $initialBillRupees. Tap Confirm Bill to continue, or edit."
      } else {
        ""
      },
    )
  }

  // Read back a voice-supplied bill amount and ALWAYS ask user to confirm.
  LaunchedEffect(initialBillRupees) {
    if (initialBillRupees != null && initialBillRupees in 1..99999) {
      val prompt = "Heard rupees $initialBillRupees. Please tap Confirm Bill rupees $initialBillRupees, or edit the amount."
      voiceStatus = prompt
      feedback.playPhraseOrPlaceholder(settings.language, emptyList(), prompt, forceRepeat = true)
    }
  }

  val voiceManager = remember {
    VoiceCommandManager(
      context = context,
      allowBareAmount = true,
      onCommand = { cmd, heard ->
        mainExecutor.execute {
          when (cmd) {
            is VoiceCommand.PayAmount -> {
              // Never auto-confirm: fill billDigits, read back, and wait for explicit Confirm Bill tap.
              confirmedBill = 0
              completedMessage = null
              paidNotes.clear()
              changeEntries.clear()
              lastPaymentAnnouncement = ""
              billDigits = cmd.amountRupees.toString()
              val prompt = "Heard \"$heard\". Bill set to rupees ${cmd.amountRupees}. Tap Confirm Bill to confirm, or edit."
              voiceStatus = prompt
              feedback.vibrate(HapticPattern.NOTE_COUNTED, settings.vibrationEnabled)
              feedback.playPhraseOrPlaceholder(settings.language, emptyList(), prompt, forceRepeat = true)
            }
            VoiceCommand.Undo -> {
              if (confirmedBill > 0 && changeEntries.isNotEmpty()) {
                val (removed, _) = changeEntries.removeAt(changeEntries.lastIndex)
                val newReceived = changeEntries.sumOf { it.first }
                val spoken = PaymentCalculator.describeChangeUndo(confirmedBill, paidNotes.sum(), removed, newReceived)
                lastPaymentAnnouncement = spoken
                voiceStatus = spoken
                feedback.vibrate(HapticPattern.READY_FOR_NEXT, settings.vibrationEnabled)
                feedback.playPhraseOrPlaceholder(settings.language, emptyList(), spoken, forceRepeat = true)
              } else if (confirmedBill > 0 && paidNotes.isNotEmpty()) {
                val removed = paidNotes.removeAt(paidNotes.lastIndex)
                val newPaid = paidNotes.sum()
                val spoken = PaymentCalculator.describePaidUndo(confirmedBill, removed, newPaid)
                lastPaymentAnnouncement = spoken
                voiceStatus = spoken
                feedback.vibrate(HapticPattern.READY_FOR_NEXT, settings.vibrationEnabled)
                feedback.playPhraseOrPlaceholder(settings.language, emptyList(), spoken, forceRepeat = true)
              } else {
                voiceStatus = "Nothing to undo."
                feedback.playPhraseOrPlaceholder(settings.language, emptyList(), voiceStatus, forceRepeat = true)
              }
            }
            VoiceCommand.Repeat -> {
              val spoken = when {
                confirmedBill == 0 -> "Current bill is rupees ${billDigits.toIntOrNull() ?: 0}. Tap Confirm Bill to continue."
                paidNotes.sum() < confirmedBill ->
                  "Bill rupees $confirmedBill. Paid total rupees ${paidNotes.sum()}. Still need rupees ${confirmedBill - paidNotes.sum()}."
                else -> {
                  val due = PaymentCalculator.calculateChangeDue(confirmedBill, paidNotes.sum())
                  val check = PaymentCalculator.checkChange(confirmedBill, paidNotes.sum(), changeEntries.sumOf { it.first })
                  "Bill rupees $confirmedBill. Paid rupees ${paidNotes.sum()}. ${PaymentCalculator.describeChangeDue(due)} ${PaymentCalculator.describeChangeCheck(check)}"
                }
              }
              lastPaymentAnnouncement = spoken
              voiceStatus = spoken
              feedback.playPhraseOrPlaceholder(settings.language, emptyList(), spoken, forceRepeat = true)
            }
            VoiceCommand.Reset -> {
              billDigits = ""
              confirmedBill = 0
              paidNotes.clear()
              changeEntries.clear()
              lastPaymentAnnouncement = ""
              voiceStatus = "Heard \"$heard\". Payment cleared."
              feedback.playPhraseOrPlaceholder(settings.language, emptyList(), voiceStatus, forceRepeat = true)
            }
            else -> {
              val prompt = "Heard \"$heard\". Say a bill amount like \"Pay 50 rupees\", or use the number buttons."
              voiceStatus = prompt
              feedback.playPhraseOrPlaceholder(settings.language, emptyList(), prompt, forceRepeat = true)
            }
          }
        }
      },
      onStatus = { status ->
        mainExecutor.execute {
          voiceStatus = status
        }
      },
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
      voiceStatus = "Microphone denied. Please use the large number buttons."
    }
  }

  fun triggerVoiceCommand() {
    feedback.stopAll()
    if (!voiceManager.isOnDeviceAvailable()) {
      feedback.setMutedForVoice(false)
      val reason = voiceManager.unavailableReason(settings.language)
      voiceStatus = reason
      lastPaymentAnnouncement = reason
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

  DisposableEffect(Unit) {
    VolumeKeyVoiceHook.onTrigger = { triggerVoiceCommand() }
    onDispose {
      VolumeKeyVoiceHook.onTrigger = null
      feedback.setMutedForVoice(false)
      voiceManager.close()
    }
  }

  val billAmount = billDigits.toIntOrNull() ?: 0
  val paidTotal = paidNotes.sum()
  val changeReceivedTotal = changeEntries.sumOf { it.first }

  val changeDueResult = if (confirmedBill > 0) {
    PaymentCalculator.calculateChangeDue(confirmedBill, paidTotal)
  } else {
    null
  }
  val changeCheck = if (confirmedBill > 0 && paidTotal >= confirmedBill) {
    PaymentCalculator.checkChange(confirmedBill, paidTotal, changeReceivedTotal)
  } else {
    null
  }
  val walletPreview = if (confirmedBill > 0) {
    PaymentCalculator.previewWalletUpdate(wallet.balanceRupees, paidTotal, changeReceivedTotal)
  } else {
    null
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    topBar = {
      CenterAlignedTopAppBar(
        title = {
          Text(
            text = "Pay & Check Change",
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
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
          containerColor = MaterialTheme.colorScheme.secondaryContainer,
          contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
      ) {
        Text(
          text = "Current wallet: Rs ${wallet.balanceRupees}",
          fontSize = 20.sp,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.padding(14.dp),
        )
      }

      if (completedMessage != null) {
        Card(
          modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
          colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondary,
            contentColor = MaterialTheme.colorScheme.onSecondary,
          ),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = completedMessage!!, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            LargeSecondaryButton(
              label = "Start Another Payment",
              spokenDescription = "Start another payment",
              onClick = {
                billDigits = ""
                confirmedBill = 0
                paidNotes.clear()
                changeEntries.clear()
                lastPaymentAnnouncement = ""
                isSavingPayment = false
                completedMessage = null
              },
            )
          }
        }
      }

      // STEP 1: Enter and confirm bill amount
      if (confirmedBill == 0 && completedMessage == null) {
        Text(
          text = "Step 1: Enter Bill Amount",
          fontSize = 19.sp,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.semantics { heading() },
        )
        Card(
          modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = "Bill: Rs $billAmount",
              fontSize = 32.sp,
              fontWeight = FontWeight.Bold,
            )
            if (voiceStatus.isNotEmpty()) {
              Text(
                text = voiceStatus,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
              )
            }
          }
        }
        LargeSecondaryButton(
          label = "Voice (or Vol btn)",
          spokenDescription = "Stop speech and start offline voice command to speak a bill amount. You will still confirm before saving.",
          onClick = { triggerVoiceCommand() },
        )
        // Quick step buttons
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf(10, 50, 100).forEach { add ->
            LargeSecondaryButton(
              label = "+$add",
              spokenDescription = "Add $add rupees to bill",
              modifier = Modifier.weight(1f),
              onClick = {
                billDigits = (billAmount + add).coerceAtMost(99999).toString()
              },
            )
          }
        }
        // Giant number keypad
        listOf(
          listOf("1", "2", "3"),
          listOf("4", "5", "6"),
          listOf("7", "8", "9"),
        ).forEach { row ->
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { d ->
              LargeSecondaryButton(
                label = d,
                spokenDescription = "Digit $d",
                modifier = Modifier.weight(1f),
                onClick = {
                  if (billDigits.length < 5) billDigits += d
                },
              )
            }
          }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          LargeSecondaryButton(
            label = "Clear",
            spokenDescription = "Clear bill amount",
            modifier = Modifier.weight(1f),
            onClick = {
              billDigits = ""
              voiceStatus = ""
            },
          )
          LargeSecondaryButton(
            label = "0",
            spokenDescription = "Digit 0",
            modifier = Modifier.weight(1f),
            onClick = { if (billDigits.isNotEmpty() && billDigits.length < 5) billDigits += "0" },
          )
          LargeSecondaryButton(
            label = "Del",
            spokenDescription = "Delete last digit of bill",
            modifier = Modifier.weight(1f),
            onClick = { if (billDigits.isNotEmpty()) billDigits = billDigits.dropLast(1) },
          )
        }
        LargeActionButton(
          label = "Confirm Bill: Rs $billAmount",
          spokenDescription = "Confirm bill amount rupees $billAmount",
          enabled = billAmount > 0,
          onClick = {
            confirmedBill = billAmount
            lastPaymentAnnouncement = "Bill confirmed, rupees $billAmount. Paid total rupees 0. Still need rupees $billAmount."
            val lang = settings.language
            feedback.vibrate(HapticPattern.NOTE_COUNTED, settings.vibrationEnabled)
            feedback.playPhraseOrPlaceholder(
              lang,
              emptyList(),
              lastPaymentAnnouncement,
              forceRepeat = true,
            )
          },
        )
      }

      // STEP 2 & 3: Notes paid + change received check
      if (confirmedBill > 0 && completedMessage == null) {
        Card(modifier = Modifier.fillMaxWidth()) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = "Confirmed bill: Rs $confirmedBill", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(text = "You paid: Rs $paidTotal", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            if (lastPaymentAnnouncement.isNotEmpty()) {
              Text(
                text = lastPaymentAnnouncement,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
              )
            } else if (changeDueResult != null) {
              Text(
                text = PaymentCalculator.describeChangeDue(changeDueResult),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
              )
            }
          }
        }

        Text(
          text = "Step 2: Notes You Paid",
          fontSize = 18.sp,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.semantics { heading() },
        )
        NoteButtonsGrid(
          prefix = "paid",
          onAddNote = { value ->
            paidNotes.add(value)
            val newPaid = paidNotes.sum()
            val lang = settings.language
            val due = PaymentCalculator.calculateChangeDue(confirmedBill, newPaid)
            val spoken = PaymentCalculator.describePaidProgress(confirmedBill, value, newPaid)
            lastPaymentAnnouncement = spoken
            val clips = if (due is ChangeDueResult.Due && due.changeDueRupees > 0) {
              listOf("${lang.code}_change_due") + NumberClipComposer.amountClipNames(lang, due.changeDueRupees)
            } else emptyList()
            feedback.vibrate(
              if (due is ChangeDueResult.Due) HapticPattern.EXACT_OR_SAVED else HapticPattern.NOTE_COUNTED,
              settings.vibrationEnabled,
            )
            feedback.playPhraseOrPlaceholder(
              lang,
              clips,
              spoken,
              forceRepeat = true,
            )
          },
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          LargeSecondaryButton(
            label = "Undo Paid",
            spokenDescription = "Undo last paid note",
            modifier = Modifier.weight(1f),
            enabled = paidNotes.isNotEmpty(),
            onClick = {
              if (paidNotes.isNotEmpty()) {
                val removed = paidNotes.removeAt(paidNotes.lastIndex)
                val newPaid = paidNotes.sum()
                val spoken = PaymentCalculator.describePaidUndo(confirmedBill, removed, newPaid)
                lastPaymentAnnouncement = spoken
                feedback.vibrate(HapticPattern.READY_FOR_NEXT, settings.vibrationEnabled)
                feedback.playPhraseOrPlaceholder(settings.language, emptyList(), spoken, forceRepeat = true)
              }
            },
          )
          LargeSecondaryButton(
            label = "Voice (Vol)",
            spokenDescription = "Stop speech and start offline voice command to say Undo, Repeat, or Reset",
            modifier = Modifier.weight(1f),
            onClick = { triggerVoiceCommand() },
          )
          LargeSecondaryButton(
            label = "Edit Bill",
            spokenDescription = "Go back to edit bill amount",
            modifier = Modifier.weight(1f),
            onClick = {
              confirmedBill = 0
              paidNotes.clear()
              changeEntries.clear()
              lastPaymentAnnouncement = ""
            },
          )
        }

        if (changeDueResult is ChangeDueResult.Due && changeDueResult.changeDueRupees > 0) {
          Text(
            text = "Step 3: Change You Received",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() },
          )
          fun recordChangeEntry(amount: Int, isCoin: Boolean) {
            changeEntries.add(amount to isCoin)
            val newReceived = changeEntries.sumOf { it.first }
            val lang = settings.language
            val check = PaymentCalculator.checkChange(confirmedBill, paidTotal, newReceived)
            val spoken = PaymentCalculator.describeChangeProgress(confirmedBill, paidTotal, amount, isCoin, newReceived)
            lastPaymentAnnouncement = spoken
            val pattern = when (check) {
              is ChangeCheckStatus.Exact -> HapticPattern.EXACT_OR_SAVED
              is ChangeCheckStatus.Short, is ChangeCheckStatus.UnderpaidBill -> HapticPattern.WARNING_OR_SCAN_AGAIN
              is ChangeCheckStatus.Extra -> HapticPattern.READY_FOR_NEXT
            }
            val clips = when (check) {
              is ChangeCheckStatus.Exact -> listOf("${lang.code}_change_correct") +
                if (check.coinPartRupees > 0) listOf("${lang.code}_check_coins") else emptyList()
              is ChangeCheckStatus.Short -> listOf("${lang.code}_change_short") +
                NumberClipComposer.amountClipNames(lang, check.shortByRupees) +
                if (check.coinPartRupees > 0) listOf("${lang.code}_check_coins") else emptyList()
              is ChangeCheckStatus.Extra -> listOf("${lang.code}_change_extra") +
                NumberClipComposer.amountClipNames(lang, check.extraByRupees) +
                if (check.coinPartRupees > 0) listOf("${lang.code}_check_coins") else emptyList()
              is ChangeCheckStatus.UnderpaidBill -> emptyList()
            }
            feedback.vibrate(pattern, settings.vibrationEnabled)
            feedback.playPhraseOrPlaceholder(lang, clips, spoken, forceRepeat = true)
          }

          NoteButtonsGrid(
            prefix = "change received",
            onAddNote = { value -> recordChangeEntry(value, isCoin = false) },
          )
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LargeSecondaryButton(
              label = "+Rs 1 coin",
              spokenDescription = "Add 1 rupee coin checked separately",
              modifier = Modifier.weight(1f),
              onClick = { recordChangeEntry(1, isCoin = true) },
            )
            LargeSecondaryButton(
              label = "+Rs 5 coin",
              spokenDescription = "Add 5 rupee coin checked separately",
              modifier = Modifier.weight(1f),
              onClick = { recordChangeEntry(5, isCoin = true) },
            )
            LargeSecondaryButton(
              label = "Undo",
              spokenDescription = "Undo last change received note or coin",
              modifier = Modifier.weight(1f),
              enabled = changeEntries.isNotEmpty(),
              onClick = {
                if (changeEntries.isNotEmpty()) {
                  val (removed, _) = changeEntries.removeAt(changeEntries.lastIndex)
                  val newReceived = changeEntries.sumOf { it.first }
                  val spoken = PaymentCalculator.describeChangeUndo(confirmedBill, paidTotal, removed, newReceived)
                  lastPaymentAnnouncement = spoken
                  feedback.vibrate(HapticPattern.READY_FOR_NEXT, settings.vibrationEnabled)
                  feedback.playPhraseOrPlaceholder(settings.language, emptyList(), spoken, forceRepeat = true)
                }
              },
            )
          }
        }

        if (changeCheck != null) {
          val isProblem = changeCheck is ChangeCheckStatus.Short || changeCheck is ChangeCheckStatus.UnderpaidBill
          Card(
            modifier = Modifier
              .fillMaxWidth()
              .semantics { liveRegion = LiveRegionMode.Polite },
            colors = CardDefaults.cardColors(
              containerColor = if (isProblem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondaryContainer,
              contentColor = if (isProblem) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onSecondaryContainer,
            ),
          ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text(
                text = "Change received: Rs $changeReceivedTotal",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
              )
              Text(
                text = PaymentCalculator.describeChangeCheck(changeCheck),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
              )
            }
          }
        }

        if (walletPreview != null && paidTotal >= confirmedBill) {
          Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
              containerColor = if (walletPreview.goesNegative) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.surface,
              contentColor = if (walletPreview.goesNegative) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onSurface,
            ),
          ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text(
                text = "Wallet preview: Rs ${walletPreview.oldBalanceRupees} - Rs ${walletPreview.paidRupees} + Rs ${walletPreview.actualChangeReceivedRupees} = Rs ${walletPreview.newBalanceRupees}",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
              )
              if (walletPreview.goesNegative) {
                Text(
                  text = "Warning: this payment makes your wallet go below Rs 0. Only confirm if you used extra cash.",
                  fontSize = 14.sp,
                )
              }
            }
          }

          LargeActionButton(
            label = "Confirm & Update Wallet",
            spokenDescription = "Confirm received change and update wallet balance to rupees ${walletPreview.newBalanceRupees}",
            enabled = !isSavingPayment,
            containerColor = MaterialTheme.colorScheme.secondary,
            contentColor = MaterialTheme.colorScheme.onSecondary,
            onClick = {
              if (isSavingPayment) return@LargeActionButton
              isSavingPayment = true
              val oldBal = walletPreview.oldBalanceRupees
              val newBal = walletPreview.newBalanceRupees
              val dueAmount = (changeDueResult as? ChangeDueResult.Due)?.changeDueRupees ?: 0
              val statusCode = when (changeCheck) {
                is ChangeCheckStatus.Exact -> ChangeStatuses.EXACT
                is ChangeCheckStatus.Short -> ChangeStatuses.SHORT
                is ChangeCheckStatus.Extra -> ChangeStatuses.EXTRA
                else -> ChangeStatuses.NONE
              }
              val summary = if (changeCheck != null) PaymentCalculator.describeChangeCheck(changeCheck) else ""
              scope.launch {
                walletRepository.recordPayment(
                  billRupees = confirmedBill,
                  paidRupees = paidTotal,
                  changeDueRupees = dueAmount,
                  changeReceivedRupees = changeReceivedTotal,
                  changeStatus = statusCode,
                  balanceBeforeRupees = oldBal,
                  balanceAfterRupees = newBal,
                )
              }
              completedMessage = "Saved! $summary New wallet balance: Rs $newBal."
              val lang = settings.language
              feedback.vibrate(HapticPattern.EXACT_OR_SAVED, settings.vibrationEnabled)
              feedback.playPhraseOrPlaceholder(
                lang,
                listOf("${lang.code}_payment_saved") + NumberClipComposer.amountClipNames(lang, newBal),
                "Payment saved. New wallet balance rupees $newBal.",
                forceRepeat = true,
              )
            },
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

@Composable
private fun NoteButtonsGrid(
  prefix: String,
  onAddNote: (Int) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      listOf(10, 20, 50).forEach { value ->
        LargeSecondaryButton(
          label = "+$value",
          spokenDescription = "Add $value rupee note to $prefix",
          modifier = Modifier.weight(1f),
          onClick = { onAddNote(value) },
        )
      }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      listOf(100, 200, 500).forEach { value ->
        LargeSecondaryButton(
          label = "+$value",
          spokenDescription = "Add $value rupee note to $prefix",
          modifier = Modifier.weight(1f),
          onClick = { onAddNote(value) },
        )
      }
    }
  }
}
