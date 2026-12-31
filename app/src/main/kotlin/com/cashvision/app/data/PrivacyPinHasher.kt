package com.cashvision.app.data

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Pure Kotlin offline PIN hasher using random salt + SHA-256 + constant-time comparison.
 * Never stores raw 4-digit PINs in SharedPreferences.
 */
object PrivacyPinHasher {
  const val PIN_LENGTH = 4

  fun isValidPinFormat(pin: String): Boolean =
    pin.length == PIN_LENGTH && pin.all { it.isDigit() }

  fun generateSaltHex(bytes: Int = 16): String {
    val buf = ByteArray(bytes)
    SecureRandom().nextBytes(buf)
    return buf.toHex()
  }

  fun hashPinHex(pin: String, saltHex: String): String {
    require(isValidPinFormat(pin)) { "PIN must be $PIN_LENGTH digits" }
    require(saltHex.isNotEmpty()) { "Salt must not be empty" }
    val digest = MessageDigest.getInstance("SHA-256")
    digest.update(saltHex.toByteArray(Charsets.UTF_8))
    digest.update(pin.toByteArray(Charsets.UTF_8))
    return digest.digest().toHex()
  }

  fun verifyPin(pin: String, saltHex: String, expectedHashHex: String): Boolean {
    if (!isValidPinFormat(pin) || saltHex.isEmpty() || expectedHashHex.isEmpty()) return false
    val actual = hashPinHex(pin, saltHex).toByteArray(Charsets.UTF_8)
    val expected = expectedHashHex.toByteArray(Charsets.UTF_8)
    return MessageDigest.isEqual(actual, expected)
  }

  private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
