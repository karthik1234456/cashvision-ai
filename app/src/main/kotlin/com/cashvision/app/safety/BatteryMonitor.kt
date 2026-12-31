package com.cashvision.app.safety

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import java.io.Closeable

enum class BatteryAlert {
  NONE,
  WARN_30,
  WARN_15,
}

/**
 * Pure Kotlin policy for PRD F9: spoken warnings at 30% and 15%, without nagging repeatedly.
 */
class BatteryAlertPolicy {
  private var warned30 = false
  private var warned15 = false

  fun evaluate(percent: Int, isCharging: Boolean): BatteryAlert {
    if (percent !in 0..100) return BatteryAlert.NONE
    if (percent > 35) {
      warned30 = false
      warned15 = false
      return BatteryAlert.NONE
    }
    if (isCharging) {
      return BatteryAlert.NONE
    }
    if (percent <= 15 && !warned15) {
      warned15 = true
      warned30 = true // don't also speak 30% right after 15%
      return BatteryAlert.WARN_15
    }
    if (percent <= 30 && !warned30) {
      warned30 = true
      return BatteryAlert.WARN_30
    }
    return BatteryAlert.NONE
  }
}

/**
 * Listens for Android ACTION_BATTERY_CHANGED updates (requires no permissions).
 */
class BatteryMonitor(
  context: Context,
  private val onAlert: (alert: BatteryAlert, percent: Int) -> Unit,
) : Closeable {
  private val appContext = context.applicationContext
  private val policy = BatteryAlertPolicy()
  private var registered = false

  private val receiver = object : BroadcastReceiver() {
    override fun onReceive(ctx: Context?, intent: Intent?) {
      if (intent == null) return
      val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
      val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
      if (level < 0 || scale <= 0) return
      val percent = (level * 100) / scale
      val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
      val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL
      val alert = policy.evaluate(percent, isCharging)
      if (alert != BatteryAlert.NONE) {
        onAlert(alert, percent)
      }
    }
  }

  fun start() {
    if (registered) return
    val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
    appContext.registerReceiver(receiver, filter)
    registered = true
  }

  override fun close() {
    if (!registered) return
    runCatching { appContext.unregisterReceiver(receiver) }
    registered = false
  }
}
