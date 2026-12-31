package com.cashvision.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class WalletNotesCodecTest {
  @Test
  fun encodeAndDecodeRoundTripsValidNotes() {
    val notes = listOf(10, 50, 100, 100, 500)
    val csv = WalletNotesCodec.encode(notes)
    assertEquals("10,50,100,100,500", csv)
    assertEquals(notes, WalletNotesCodec.decode(csv))
  }

  @Test
  fun decodeIgnoresInvalidOrUnsupportedTokens() {
    assertEquals(emptyList<Int>(), WalletNotesCodec.decode(""))
    assertEquals(listOf(20, 200), WalletNotesCodec.decode("20,2000,bad,200,-10"))
  }
}
