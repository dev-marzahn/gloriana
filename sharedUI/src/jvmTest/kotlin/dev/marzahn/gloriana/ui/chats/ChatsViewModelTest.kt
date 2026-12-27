package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshots.Snapshot
import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.assets.AssetHash
import dev.marzahn.gloriana.logic.characters.CharacterSummary
import dev.marzahn.gloriana.logic.chat.ChatSummary
import dev.marzahn.gloriana.logic.chat.LatestMessage
import dev.marzahn.gloriana.logic.chat.LatestText
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.ReplyText
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.generation.ReplyKind
import dev.marzahn.gloriana.logic.search.ChatSearchHit
import dev.marzahn.gloriana.logic.search.ChatSearchQuery
import dev.marzahn.gloriana.ui.testing.TestViewModels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L
private val Avatar = AssetHash("a".repeat(64))

@OptIn(ExperimentalCoroutinesApi::class)
class ChatsViewModelTest {
  private val wren = CharacterSummary(Uuid.random(), "Wren", Avatar, creator = "", characterVersion = "")
  private val source = FakeChatList()
  private var picturesMade = 0
  private val assets = AssetFiles { picturesMade++; "avatars/${it.hex}" }
  private val drafts = ChatDrafts()
  private val viewModels = TestViewModels()

  private fun typed(chatId: Uuid, text: String) {
    drafts.field(chatId).setTextAndPlaceCursorAtEnd(text)
    Snapshot.sendApplyNotifications()
  }

  private fun drafted(text: String) = ChatRowExcerpt.Draft(listOf(ExcerptPart.Words(text)))

  @BeforeTest
  fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun reset() {
    viewModels.stop()
    Dispatchers.resetMain()
  }

  private fun chat(text: LatestText?, state: SwipeState = SwipeState.Complete) = ChatSummary(
    id = Uuid.random(),
    title = "Wren",
    characterId = wren.id,
    connectionId = Uuid.random(),
    latest = LatestMessage(state, Instant.fromEpochMilliseconds(1)),
    latestText = text,
  )

  private fun rowsOf(vararg chats: ChatSummary, check: suspend (ChatsViewModel) -> Unit) = runBlocking {
    source.characters.value = listOf(wren)
    source.chats.value = chats.toList()
    val model = viewModels.keep(ChatsViewModel(source, assets, drafts))
    val collecting = launch(Dispatchers.Main) { model.state.collect {} }
    check(model)
    collecting.cancel()
  }

  private suspend fun ChatsViewModel.rows(until: (List<ChatRow>) -> Boolean = { true }): List<ChatRow> =
    withTimeout(WAIT_MILLIS) { state.filterIsInstance<ChatsState.Loaded>().first { until(it.rows) }.rows }

  @Test
  fun theExcerptKeepsEachImageAsAPartForTheRowToRead() = rowsOf(
    chat(LatestText(MessageRole.User, "*Waves* ![a map](map.png)  hello", position = 3)),
  ) { model ->
    assertEquals(
      ChatRowExcerpt.Said(listOf(ExcerptPart.Words("Waves"), ExcerptPart.Image, ExcerptPart.Words("hello")), true),
      model.rows().single().excerpt,
    )
  }

  @Test
  fun theCharactersTextIsNotMarkedAsTheUsers() = rowsOf(
    chat(LatestText(MessageRole.Character, "Welcome in.", position = 0)),
  ) { model ->
    assertEquals(ChatRowExcerpt.Said(listOf(ExcerptPart.Words("Welcome in.")), false), model.rows().single().excerpt)
  }

  @Test
  fun textThatReadsAsNothingFallsBackToTheTextBeforeIt() {
    val chat = chat(LatestText(MessageRole.User, "* *", position = 4))
    source.earlier[chat.id to 4L] = LatestText(MessageRole.User, "　", position = 2)
    source.earlier[chat.id to 2L] = LatestText(MessageRole.Character, "Hello there", position = 1)

    rowsOf(chat) { model ->
      assertEquals(ChatRowExcerpt.Said(listOf(ExcerptPart.Words("Hello there")), false), model.rows().single().excerpt)
    }
  }

