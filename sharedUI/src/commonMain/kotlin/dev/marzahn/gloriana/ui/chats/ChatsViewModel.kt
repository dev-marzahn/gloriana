package dev.marzahn.gloriana.ui.chats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.CharacterSummary
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.ChatSummary
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlin.time.Instant
import kotlin.uuid.Uuid

sealed interface ChatRowLine {
  data object Writing : ChatRowLine

  data object Failed : ChatRowLine

  data object NoConnection : ChatRowLine

  data object Unfinished : ChatRowLine

  data class Latest(val text: String, val byUser: Boolean) : ChatRowLine

  data object Empty : ChatRowLine
}

sealed interface ChatRowPicture {
  data class Of(val characterId: Uuid, val name: String, val avatarPath: String?) : ChatRowPicture

  data object CharacterDeleted : ChatRowPicture
}

data class ChatRow(
  val id: Uuid,
  val title: String,
  val picture: ChatRowPicture,
  val line: ChatRowLine,
  val activeAt: Instant,
)

sealed interface ChatsState {
  data object Loading : ChatsState

  data object CouldNotLoad : ChatsState

  data class Loaded(val rows: List<ChatRow>) : ChatsState
}

class ChatsViewModel(
  private val chats: ChatRepository,
  private val characters: CharacterRepository,
  private val replies: ReplyWriter,
  private val assets: AssetFiles,
) : ViewModel() {
  private val attempt = MutableStateFlow(0)

  @OptIn(ExperimentalCoroutinesApi::class)
  val state: StateFlow<ChatsState> = attempt.flatMapLatest {
    combine(chats.chats(), characters.characters(), replies.replies) { listed, library, live ->
      val byId = library.associateBy { it.id }
      listed.map { it.row(byId, live[it.id]) }
    }
      .map<List<ChatRow>, ChatsState>(ChatsState::Loaded)
      .onStart { emit(ChatsState.Loading) }
      .catch { emit(ChatsState.CouldNotLoad) }
  }.stateIn(viewModelScope, WhileCollected, ChatsState.Loading)

  fun retry() {
    attempt.value++
  }

  private fun ChatSummary.row(library: Map<Uuid, CharacterSummary>, live: LiveReply?): ChatRow {
    val character = characterId?.let(library::get)
    val picture = character
      ?.let { ChatRowPicture.Of(it.id, it.name, it.avatar?.let(assets::pathOf)) }
      ?: ChatRowPicture.CharacterDeleted
    return ChatRow(id, character?.name ?: title, picture, line(live), activeAt)
  }

  private fun ChatSummary.line(live: LiveReply?): ChatRowLine {
    val shown = latest
    return when {
      live is LiveReply.Writing -> ChatRowLine.Writing
      live is LiveReply.Failed || shown?.state == SwipeState.Failed -> ChatRowLine.Failed
      connectionId == null -> ChatRowLine.NoConnection
      live is LiveReply.Unfinished || shown?.state == SwipeState.Unfinished -> ChatRowLine.Unfinished
      shown == null -> ChatRowLine.Empty
      else -> ChatRowLine.Latest(shown.text, byUser = shown.role == MessageRole.User)
    }
  }
}
