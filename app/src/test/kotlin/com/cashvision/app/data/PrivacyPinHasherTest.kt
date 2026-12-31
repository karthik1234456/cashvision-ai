package com.cashvision.app.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacyPinHasherTest {

  @Test
  fun validatesFourDigitFormatOnly() {
    assertTrue(PrivacyPinHasher.isValidPinFormat("1234"))
    assertFalse(PrivacyPinHasher.isValidPinFormat("123"))
    assertFalse(PrivacyPinHasher.isValidPinFormat("12345"))
    assertFalse(PrivacyPinHasher.isValidPinFormat("12a4"))
  }

  @Test
  fun saltedHashVerifiesCorrectPinAndRejectsWrongPin() {
    val salt1 = PrivacyPinHasher.generateSaltHex()
    val salt2 = PrivacyPinHasher.generateSaltHex()
    val hash1 = PrivacyPinHasher.hashPinHex("4321", salt1)
    val hash2 = PrivacyPinHasher.hashPinHex("4321", salt2)

    assertNotEquals(hash1, hash2)
    assertNotEquals("4321", hash1)
    assertTrue(PrivacyPinHasher.verifyPin("4321", salt1, hash1))
    assertFalse(PrivacyPinHasher.verifyPin("1234", salt1, hash1))
    assertFalse(PrivacyPinHasher.verifyPin("4321", salt2, hash1))
  }
}
