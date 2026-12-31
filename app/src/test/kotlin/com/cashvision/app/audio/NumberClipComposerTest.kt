package com.cashvision.app.audio

import com.cashvision.app.data.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class NumberClipComposerTest {

  @Test
  fun composesEnglishAndKannadaRupeeAmounts() {
    assertEquals(
      listOf("en_num_70", "en_word_rupees"),
      NumberClipComposer.amountClipNames(AppLanguage.ENGLISH, 70),
    )
    assertEquals(
      listOf("en_num_4", "en_num_100", "en_num_70", "en_word_rupees"),
      NumberClipComposer.amountClipNames(AppLanguage.ENGLISH, 470),
    )
    assertEquals(
      listOf("kn_num_1", "kn_num_1000", "kn_num_2", "kn_num_100", "kn_num_30", "kn_num_5", "kn_word_rupees"),
      NumberClipComposer.amountClipNames(AppLanguage.KANNADA, 1235),
    )
    assertEquals(listOf("en_num_0"), NumberClipComposer.amountClipNames(AppLanguage.ENGLISH, 0))
  }

  @Test
  fun parsesEnglishAndKannadaVoiceCommands() {
    assertEquals(VoiceCommand.Undo, NumberClipComposer.parseVoiceCommand(listOf("please undo")))
    assertEquals(VoiceCommand.Undo, NumberClipComposer.parseVoiceCommand(listOf("ಹಿಂದಕ್ಕೆ")))
    assertEquals(VoiceCommand.Repeat, NumberClipComposer.parseVoiceCommand(listOf("repeat total")))
    assertEquals(VoiceCommand.Repeat, NumberClipComposer.parseVoiceCommand(listOf("ಮತ್ತೆ")))
    assertEquals(VoiceCommand.Reset, NumberClipComposer.parseVoiceCommand(listOf("reset")))
    assertEquals(VoiceCommand.Reset, NumberClipComposer.parseVoiceCommand(listOf("ರೀಸೆಟ್")))
    assertEquals(VoiceCommand.Unknown, NumberClipComposer.parseVoiceCommand(listOf("hello shop")))
  }

  @Test
  fun parsesPaymentVoiceCommandsSafelyWithoutGuessing() {
    assertEquals(VoiceCommand.PayAmount(50), NumberClipComposer.parseVoiceCommand(listOf("pay 50 rupees")))
    assertEquals(VoiceCommand.PayAmount(50), NumberClipComposer.parseVoiceCommand(listOf("pay rs 50")))
    assertEquals(VoiceCommand.PayAmount(150), NumberClipComposer.parseVoiceCommand(listOf("pay Rs.150")))
    assertEquals(VoiceCommand.PayAmount(150), NumberClipComposer.parseVoiceCommand(listOf("₹150")))
    assertEquals(VoiceCommand.PayAmount(150), NumberClipComposer.parseVoiceCommand(listOf("pay one hundred and fifty")))
    assertEquals(VoiceCommand.PayAmount(50), NumberClipComposer.parseVoiceCommand(listOf("pay fifty")))
    assertEquals(VoiceCommand.PayAmount(120), NumberClipComposer.parseVoiceCommand(listOf("bill 120")))
    assertEquals(VoiceCommand.PayAmount(250), NumberClipComposer.parseVoiceCommand(listOf("two hundred fifty rupees")))
    assertEquals(VoiceCommand.PayAmount(1200), NumberClipComposer.parseVoiceCommand(listOf("pay 1,200 rupees")))
    assertEquals(VoiceCommand.PayAmount(50), NumberClipComposer.parseVoiceCommand(listOf("50 ರೂಪಾಯಿ")))
    assertEquals(VoiceCommand.PayAmount(75), NumberClipComposer.parseVoiceCommand(listOf("75"), allowBareAmount = true))
    assertEquals(VoiceCommand.NextNote, NumberClipComposer.parseVoiceCommand(listOf("next note")))
    assertEquals(VoiceCommand.NextNote, NumberClipComposer.parseVoiceCommand(listOf("next")))
    assertEquals(VoiceCommand.NextNote, NumberClipComposer.parseVoiceCommand(listOf("ಮುಂದಿನ")))

    // Never guess ambiguous, zero, negative, or non-payment bare numbers.
    assertEquals(VoiceCommand.Unknown, NumberClipComposer.parseVoiceCommand(listOf("pay 50 or 100")))
    assertEquals(VoiceCommand.Unknown, NumberClipComposer.parseVoiceCommand(listOf("pay fifty twenty")))
    assertEquals(VoiceCommand.Unknown, NumberClipComposer.parseVoiceCommand(listOf("pay five hundred two hundred")))
    assertEquals(VoiceCommand.Unknown, NumberClipComposer.parseVoiceCommand(listOf("pay 0 rupees")))
    assertEquals(VoiceCommand.Unknown, NumberClipComposer.parseVoiceCommand(listOf("pay -50 rupees")))
    assertEquals(VoiceCommand.Unknown, NumberClipComposer.parseVoiceCommand(listOf("50"), allowBareAmount = false))
  }
}
