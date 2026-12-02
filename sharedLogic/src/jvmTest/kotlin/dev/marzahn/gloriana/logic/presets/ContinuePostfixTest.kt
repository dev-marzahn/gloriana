package dev.marzahn.gloriana.logic.presets

import dev.marzahn.gloriana.logic.chat.DraftKind
import dev.marzahn.gloriana.logic.chat.ReplyDraft
import dev.marzahn.gloriana.logic.chat.ReplyText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class ContinuePostfixTest {
  @Test
  fun theNewTextIsJoinedWithThePostfix() {
    assertEquals(
      listOf("Hello", " Hello", "\nHello", "\n\nHello"),
      ContinuePostfix.entries.map { it.leading("in parts.", "Hello") },
    )
  }

  @Test
  fun nothingIsAddedWhenEitherSideAlreadyHasWhiteSpaceOrNothingArrived() {
    val postfix = ContinuePostfix.TwoNewlines

    assertEquals("Hello", postfix.leading("in parts.\n", "Hello"))
    assertEquals("Hello", postfix.leading("in parts. ", "Hello"))
    assertEquals(" Hello", postfix.leading("in parts.", " Hello"))
    assertEquals("\nHello", postfix.leading("in parts.", "\nHello"))
    assertEquals("", postfix.leading("in parts.", ""))
    assertEquals("in parts.\n", postfix.prefilled("in parts.\n"))
    assertEquals("in parts.\n\n", postfix.prefilled("in parts."))
  }

  @Test
  fun onlyAContinuationsArrivedTextTakesThePostfixAndItsReasoningIsLeftAlone() {
    val startsFrom = ReplyText("in parts.", "")
    val arrived = ReplyText("Hello", "thinking")
    fun draft(kind: DraftKind) = ReplyDraft(Uuid.random(), Uuid.random(), kind, startsFrom)

    val continuation = draft(DraftKind.Continuation(0, ContinuePostfix.Space))
    assertEquals(ReplyText(" Hello", "thinking"), continuation.withJoint(arrived))
    assertEquals(arrived, draft(DraftKind.Reply).withJoint(arrived))
    assertEquals(arrived, draft(DraftKind.Swipe).withJoint(arrived))
  }

  @Test
  fun anyValueBesidesTheFourKnownOnesReadsAsASpace() {
    assertEquals(ContinuePostfix.entries, ContinuePostfix.entries.map { ContinuePostfix.of(it.text) })
    assertEquals(ContinuePostfix.Space, ContinuePostfix.of(null))
    assertEquals(ContinuePostfix.Space, ContinuePostfix.of(" -- "))
    assertEquals(ContinuePostfix.Space, ContinuePostfix.of("\r\n"))
  }
}
