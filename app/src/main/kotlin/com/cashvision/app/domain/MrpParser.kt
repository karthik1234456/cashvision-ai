package com.cashvision.app.domain

/**
 * Whole-integer paise representation of a printed MRP so comparisons never hit float rounding bugs.
 */
data class MrpAmount(val paise: Long) {
  init {
    require(paise > 0L) { "MRP must be greater than zero" }
  }

  val rupees: Int get() = (paise / 100L).toInt()
  val extraPaise: Int get() = (paise % 100L).toInt()

  fun format(): String =
    if (extraPaise == 0) {
      "Rs $rupees"
    } else {
      "Rs $rupees.${extraPaise.toString().padStart(2, '0')}"
    }

  fun spokenText(): String =
    if (extraPaise == 0) {
      "rupees $rupees"
    } else {
      "rupees $rupees and $extraPaise paise"
    }
}

sealed interface MrpParseResult {
  data class Found(val amount: MrpAmount, val matchedLine: String) : MrpParseResult
  data class Unclear(val reason: String) : MrpParseResult
}

sealed interface MrpComparison {
  data class Matches(val mrp: MrpAmount, val askedRupees: Int) : MrpComparison
  data class Lower(val mrp: MrpAmount, val askedRupees: Int, val diffPaise: Long) : MrpComparison
  data class Higher(val mrp: MrpAmount, val askedRupees: Int, val diffPaise: Long) : MrpComparison
}

/**
 * Pure Kotlin parser for Indian printed MRP labels (PRD V1.5, Phase 12).
 * Never guesses: requires an explicit MRP label and rejects conflicting prices, dates, or weights.
 */
object MrpParser {
  const val UNCLEAR_MESSAGE = "I can't read the price."

  private val MRP_MARKER_REGEX = Regex(
    """(?:m\s*\.\s*r\s*\.\s*p\s*\.?|\bmrp\b|max(?:imum)?\s+retail\s+price)""",
    RegexOption.IGNORE_CASE,
  )

  private val PRICE_TOKEN_REGEX = Regex(
    """(?:(?:rs\.?|inr|re\.?|₹)\s*)?(\d{1,5}(?:,\d{3})*(?:\.\d{1,2})?)(?:\s*/-)?""",
    RegexOption.IGNORE_CASE,
  )

  // Reject weights, volumes, dates, percentages, and phone/batch dashes immediately after a number.
  private val REJECT_SUFFIX_REGEX = Regex(
    """^\s*(?:g|gm|gms|gram|grams|kg|kgs|ml|l|ltr|ltrs|litre|litres|pcs|pc|pack|tab|tabs|caps|%|/\d{2,4}|\-\d)""",
    RegexOption.IGNORE_CASE,
  )

  // Strip real dates (e.g. 05/2026, 12-27, 05.2026) — NEVER decimal prices like 45.00 or 15.50!
  private val DATE_LIKE_REGEX = Regex("""\b(?:\d{1,2}[/\-]\d{2,4}|(?:0?[1-9]|1[0-2])\.20\d{2})\b""")

  // Ignore non-price product-code lines when checking the line immediately after a bare "MRP" heading.
  private val NON_PRICE_NEXT_LINE_REGEX = Regex(
    """\b(?:batch|b\.?\s*no|lot|pkd|mfd|mfg|exp|expiry|use\s+by|best\s+before|net\s*wt|code|bar\s*code|fssai)\b""",
    RegexOption.IGNORE_CASE,
  )

  private const val MAX_REASONABLE_MRP_RUPEES = 99_999

