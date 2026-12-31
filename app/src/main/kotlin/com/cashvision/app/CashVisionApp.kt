package com.cashvision.app

import android.app.Application
import com.cashvision.app.audio.CashVisionFeedback
import com.cashvision.app.audio.EarphoneMonitor
import com.cashvision.app.data.SettingsStore
import com.cashvision.app.data.WalletDatabase
import com.cashvision.app.data.WalletRepository

/**
 * Application entry point holding lightweight offline singletons (no cloud SDKs or DI framework needed).
 */
class CashVisionApp : Application() {
  val walletDatabase: WalletDatabase by lazy { WalletDatabase.getInstance(this) }
  val walletRepository: WalletRepository by lazy {
    WalletRepository(walletDatabase.walletDao(), walletDatabase.transactionDao())
  }
  val settingsStore: SettingsStore by lazy { SettingsStore(this) }
  val earphoneMonitor: EarphoneMonitor by lazy { EarphoneMonitor(this) }
  val feedback: CashVisionFeedback by lazy {
    CashVisionFeedback(
      context = this,
      earphoneModeEnabled = { settingsStore.settings.value.earphoneModeEnabled },
      isEarphoneConnected = { earphoneMonitor.isHeadsetConnected() },
    )
  }
}