  @Test
  fun aChatWhoseEveryTextReadsAsNothingHasNoMessagesYet() {
    val chat = chat(LatestText(MessageRole.User, "* *", position = 1))

    rowsOf(chat, chat(null)) { model ->
      assertEquals(listOf(ChatRowExcerpt.NoMessages, ChatRowExcerpt.NoMessages), model.rows().map { it.excerpt })
    }
  }

  @Test
  fun aLiveReplyBecomesTheRowsStatus() {
    val chat = chat(LatestText(MessageRole.User, "Hi", position = 1))

    rowsOf(chat) { model ->
      source.replies.value = mapOf(chat.id to LiveReply.Writing(Uuid.random(), ReplyKind.Reply, ReplyText("Once", "")))
      assertEquals(ChatRowStatus.Writing, model.rows { it.single().status != null }.single().status)

      val failed =
        LiveReply.Failed(Uuid.random(), ReplyKind.Reply, ReplyFailure.Refused, testConnection(), logId = null)
      source.replies.value = mapOf(chat.id to failed)
      assertEquals(ChatRowStatus.Failed, model.rows { it.single().status != ChatRowStatus.Writing }.single().status)
    }
  }

  @Test
  fun newTokensOfARunningReplyDoNotRebuildTheRows() {
    val chat = chat(LatestText(MessageRole.User, "Hi", position = 1))
    val messageId = Uuid.random()

    rowsOf(chat) { model ->
      source.replies.value = mapOf(chat.id to LiveReply.Writing(messageId, ReplyKind.Reply, ReplyText("Once", "")))
      model.rows { it.single().status == ChatRowStatus.Writing }
      val builtWhileWriting = picturesMade

      fun writing(text: String) = mapOf(chat.id to LiveReply.Writing(messageId, ReplyKind.Reply, ReplyText(text, "")))
      source.replies.value = writing("Once upon")
      source.replies.value = writing("Once upon a time")
      source.chats.value = listOf(chat.copy(title = "Wren again"))
      model.rows { it.single().title == "Wren again" }

      assertEquals(builtWhileWriting + 1, picturesMade)
    }
  }

  @Test
  fun aDraftTakesTheExcerptsLineFoldedAndKeepsTheStatusAndTime() {
    val chat = chat(LatestText(MessageRole.User, "Hi", position = 1), state = SwipeState.Failed)

    rowsOf(chat) { model ->
      typed(chat.id, "  Half\n a   thought ")

      val row = model.rows { it.single().excerpt is ChatRowExcerpt.Draft }.single()
      assertEquals(drafted("Half a thought"), row.excerpt)
      assertEquals(ChatRowStatus.Failed, row.status)
      assertEquals(chat.activeAt, row.activeAt)
    }
  }

  @Test
  fun aDraftTakesTheLineOfAChatWithNoMessages() = rowsOf(chat(null)) { model ->
    val id = model.rows().single().id
    typed(id, "First words")

    val excerpt = model.rows { it.single().excerpt != ChatRowExcerpt.NoMessages }.single().excerpt
    assertEquals(drafted("First words"), excerpt)
  }

  @Test
  fun aDraftIsCutAsTheExcerptIs() = rowsOf(chat(null)) { model ->
    val id = model.rows().single().id
    typed(id, "a".repeat(EXCERPT_GRAPHEME_CLUSTERS + 50))

    val draft = model.rows { it.single().excerpt is ChatRowExcerpt.Draft }.single().excerpt
    assertEquals(drafted("a".repeat(EXCERPT_GRAPHEME_CLUSTERS)), draft)
  }

