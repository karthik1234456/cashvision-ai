package com.cashvision.app.safety

import org.junit.Assert.assertEquals
import org.junit.Test

class BatteryAlertPolicyTest {

  @Test
  fun warnsOnceAt30AndOnceAt15AndResetsWhenChargedAbove35() {
    val policy = BatteryAlertPolicy()
    assertEquals(BatteryAlert.NONE, policy.evaluate(50, isCharging = false))
    assertEquals(BatteryAlert.WARN_30, policy.evaluate(30, isCharging = false))
    assertEquals(BatteryAlert.NONE, policy.evaluate(29, isCharging = false))
    assertEquals(BatteryAlert.NONE, policy.evaluate(20, isCharging = false))
    assertEquals(BatteryAlert.WARN_15, policy.evaluate(15, isCharging = false))
    assertEquals(BatteryAlert.NONE, policy.evaluate(10, isCharging = false))

    // Charging does not trigger alert while plugged in.
    assertEquals(BatteryAlert.NONE, policy.evaluate(40, isCharging = true))
    // Dropping back down after charging above 35% alerts again.
    assertEquals(BatteryAlert.WARN_30, policy.evaluate(28, isCharging = false))
  }

  @Test
  fun jumpingStraightTo15WarnsOnly15() {
    val policy = BatteryAlertPolicy()
    assertEquals(BatteryAlert.WARN_15, policy.evaluate(14, isCharging = false))
    assertEquals(BatteryAlert.NONE, policy.evaluate(20, isCharging = false))
  }
}
