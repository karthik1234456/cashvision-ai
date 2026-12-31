package com.cashvision.app.domain

/**
 * Gate state enforcing PRD F2: a note counts once, and the view must be empty before the next note.
 */
enum class CounterGateState {
  READY_FOR_NOTE,
  WAITING_FOR_EMPTY,
}

/**
 * Snapshot of the active counting session.
 */
data class CounterSnapshot(
  val countedNotes: List<Int> = emptyList(),
  val countsByDenomination: Map<Int, Int> = emptyMap(),
  val totalRupees: Int = 0,
  val gateState: CounterGateState = CounterGateState.READY_FOR_NOTE,
  val lastSpokenMessage: String = "Ready. Show one note.",
  val pendingNoteCandidate: Int? = null,
  val pendingStreak: Int = 0,
  val emptyStreak: Int = 0,
) {
  val noteCount: Int get() = countedNotes.size
  val lastNote: Int? get() = countedNotes.lastOrNull()
}

sealed interface CounterEvent {
  data class None(val snapshot: CounterSnapshot) : CounterEvent
  data class NoteCounted(val rupees: Int, val snapshot: CounterSnapshot) : CounterEvent
  data class ReadyForNext(val snapshot: CounterSnapshot) : CounterEvent
  data class OtherDetected(val snapshot: CounterSnapshot) : CounterEvent
  data class ScanAgain(val reason: String, val snapshot: CounterSnapshot) : CounterEvent
  data class Undone(val removedRupees: Int, val snapshot: CounterSnapshot) : CounterEvent
  data class NothingToUndo(val snapshot: CounterSnapshot) : CounterEvent
  data class RepeatSummary(val message: String, val snapshot: CounterSnapshot) : CounterEvent
  data class ResetDone(val snapshot: CounterSnapshot) : CounterEvent
}

/**
 * Pure Kotlin note counting state machine (PRD F2 & F3).
 * Integer-only rupee math so totals never suffer floating-point rounding errors.
 */