  @Test
  fun aComposerHoldingOnlyWhiteSpaceShowsTheExcerpt() {
    val chat = chat(LatestText(MessageRole.Character, "Welcome in.", position = 0))

    rowsOf(chat) { model ->
      typed(chat.id, "Hm")
      model.rows { it.single().excerpt is ChatRowExcerpt.Draft }
      typed(chat.id, " \n ")

      val excerpt = model.rows { it.single().excerpt !is ChatRowExcerpt.Draft }.single().excerpt
      assertEquals(ChatRowExcerpt.Said(listOf(ExcerptPart.Words("Welcome in.")), false), excerpt)
    }
  }

  @Test
  fun theDraftGoesWhenSentAndReturnsWhenASendPutsItBack() {
    val chat = chat(LatestText(MessageRole.Character, "Welcome in.", position = 0))

    rowsOf(chat) { model ->
      typed(chat.id, "Shall we?")
      model.rows { it.single().excerpt == drafted("Shall we?") }

      drafts.clear(chat.id)
      Snapshot.sendApplyNotifications()
      model.rows { it.single().excerpt is ChatRowExcerpt.Said }

      drafts.putBack(chat.id, "Shall we?")
      Snapshot.sendApplyNotifications()
      assertEquals(drafted("Shall we?"), model.rows { it.single().excerpt is ChatRowExcerpt.Draft }.single().excerpt)
    }
  }

  @Test
  fun aDraftOnlyShowsOnItsOwnChat() {
    val drafting = chat(LatestText(MessageRole.User, "Hi", position = 1))
    val other = chat(LatestText(MessageRole.Character, "Welcome in.", position = 0))

    rowsOf(drafting, other) { model ->
      typed(drafting.id, "Only here")

      val rows = model.rows { rows -> rows.any { it.excerpt is ChatRowExcerpt.Draft } }
      val welcome = ChatRowExcerpt.Said(listOf(ExcerptPart.Words("Welcome in.")), byUser = false)
      assertEquals(listOf(drafted("Only here"), welcome), rows.map { it.excerpt })
    }
  }

  @Test
  fun aDeletedChatsRowGoesWithItsDraft() {
    val deleted = chat(LatestText(MessageRole.User, "Hi", position = 1))
    val kept = chat(LatestText(MessageRole.Character, "Welcome in.", position = 0))

    rowsOf(deleted, kept) { model ->
      typed(deleted.id, "Never sent")
      model.rows { rows -> rows.any { it.excerpt == drafted("Never sent") } }

      source.chats.value = listOf(kept)

      val rows = model.rows { it.size == 1 }
      assertEquals(listOf(kept.id), rows.map { it.id })
      assertEquals(ChatRowExcerpt.Said(listOf(ExcerptPart.Words("Welcome in.")), byUser = false), rows.single().excerpt)
    }
  }

  @Test
  fun typingADraftDoesNotRebuildTheRows() {
    val chat = chat(LatestText(MessageRole.User, "Hi", position = 1))

    rowsOf(chat) { model ->
      model.rows()
      val builtBeforeTyping = picturesMade

      typed(chat.id, "O")
      typed(chat.id, "Once")
      typed(chat.id, "Once upon")
      model.rows { it.single().excerpt == drafted("Once upon") }

      assertEquals(builtBeforeTyping, picturesMade)
    }
  }
}

private class FakeChatList : ChatListSource {
  override val chats = MutableStateFlow(emptyList<ChatSummary>())
  override val characters = MutableStateFlow(emptyList<CharacterSummary>())
  override val replies = MutableStateFlow(emptyMap<Uuid, LiveReply>())
  override val finishedOrFailed = emptyFlow<Uuid>()
  val earlier = mutableMapOf<Pair<Uuid, Long>, LatestText>()

  override suspend fun textBefore(chatId: Uuid, position: Long): LatestText? = earlier[chatId to position]

  override fun search(query: ChatSearchQuery): Flow<List<ChatSearchHit>> = flowOf(emptyList())
}
