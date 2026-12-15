package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.chat.DraftKind
import dev.marzahn.gloriana.logic.chat.ReplyDraft
import dev.marzahn.gloriana.logic.chat.ReplyText
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.contextlog.RegexRewriteLog
import dev.marzahn.gloriana.logic.lorebook.ChatCast
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.presets.ContinuePostfix
import dev.marzahn.gloriana.logic.presets.Preset
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.presets.WrapperPrompts
import dev.marzahn.gloriana.logic.prompt.PromptSource
import dev.marzahn.gloriana.logic.tokens.TokenFactor
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

class LiveRepliesTest {
  private val live = LiveReplies()
  private val sending = Uuid.random()
  private val idle = Uuid.random()

  private fun runningIn(chatId: Uuid) = RunningReply(
    chatId,
    ReplyDraft(Uuid.random(), Uuid.random(), DraftKind.Reply, ReplyText.Empty),
    ReplyMaterial(
      Uuid.random(),
      PromptSource(
        CharacterFields(name = "Ada"),
        Pronouns.None,
        PersonaInPrompt("Sam", "", Pronouns.None),
        PresetContent(emptyList(), WrapperPrompts.Defaults, ContinuePostfix.Default),
        lorebooks = emptyList(),
        cast = ChatCast.Empty,
      ),
      Preset(Uuid.random(), "Default", PresetContent(emptyList(), WrapperPrompts.Defaults, ContinuePostfix.Default)),
      Connection(
        Uuid.random(),
        ConnectionFields("Host", ApiFormat.OpenAiChatCompletions, "https://api.example.com/v1", "model-1"),
        key = null,
        headers = emptyList(),
      ),
      TokenFactor.Neutral,
    ),
    RegexRewriteLog.None,
  )

  @Test
  fun aSendThatClaimedButHasNotTrackedItsReplyYetHasItStoppedOnceTracked() = runBlocking {
    assertTrue(live.claim(sending))
    val claiming = async(start = CoroutineStart.UNDISPATCHED) { live.claimStoppingReplies(setOf(sending)) }

    val reply = runningIn(sending)
    live.track(reply)
    assertEquals(Interruption.Stopped, withTimeout(10.seconds) { reply.interrupted.await() })
    assertFalse(claiming.isCompleted)

    live.forget(reply)
    withTimeout(10.seconds) { claiming.await() }
    assertFalse(live.claim(sending))
  }

  @Test
  fun aCancelledClaimReleasesOnlyTheChatsItHadClaimed() = runBlocking {
    assertTrue(live.claim(sending))
    val claiming = async(start = CoroutineStart.UNDISPATCHED) { live.claimStoppingReplies(setOf(sending, idle)) }

    claiming.cancelAndJoin()

    assertTrue(live.claim(idle))
    assertFalse(live.claim(sending))
  }
}
