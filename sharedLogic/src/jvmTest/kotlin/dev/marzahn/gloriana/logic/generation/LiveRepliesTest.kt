package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.chat.DraftKind
import dev.marzahn.gloriana.logic.chat.ReplyDraft
import dev.marzahn.gloriana.logic.chat.ReplyText
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.RequestConnection
import dev.marzahn.gloriana.logic.contextlog.RegexRewriteLog
import dev.marzahn.gloriana.logic.lorebook.ChatCast
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.presets.ContinuePostfix
import dev.marzahn.gloriana.logic.presets.Preset
import dev.marzahn.gloriana.logic.presets.PresetContent
import dev.marzahn.gloriana.logic.presets.WrapperPrompts
import dev.marzahn.gloriana.logic.prompt.PromptSource
import dev.marzahn.gloriana.logic.tokens.TokenFactor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

private const val SCREEN_STEPS = 20
private val written = LiveImpersonation.Written("I nod.", cutOff = null)

private class SteppedDispatcher : CoroutineDispatcher() {
  private val waiting = ArrayDeque<Runnable>()

  override fun dispatch(context: CoroutineContext, block: Runnable) {
    waiting.addLast(block)
  }

  fun run(steps: Int) = repeat(steps) { waiting.removeFirstOrNull()?.run() }

  fun runAll() {
    while (waiting.isNotEmpty()) run(steps = 1)
  }
}

@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
private class ReadThen<T>(private val source: StateFlow<T>, private val afterRead: () -> Unit) :
  StateFlow<T> by source {
  override val value: T get() = source.value.also { afterRead() }
}

class LiveRepliesTest {
  private val live = LiveReplies()
  private val sending = Uuid.random()
  private val idle = Uuid.random()

  private val material = ReplyMaterial(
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
    RequestConnection(
      Connection(
        Uuid.random(),
        ConnectionFields("Host", ApiFormat.OpenAiChatCompletions, "https://api.example.com/v1", "model-1"),
        key = null,
        headers = emptyList(),
      ),
      TokenFactor.Neutral,
    ),
  )

  private fun runningIn(chatId: Uuid) = RunningReply(
    chatId,
    ReplyDraft(Uuid.random(), Uuid.random(), DraftKind.Reply, ReplyText.Empty),
    material,
    RegexRewriteLog.None,
  )

  private fun impersonationsSeenWhenTheScreenRuns(stepsBeforeItEnds: Int, stepsBeforeTheChatIsFree: Int) =
    buildList<LiveImpersonation> {
      val live = LiveReplies()
      val screen = SteppedDispatcher()
      val watching = CoroutineScope(screen).launch {
        live.impersonations.collect { seen -> seen[sending]?.let(::add) }
      }
      screen.runAll()

      val impersonation = RunningImpersonation(sending, material)
      live.track(impersonation)
      screen.run(stepsBeforeItEnds)
      live.settledImpersonations.change { it + (sending to written) }
      screen.run(stepsBeforeTheChatIsFree)
      live.forget(impersonation)
      screen.runAll()
      watching.cancel()
    }

  @Test
  fun aGenerationThatEndedIsNeverShownBeingWrittenAgainHoweverLateTheScreenRuns() {
    for (beforeItEnds in 0..SCREEN_STEPS) {
      for (beforeTheChatIsFree in 0..SCREEN_STEPS) {
        val seen = impersonationsSeenWhenTheScreenRuns(beforeItEnds, beforeTheChatIsFree)

        assertEquals(
          listOf<LiveImpersonation>(written),
          seen.dropWhile { it is LiveImpersonation.Writing }.distinct(),
          "$beforeItEnds steps before it ended, $beforeTheChatIsFree before the chat was free: $seen",
        )
      }
    }
  }

  @Test
  fun aGenerationThatEndsWhileTheScreenReadsIsShownWithItsResult() = runBlocking {
    val impersonation = RunningImpersonation(sending, material)
    live.track(impersonation)
    val settled = MutableStateFlow<Map<Uuid, LiveImpersonation>>(emptyMap())
    val endingOnceRead = ReadThen(settled) {
      settled.value = mapOf(sending to written)
      live.forget(impersonation)
    }

    val seen = live.withWriting(endingOnceRead) { (it as? RunningImpersonation)?.writing }.first()

    assertEquals(mapOf<Uuid, LiveImpersonation>(sending to written), seen)
  }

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