class NoteCounter(
  private val requiredNoteFrames: Int = DEFAULT_REQUIRED_NOTE_FRAMES,
  private val requiredEmptyFrames: Int = DEFAULT_REQUIRED_EMPTY_FRAMES,
  initialNotes: List<Int> = emptyList(),
) {
  init {
    require(requiredNoteFrames >= 1) { "requiredNoteFrames must be >= 1" }
    require(requiredEmptyFrames >= 1) { "requiredEmptyFrames must be >= 1" }
    require(initialNotes.all { it in CurrencyClasses.SUPPORTED_DENOMINATIONS }) {
      "Initial notes contain unsupported denomination"
    }
  }

  private val notes = initialNotes.toMutableList()
  private var gateState = CounterGateState.READY_FOR_NOTE
  private var pendingNote: Int? = null
  private var pendingStreak = 0
  private var emptyStreak = 0
  private var lastMessage = buildInitialMessage()

  fun snapshot(): CounterSnapshot {
    val byDenom = notes.groupingBy { it }.eachCount().toSortedMap()
    return CounterSnapshot(
      countedNotes = notes.toList(),
      countsByDenomination = byDenom,
      totalRupees = notes.sum(),
      gateState = gateState,
      lastSpokenMessage = lastMessage,
      pendingNoteCandidate = pendingNote,
      pendingStreak = pendingStreak,
      emptyStreak = emptyStreak,
    )
  }

  fun onFrame(classification: FrameClassification): CounterEvent {
    return when (gateState) {
      CounterGateState.READY_FOR_NOTE -> handleReadyState(classification)
      CounterGateState.WAITING_FOR_EMPTY -> handleWaitingForEmpty(classification)
    }
  }

  private fun handleReadyState(classification: FrameClassification): CounterEvent {
    return when (classification) {
      is FrameClassification.Note -> {
        if (classification.rupees !in CurrencyClasses.SUPPORTED_DENOMINATIONS) {
          clearStreaks()
          lastMessage = "Scan again"
          return CounterEvent.ScanAgain("Unsupported denomination", snapshot())
        }
        emptyStreak = 0
        if (pendingNote == classification.rupees) {
          pendingStreak += 1
        } else {
          pendingNote = classification.rupees
          pendingStreak = 1
        }
        if (pendingStreak >= requiredNoteFrames) {
          notes.add(classification.rupees)
          val total = notes.sum()
          clearStreaks()
          gateState = CounterGateState.WAITING_FOR_EMPTY
          lastMessage = "Added rupees ${classification.rupees}. Total rupees $total. Remove note before next."
          CounterEvent.NoteCounted(classification.rupees, snapshot())
        } else {
          CounterEvent.None(snapshot())
        }
      }
      is FrameClassification.Empty -> {
        clearStreaks()
        CounterEvent.None(snapshot())
      }
      is FrameClassification.Other -> {
        clearStreaks()
        lastMessage = "Not a supported note"
        CounterEvent.OtherDetected(snapshot())
      }
      is FrameClassification.ScanAgain -> {
        clearStreaks()
        lastMessage = "Scan again"
        CounterEvent.ScanAgain(classification.reason, snapshot())
      }
    }
  }

  private fun handleWaitingForEmpty(classification: FrameClassification): CounterEvent {
    return when (classification) {
      is FrameClassification.Empty -> {
        emptyStreak += 1
        if (emptyStreak >= requiredEmptyFrames) {
          clearStreaks()
          gateState = CounterGateState.READY_FOR_NOTE
          lastMessage = "Ready for next note. Total rupees ${notes.sum()}."
          CounterEvent.ReadyForNext(snapshot())
        } else {
          CounterEvent.None(snapshot())
        }
      }
      else -> {
        // Any non-empty frame resets the empty streak — never double-counts or skips the gate.
        emptyStreak = 0
        CounterEvent.None(snapshot())
      }
    }
  }

  fun undo(): CounterEvent {
    if (notes.isEmpty()) {
      lastMessage = "Nothing to undo. Total rupees 0."
      return CounterEvent.NothingToUndo(snapshot())
    }
    val removed = notes.removeAt(notes.lastIndex)
    val total = notes.sum()
    clearStreaks()
    gateState = CounterGateState.READY_FOR_NOTE
    lastMessage = "Removed rupees $removed. Total rupees $total."
    return CounterEvent.Undone(removed, snapshot())
  }

  fun repeat(): CounterEvent {
    val total = notes.sum()
    val count = notes.size
    val last = notes.lastOrNull()
    val summary = if (last == null) {
      "No notes counted yet. Total rupees 0."
    } else {
      "Last note rupees $last. Total $count notes, rupees $total."
    }
    lastMessage = summary
    return CounterEvent.RepeatSummary(summary, snapshot())
  }

  fun reset(): CounterEvent {
    notes.clear()
    clearStreaks()
    gateState = CounterGateState.READY_FOR_NOTE
    lastMessage = "Count reset. Total rupees 0. Ready for one note."
    return CounterEvent.ResetDone(snapshot())
  }

  /**
   * Explicit user action ("Next Note" button) when the camera background is not recognised as "empty".
   * Clears streaks so the next note still needs [requiredNoteFrames] fresh matching frames.
   */
  fun markReadyForNextNote(): CounterEvent {
    clearStreaks()
    gateState = CounterGateState.READY_FOR_NOTE
    lastMessage = "Ready for next note. Total rupees ${notes.sum()}."
    return CounterEvent.ReadyForNext(snapshot())
  }

  /**
   * Restore saved notes from Room (Phase 6) without counting them twice.
   */
  fun restoreNotes(savedNotes: List<Int>) {
    require(savedNotes.all { it in CurrencyClasses.SUPPORTED_DENOMINATIONS }) {
      "Saved notes contain unsupported denomination"
    }
    notes.clear()
    notes.addAll(savedNotes)
    clearStreaks()
    gateState = CounterGateState.READY_FOR_NOTE
    lastMessage = buildInitialMessage()
  }

  private fun clearStreaks() {
    pendingNote = null
    pendingStreak = 0
    emptyStreak = 0
  }

  private fun buildInitialMessage(): String =
    if (notes.isEmpty()) {
      "Ready. Show one note."
    } else {
      "Total ${notes.size} notes, rupees ${notes.sum()}. Show one note."
    }

  companion object {
    const val DEFAULT_REQUIRED_NOTE_FRAMES = 3
    const val DEFAULT_REQUIRED_EMPTY_FRAMES = 3
  }
}
