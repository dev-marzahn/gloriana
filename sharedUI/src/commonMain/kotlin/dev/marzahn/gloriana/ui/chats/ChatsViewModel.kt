package dev.marzahn.gloriana.ui.chats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.characters.CharacterSummary
import dev.marzahn.gloriana.logic.chat.ChatSummary
import dev.marzahn.gloriana.logic.chat.LatestText
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import kotlin.time.Instant
import kotlin.uuid.Uuid

sealed interface ChatRowExcerpt {
  data class Said(val parts: List<ExcerptPart>, val byUser: Boolean) : ChatRowExcerpt

  data object NoMessages : ChatRowExcerpt

  data class Draft(val parts: List<ExcerptPart>) : ChatRowExcerpt
}

enum class ChatRowStatus { Writing, Failed, NoConnection, Unfinished }

sealed interface ChatRowPicture {
  data class Of(val characterId: Uuid, val name: String, val avatarPath: String?) : ChatRowPicture

  data object CharacterDeleted : ChatRowPicture
}

data class ChatRow(
  val id: Uuid,
  val title: String,
  val picture: ChatRowPicture,
  val excerpt: ChatRowExcerpt,
  val status: ChatRowStatus?,
  val activeAt: Instant,
)

sealed interface ChatsState {
  data object Loading : ChatsState

  data object CouldNotLoad : ChatsState

  data class Loaded(val rows: List<ChatRow>) : ChatsState
}

internal fun ChatSummary.status(live: ChatRowStatus?): ChatRowStatus? {
  val shown = latest?.state
  return when {
    live == ChatRowStatus.Writing -> ChatRowStatus.Writing
    live == ChatRowStatus.Failed || shown == SwipeState.Failed -> ChatRowStatus.Failed
    connectionId == null -> ChatRowStatus.NoConnection
    live == ChatRowStatus.Unfinished || shown == SwipeState.Unfinished -> ChatRowStatus.Unfinished
    else -> null
  }
}

private fun LiveReply.status(): ChatRowStatus = when (this) {
  is LiveReply.Writing -> ChatRowStatus.Writing
  is LiveReply.Failed -> ChatRowStatus.Failed
  is LiveReply.Unfinished -> ChatRowStatus.Unfinished
}

class ChatsViewModel(
  private val source: ChatListSource,
  private val assets: AssetFiles,
  drafts: ChatDrafts,
) : ViewModel() {
  private val attempt = MutableStateFlow(0)

  private val liveStatuses = source.replies
    .map { live -> live.mapValues { (_, reply) -> reply.status() } }
    .distinctUntilChanged()

  @OptIn(ExperimentalCoroutinesApi::class)
  private val draftExcerpts = drafts.unsent.mapLatest { texts ->
    withContext(Dispatchers.Default) { texts.mapValues { (_, text) -> excerptOf(text) } }
  }

  private val listedRows = combine(source.chats, source.characters, liveStatuses) { listed, library, live ->
    val byId = library.associateBy { it.id }
    val pictures = listed.map { it.picture(byId) }
    val excerpts = withContext(Dispatchers.Default) { listed.map { it.excerpt() } }
    listed.mapIndexed { index, chat ->
      ChatRow(chat.id, chat.title, pictures[index], excerpts[index], chat.status(live[chat.id]), chat.activeAt)
    }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  val state: StateFlow<ChatsState> = attempt.flatMapLatest {
    combine(listedRows, draftExcerpts) { rows, drafts ->
      rows.map { row -> drafts[row.id]?.let { row.copy(excerpt = ChatRowExcerpt.Draft(it)) } ?: row }
    }
      .map<List<ChatRow>, ChatsState>(ChatsState::Loaded)
      .onStart { emit(ChatsState.Loading) }
      .catch { emit(ChatsState.CouldNotLoad) }
  }.stateIn(viewModelScope, WhileCollected, ChatsState.Loading)

  fun retry() {
    attempt.value++
  }

  private fun ChatSummary.picture(library: Map<Uuid, CharacterSummary>): ChatRowPicture =
    characterId?.let(library::get)
      ?.let { ChatRowPicture.Of(it.id, it.name, it.avatar?.let(assets::pathOf)) }
      ?: ChatRowPicture.CharacterDeleted

  private suspend fun ChatSummary.excerpt(): ChatRowExcerpt {
    var said: LatestText? = latestText
    while (said != null) {
      val parts = excerptOf(said.text)
      if (parts.isNotEmpty()) return ChatRowExcerpt.Said(parts, byUser = said.role == MessageRole.User)
      said = source.textBefore(id, said.position)
    }
    return ChatRowExcerpt.NoMessages
  }
}
