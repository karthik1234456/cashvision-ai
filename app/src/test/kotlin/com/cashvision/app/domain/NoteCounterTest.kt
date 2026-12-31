package com.cashvision.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteCounterTest {
  private fun note(value: Int) = FrameClassification.Note(value, confidence = 0.95f, inferenceMs = 50L)
  private fun empty() = FrameClassification.Empty(confidence = 0.98f, inferenceMs = 50L)
  private fun other() = FrameClassification.Other(confidence = 0.96f, inferenceMs = 50L)
  private fun scanAgain() = FrameClassification.ScanAgain("low confidence", 0.60f, 50L)

  @Test
  fun singleNoteCountsOnceEvenIfHeldForManyFrames() {
    val counter = NoteCounter(requiredNoteFrames = 3, requiredEmptyFrames = 3)
    assertTrue(counter.onFrame(note(100)) is CounterEvent.None)
    assertTrue(counter.onFrame(note(100)) is CounterEvent.None)
    val counted = counter.onFrame(note(100))
    assertTrue(counted is CounterEvent.NoteCounted)
    assertEquals(100, counter.snapshot().totalRupees)
    assertEquals(CounterGateState.WAITING_FOR_EMPTY, counter.snapshot().gateState)

    // Holding the same note for 10 more frames must NOT count again.
    repeat(10) {
      assertTrue(counter.onFrame(note(100)) is CounterEvent.None)
    }
    assertEquals(100, counter.snapshot().totalRupees)
    assertEquals(1, counter.snapshot().noteCount)
  }

  @Test
  fun twoNotesOfSameValueInARowCountTwiceAfterEmptyView() {
    val counter = NoteCounter(requiredNoteFrames = 3, requiredEmptyFrames = 3)
    // First Rs 100
    repeat(2) { counter.onFrame(note(100)) }
    assertTrue(counter.onFrame(note(100)) is CounterEvent.NoteCounted)

    // Partial empty (2 frames) must NOT unlock yet.
    assertTrue(counter.onFrame(empty()) is CounterEvent.None)
    assertTrue(counter.onFrame(empty()) is CounterEvent.None)
    assertTrue(counter.onFrame(note(100)) is CounterEvent.None) // resets empty streak
    assertEquals(CounterGateState.WAITING_FOR_EMPTY, counter.snapshot().gateState)

    // Full empty streak unlocks the gate.
    assertTrue(counter.onFrame(empty()) is CounterEvent.None)
    assertTrue(counter.onFrame(empty()) is CounterEvent.None)
    assertTrue(counter.onFrame(empty()) is CounterEvent.ReadyForNext)

    // Second Rs 100
    assertTrue(counter.onFrame(note(100)) is CounterEvent.None)
    assertTrue(counter.onFrame(note(100)) is CounterEvent.None)
    val second = counter.onFrame(note(100))
    assertTrue(second is CounterEvent.NoteCounted)
    assertEquals(200, counter.snapshot().totalRupees)
    assertEquals(2, counter.snapshot().noteCount)
    assertEquals(mapOf(100 to 2), counter.snapshot().countsByDenomination)
  }

  @Test
  fun differentNoteCannotCountWithoutEmptyViewBetween() {
    val counter = NoteCounter(requiredNoteFrames = 3, requiredEmptyFrames = 2)
    repeat(3) { counter.onFrame(note(50)) }
    assertEquals(50, counter.snapshot().totalRupees)

    // Showing Rs 500 without clearing view first must NOT count.
    repeat(5) { counter.onFrame(note(500)) }
    assertEquals(50, counter.snapshot().totalRupees)

    // Empty unlocks Rs 500.
    counter.onFrame(empty())
    assertTrue(counter.onFrame(empty()) is CounterEvent.ReadyForNext)
    repeat(3) { counter.onFrame(note(500)) }
    assertEquals(550, counter.snapshot().totalRupees)
    assertEquals(mapOf(50 to 1, 500 to 1), counter.snapshot().countsByDenomination)
  }

  @Test
  fun scanAgainAndOtherBreakStreakAndNeverAddMoney() {
    val counter = NoteCounter(requiredNoteFrames = 3, requiredEmptyFrames = 2)
    counter.onFrame(note(20))
    counter.onFrame(note(20))
    assertTrue(counter.onFrame(scanAgain()) is CounterEvent.ScanAgain)
    // Next single Rs 20 must start a fresh streak, NOT count on frame 1.
    assertTrue(counter.onFrame(note(20)) is CounterEvent.None)
    assertTrue(counter.onFrame(other()) is CounterEvent.OtherDetected)
    assertEquals(0, counter.snapshot().totalRupees)
  }

  @Test
  fun undoRepeatAndResetWorkCorrectly() {
    val counter = NoteCounter(requiredNoteFrames = 2, requiredEmptyFrames = 1)
    assertTrue(counter.undo() is CounterEvent.NothingToUndo)

    // Count Rs 50, then Rs 200.
    repeat(2) { counter.onFrame(note(50)) }
    counter.onFrame(empty())
    repeat(2) { counter.onFrame(note(200)) }
    assertEquals(250, counter.snapshot().totalRupees)

    val repeatEvent = counter.repeat() as CounterEvent.RepeatSummary
    assertTrue(repeatEvent.message.contains("250"))
    assertTrue(repeatEvent.message.contains("200"))

    val undone = counter.undo() as CounterEvent.Undone
    assertEquals(200, undone.removedRupees)
    assertEquals(50, counter.snapshot().totalRupees)
    assertEquals(CounterGateState.READY_FOR_NOTE, counter.snapshot().gateState)

    val reset = counter.reset() as CounterEvent.ResetDone
    assertEquals(0, reset.snapshot.totalRupees)
    assertEquals(0, reset.snapshot.noteCount)
    assertEquals(CounterGateState.READY_FOR_NOTE, reset.snapshot.gateState)
  }

  @Test
  fun manualNextNoteUnlocks100Then50And100Then100WithoutDoubleCount() {
    val counter = NoteCounter(requiredNoteFrames = 3, requiredEmptyFrames = 3)
    // Count Rs 100
    repeat(3) { counter.onFrame(note(100)) }
    assertEquals(100, counter.snapshot().totalRupees)
    assertEquals(CounterGateState.WAITING_FOR_EMPTY, counter.snapshot().gateState)

    // Without empty or Next Note button, showing Rs 50 stays blocked.
    repeat(5) { assertTrue(counter.onFrame(note(50)) is CounterEvent.None) }
    assertEquals(100, counter.snapshot().totalRupees)

    // Tapping "Next Note" unlocks cleanly and still requires 3 fresh frames.
    assertTrue(counter.markReadyForNextNote() is CounterEvent.ReadyForNext)
    assertTrue(counter.onFrame(note(50)) is CounterEvent.None)
    assertTrue(counter.onFrame(note(50)) is CounterEvent.None)
    assertTrue(counter.onFrame(note(50)) is CounterEvent.NoteCounted)
    assertEquals(150, counter.snapshot().totalRupees)

    // Now test 100, Next Note, 100 -> 250 total (100x2 + 50x1).
    val counter2 = NoteCounter(requiredNoteFrames = 3, requiredEmptyFrames = 3)
    repeat(3) { counter2.onFrame(note(100)) }
    assertTrue(counter2.markReadyForNextNote() is CounterEvent.ReadyForNext)
    repeat(2) { assertTrue(counter2.onFrame(note(100)) is CounterEvent.None) }
    assertTrue(counter2.onFrame(note(100)) is CounterEvent.NoteCounted)
    assertEquals(200, counter2.snapshot().totalRupees)
    assertEquals(mapOf(100 to 2), counter2.snapshot().countsByDenomination)
  }
}
