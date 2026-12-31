package com.cashvision.app.audio

import com.cashvision.app.data.AppLanguage

sealed interface VoiceCommand {
  data object Undo : VoiceCommand
  data object Repeat : VoiceCommand
  data object Reset : VoiceCommand
  data object NextNote : VoiceCommand
  data class PayAmount(val amountRupees: Int) : VoiceCommand
  data object Unknown : VoiceCommand
}

/**
 * Pure Kotlin helper that:
 * 1) Breaks any whole rupee amount (0..9999) into reusable recorded clip resource names.
 * 2) Maps offline SpeechRecognizer text (English + Kannada) into safe commands without guessing.
 */
object NumberClipComposer {

  private val WORD_UNITS = mapOf(
    "zero" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4,
    "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9,
    "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fourteen" to 14,
    "fifteen" to 15, "sixteen" to 16, "seventeen" to 17, "eighteen" to 18, "nineteen" to 19,
  )
  private val WORD_TENS = mapOf(
    "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50,
    "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90,
  )
  private val NUMBER_TOKEN_REGEX = Regex("""\d[\d,]*""")
  private val PAYMENT_HINT_REGEX = Regex(
    """\b(pay|bill|price|amount|rupee|rupees|rs|inr)\b|rs\.?\s*\d|pay\s*\d|₹|ರೂಪಾಯಿ|ಪಾವತಿ|ಬಿಲ್""",
    RegexOption.IGNORE_CASE,
  )

  fun amountClipNames(language: AppLanguage, amountRupees: Int): List<String> {
    val prefix = language.code
    if (amountRupees <= 0) return listOf("${prefix}_num_0")
    if (amountRupees > 9999) return emptyList()

    val clips = mutableListOf<String>()
    var remaining = amountRupees

    val thousands = remaining / 1000
    if (thousands > 0) {
      clips.add("${prefix}_num_$thousands")
      clips.add("${prefix}_num_1000")
      remaining %= 1000
    }

    val hundreds = remaining / 100
    if (hundreds > 0) {
      clips.add("${prefix}_num_$hundreds")
      clips.add("${prefix}_num_100")
      remaining %= 100
    }

    if (remaining > 0) {
      if (remaining < 20 || remaining % 10 == 0) {
        clips.add("${prefix}_num_$remaining")
      } else {
        val tens = (remaining / 10) * 10
        val ones = remaining % 10
        clips.add("${prefix}_num_$tens")
        clips.add("${prefix}_num_$ones")
      }
    }
    clips.add("${prefix}_word_rupees")
    return clips
  }

  fun parseVoiceCommand(matches: List<String>, allowBareAmount: Boolean = false): VoiceCommand {
    for (raw in matches) {
      val text = raw.lowercase().trim()
      if (text.isEmpty()) continue

      // Check explicit payment amounts first (e.g., "pay 50 rupees", "bill 120", "fifty rupees").
      val hasPayHint = PAYMENT_HINT_REGEX.containsMatchIn(text)
      if (hasPayHint || allowBareAmount) {
        val amount = parseSafeRupeeAmount(text)
        if (amount != null) {
          return VoiceCommand.PayAmount(amount)
        }
      }

      when {
        text.contains("next note") || text == "next" || text.contains("ready for next") ||
          text.contains("ಮುಂದಿನ") -> return VoiceCommand.NextNote
        text.contains("undo") || text.contains("remove") || text.contains("cancel last") ||
          text.contains("ಹಿಂದಕ್ಕೆ") || text.contains("ತೆಗೆಯಿರಿ") -> return VoiceCommand.Undo
        text.contains("repeat") || text.contains("again") || text.contains("say again") || text.contains("total") ||
          text.contains("ಮತ್ತೆ") || text.contains("ಒಟ್ಟು") -> return VoiceCommand.Repeat
        text.contains("reset") || text.contains("clear") || text.contains("zero") ||
          text.contains("ರೀಸೆಟ್") || text.contains("ಸೊನ್ನೆ") -> return VoiceCommand.Reset
      }
    }
    return VoiceCommand.Unknown
  }

  /**
   * Parses a single unambiguous whole rupee amount in 1..99999.
   * Returns null if there are multiple conflicting numbers (never guesses).
   */
  internal fun parseSafeRupeeAmount(text: String): Int? {
    // Reject negative amounts explicitly.
    if (Regex("""-\s*\d""").containsMatchIn(text) || text.contains("minus")) {
      return null
    }

    val digitMatches = NUMBER_TOKEN_REGEX.findAll(text)
      .mapNotNull { it.value.replace(",", "").toIntOrNull() }
      .toList()
    if (digitMatches.size > 1) return null
    if (digitMatches.size == 1) {
      val value = digitMatches[0]
      return if (value in 1..99999) value else null
    }

    // Fallback: simple spoken English number words (e.g. "fifty", "two hundred fifty").
    // Reject ambiguous duplicates like "fifty twenty" or "five hundred two hundred".
    val tokens = text.replace("-", " ").split(Regex("""\s+""")).filter { it.isNotEmpty() }
    var current = 0
    var total = 0
    var sawNumber = false
    var sawUnitInSegment = false
    var sawTensInSegment = false
    var sawHundredInSegment = false
    var sawThousand = false
    for (tok in tokens) {
      when {
        tok in WORD_UNITS -> {
          val v = WORD_UNITS.getValue(tok)
          if (sawUnitInSegment) return null
          if (sawTensInSegment && v !in 1..9) return null
          current += v
          sawUnitInSegment = true
          sawNumber = true
        }
        tok in WORD_TENS -> {
          if (sawTensInSegment || sawUnitInSegment) return null
          current += WORD_TENS.getValue(tok)
          sawTensInSegment = true
          sawNumber = true
        }
        tok == "hundred" -> {
          if (sawHundredInSegment || sawTensInSegment) return null
          current = (if (current == 0) 1 else current) * 100
          sawUnitInSegment = false
          sawTensInSegment = false
          sawHundredInSegment = true
          sawNumber = true
        }
        tok == "thousand" -> {
          if (sawThousand) return null
          total += (if (current == 0) 1 else current) * 1000
          current = 0
          sawUnitInSegment = false
          sawTensInSegment = false
          sawHundredInSegment = false
          sawThousand = true
          sawNumber = true
        }
      }
    }
    if (!sawNumber) return null
    val result = total + current
    return if (result in 1..99999) result else null
  }
}