  fun parse(rawText: String): MrpParseResult {
    if (rawText.isBlank()) {
      return MrpParseResult.Unclear("Empty text")
    }
    val lines = rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (lines.isEmpty()) {
      return MrpParseResult.Unclear("Empty text")
    }

    val candidates = mutableListOf<Pair<Long, String>>()
    for (i in lines.indices) {
      val line = lines[i]
      val match = MRP_MARKER_REGEX.find(line) ?: continue
      val tail = line.substring(match.range.last + 1).trimStart(':', '-', ' ', '=')
      val sameLinePrices = extractValidPaise(tail)
      val tailHasDigits = tail.any { it.isDigit() }
      if (sameLinePrices.isNotEmpty()) {
        for (p in sameLinePrices) {
          candidates.add(p to line)
        }
      } else if (!tailHasDigits && i + 1 < lines.size) {
        // Only check next line when the MRP marker line itself contained no digits (e.g. bare "Maximum Retail Price").
        val nextLine = lines[i + 1]
        if (!NON_PRICE_NEXT_LINE_REGEX.containsMatchIn(nextLine)) {
          val nextLinePrices = extractValidPaise(nextLine)
          for (p in nextLinePrices) {
            candidates.add(p to "$line $nextLine")
          }
        }
      }
    }

    val distinct = candidates.map { it.first }.distinct()
    return when {
      distinct.isEmpty() -> MrpParseResult.Unclear("No clear MRP price found")
      distinct.size > 1 -> MrpParseResult.Unclear("Multiple different prices found")
      else -> {
        val chosen = candidates.first { it.first == distinct[0] }
        MrpParseResult.Found(MrpAmount(chosen.first), chosen.second)
      }
    }
  }

  private fun extractValidPaise(snippet: String): List<Long> {
    if (snippet.isBlank()) return emptyList()
    // Strip obvious dates (e.g., "05/2026") before scanning for prices.
    val cleaned = DATE_LIKE_REGEX.replace(snippet, " ")
    val results = mutableListOf<Long>()
    for (m in PRICE_TOKEN_REGEX.findAll(cleaned)) {
      val after = cleaned.substring(m.range.last + 1)
      if (REJECT_SUFFIX_REGEX.containsMatchIn(after)) continue
      val numberStr = m.groupValues[1].replace(",", "")
      val paise = parseToPaise(numberStr) ?: continue
      val wholeRupees = paise / 100L
      if (wholeRupees in 1..MAX_REASONABLE_MRP_RUPEES) {
        results.add(paise)
      }
    }
    return results
  }

  private fun parseToPaise(numberStr: String): Long? {
    val parts = numberStr.split(".")
    return when (parts.size) {
      1 -> parts[0].toLongOrNull()?.times(100L)
      2 -> {
        val rupees = parts[0].toLongOrNull() ?: return null
        val frac = parts[1]
        if (frac.length !in 1..2) return null
        val paise = if (frac.length == 1) (frac.toIntOrNull() ?: return null) * 10 else frac.toIntOrNull() ?: return null
        rupees * 100L + paise
      }
      else -> null
    }
  }

  fun compareAskedPrice(mrp: MrpAmount, askedRupees: Int): MrpComparison {
    require(askedRupees > 0) { "Asked price must be greater than zero" }
    val askedPaise = askedRupees.toLong() * 100L
    return when {
      askedPaise == mrp.paise -> MrpComparison.Matches(mrp, askedRupees)
      askedPaise < mrp.paise -> MrpComparison.Lower(mrp, askedRupees, mrp.paise - askedPaise)
      else -> MrpComparison.Higher(mrp, askedRupees, askedPaise - mrp.paise)
    }
  }

  fun describeComparison(comparison: MrpComparison): String = when (comparison) {
    is MrpComparison.Matches ->
      "Asked price rupees ${comparison.askedRupees} matches the MRP ${comparison.mrp.format()}."
    is MrpComparison.Lower ->
      "Asked price rupees ${comparison.askedRupees} is lower than MRP ${comparison.mrp.format()} by ${MrpAmount(comparison.diffPaise).format()}."
    is MrpComparison.Higher ->
      "Warning! Asked price rupees ${comparison.askedRupees} is higher than MRP ${comparison.mrp.format()} by ${MrpAmount(comparison.diffPaise).format()}."
  }
}
