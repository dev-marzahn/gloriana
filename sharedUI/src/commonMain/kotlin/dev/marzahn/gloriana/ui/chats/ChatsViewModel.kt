package dev.marzahn.gloriana.ui.chats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.characters.CharacterSummary
import dev.marzahn.gloriana.logic.chat.ChatSummary
import dev.marzahn.gloriana.logic.chat.LatestText
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.search.ChatSearchHit
import dev.marzahn.gloriana.logic.search.ChatSearchQuery
import dev.marzahn.gloriana.logic.storage.nameThenIdComparator
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val SEARCH_DEBOUNCE_MS = 150L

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

sealed interface ChatMatch {
  data class Summary(val text: String) : ChatMatch

  data class Character(val name: String) : ChatMatch
}

sealed interface ChatNoMatchReason {
  data class WithCharacterAndQuery(val character: ChatFilterCharacter, val query: String) : ChatNoMatchReason

  data class QueryOnly(val query: String) : ChatNoMatchReason

  data class CharacterOnly(val character: ChatFilterCharacter) : ChatNoMatchReason
}

data class ChatFilterCharacter(
  val id: Uuid,
  val name: String,
  val avatarPath: String?,
  val chatCount: Int,
)

data class ChatRow(
  val id: Uuid,
  val title: String,
  val picture: ChatRowPicture,
  val excerpt: ChatRowExcerpt,
  val status: ChatRowStatus?,
  val activeAt: Instant,
  val match: ChatMatch? = null,
)

sealed interface ChatsState {
  data object Loading : ChatsState

  data object CouldNotLoad : ChatsState

  data class Loaded(
    val rows: List<ChatRow>,
    val totalChats: Int = rows.size,
    val searchText: String = "",
    val activeQuery: String = "",
    val filterCharacter: ChatFilterCharacter? = null,
    val filterCharacters: List<ChatFilterCharacter> = emptyList(),
    val searching: Boolean = false,
    val searchFailed: Boolean = false,
  ) : ChatsState {
    val isSearchingOrFiltering: Boolean get() = searchText.isNotBlank() || filterCharacter != null

    val noMatchReason: ChatNoMatchReason?
      get() {
        val settledEmpty = !searching && !searchFailed && rows.isEmpty()
        if (!isSearchingOrFiltering || !settledEmpty) return null
        val query = searchText.trim()
        val character = filterCharacter
        return when {
          character != null && query.isNotEmpty() -> ChatNoMatchReason.WithCharacterAndQuery(character, query)
          query.isNotEmpty() -> ChatNoMatchReason.QueryOnly(query)
          character != null -> ChatNoMatchReason.CharacterOnly(character)
          else -> null
        }
      }
  }
}

private sealed interface ChatSearchOutcome {
  data object Idle : ChatSearchOutcome

  data object Searching : ChatSearchOutcome

  data class Results(val queryText: String, val hits: List<ChatSearchHit>) : ChatSearchOutcome

  data object Failed : ChatSearchOutcome
}

private data class ListedChats(
  val rows: List<ChatRow>,
  val filterCharacters: List<ChatFilterCharacter>,
)

private data class SearchInput(
  val rawText: String,
  val debouncedText: String,
  val characterId: Uuid?,
)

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

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class ChatsViewModel(
  private val source: ChatListSource,
  private val assets: AssetFiles,
  drafts: ChatDrafts,
) : ViewModel() {
  private val attempt = MutableStateFlow(0)
  private val searchAttempt = MutableStateFlow(0)
  private val searchText = MutableStateFlow("")
  private val filterCharacterId = MutableStateFlow<Uuid?>(null)

  private val debouncedText: Flow<String> = searchText
    .map { it.trim() }
    .debounce { text -> if (text.isEmpty()) 0L else SEARCH_DEBOUNCE_MS }
    .distinctUntilChanged()

  private val liveStatuses = source.replies
    .map { live -> live.mapValues { (_, reply) -> reply.status() } }
    .distinctUntilChanged()

  private val draftExcerpts = drafts.unsent.mapLatest { texts ->
    withContext(Dispatchers.Default) { texts.mapValues { (_, text) -> excerptOf(text) } }
  }

  private val listedChats = combine(source.chats, source.characters, liveStatuses) { listed, library, live ->
    val byId = library.associateBy { it.id }
    val pictures = listed.map { it.picture(byId) }
    val excerpts = withContext(Dispatchers.Default) { listed.map { it.excerpt() } }
    val rows = listed.mapIndexed { index, chat ->
      ChatRow(chat.id, chat.title, pictures[index], excerpts[index], chat.status(live[chat.id]), chat.activeAt)
    }
    val filterCharacters = pictures.filterIsInstance<ChatRowPicture.Of>()
      .groupBy { it.characterId }
      .values
      .map { group ->
        val first = group.first()
        ChatFilterCharacter(first.characterId, first.name, first.avatarPath, group.size)
      }
      .sortedWith(nameThenIdComparator(ChatFilterCharacter::name, ChatFilterCharacter::id))
    ListedChats(rows, filterCharacters)
  }

  private val availableFilterCharacterIds: Flow<Set<Uuid>> = combine(
    source.chats,
    source.characters,
  ) { listed, library ->
    val libraryIds = library.mapTo(hashSetOf(), CharacterSummary::id)
    listed.mapNotNullTo(hashSetOf()) { chat -> chat.characterId?.takeIf { it in libraryIds } }
  }.distinctUntilChanged()

  private val resolvedFilterCharacterId: Flow<Uuid?> = combine(
    filterCharacterId,
    availableFilterCharacterIds,
  ) { selectedId, availableIds ->
    selectedId?.takeIf { it in availableIds }
  }.distinctUntilChanged()

  private val searchInput: Flow<SearchInput> = combine(
    searchText,
    debouncedText,
    resolvedFilterCharacterId,
    ::SearchInput,
  )

  private val searchOutcome: Flow<ChatSearchOutcome> = combine(
    debouncedText,
    resolvedFilterCharacterId,
    searchAttempt,
  ) { queryText, characterId, _ ->
    ChatSearchQuery(text = queryText, characterId = characterId)
  }.flatMapLatest { query ->
    if (query.text.isEmpty() && query.characterId == null) {
      flowOf(ChatSearchOutcome.Idle)
    } else {
      source.search(query)
        .map<List<ChatSearchHit>, ChatSearchOutcome> { ChatSearchOutcome.Results(query.text, it) }
        .onStart { emit(ChatSearchOutcome.Searching) }
        .fallingBackTo(ChatSearchOutcome.Failed)
    }
  }

  private val listedWithDrafts = combine(listedChats, draftExcerpts) { listed, drafts ->
    listed.copy(
      rows = listed.rows.map { row -> drafts[row.id]?.let { row.copy(excerpt = ChatRowExcerpt.Draft(it)) } ?: row },
    )
  }

  val state: StateFlow<ChatsState> = attempt.flatMapLatest {
    combine(listedWithDrafts, searchInput, searchOutcome, ::Triple)
      .runningFold<Triple<ListedChats, SearchInput, ChatSearchOutcome>, ChatsState>(ChatsState.Loading) { prev, next ->
        val previousRows = (prev as? ChatsState.Loaded)?.rows.orEmpty()
        buildLoadedState(next.first, next.second, next.third, previousRows)
      }
      .fallingBackTo(ChatsState.CouldNotLoad)
  }.stateIn(viewModelScope, WhileCollected, ChatsState.Loading)

  fun retry() {
    attempt.value++
  }

  fun setSearchText(text: String) {
    searchText.value = text
  }

  fun setFilterCharacter(characterId: Uuid?) {
    filterCharacterId.value = characterId
  }

  fun retrySearch() {
    searchAttempt.value++
  }

  fun resetOnReselect() {
    searchText.value = ""
    filterCharacterId.value = null
  }

  private fun buildLoadedState(
    listed: ListedChats,
    input: SearchInput,
    outcome: ChatSearchOutcome,
    previousRows: List<ChatRow>,
  ): ChatsState.Loaded {
    val rowsById = listed.rows.associateBy { it.id }
    val filterCharacter = input.characterId?.let { id -> listed.filterCharacters.firstOrNull { it.id == id } }
    val rawActive = input.rawText.isNotBlank() || filterCharacter != null
    val displayedRows = when {
      !rawActive -> listed.rows
      outcome is ChatSearchOutcome.Results -> outcome.hits.mapNotNull { hit ->
        rowsById[hit.chat.id]?.copy(match = hit.toChatMatch())
      }
      outcome is ChatSearchOutcome.Searching -> previousRows.filter { it.id in rowsById }
      outcome is ChatSearchOutcome.Failed -> previousRows.filter { it.id in rowsById }
      else -> listed.rows
    }
    val activeQuery = when (outcome) {
      is ChatSearchOutcome.Results -> outcome.queryText
      else -> input.debouncedText
    }
    return ChatsState.Loaded(
      rows = displayedRows,
      totalChats = listed.rows.size,
      searchText = input.rawText,
      activeQuery = activeQuery,
      filterCharacter = filterCharacter,
      filterCharacters = listed.filterCharacters,
      searching = rawActive && outcome is ChatSearchOutcome.Searching,
      searchFailed = rawActive && outcome is ChatSearchOutcome.Failed,
    )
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

private fun ChatSearchHit.toChatMatch(): ChatMatch? {
  val summary = matchedSummaryText
  val character = matchedCharacterName
  return when {
    !summary.isNullOrBlank() -> ChatMatch.Summary(summary)
    !character.isNullOrBlank() -> ChatMatch.Character(character)
    else -> null
  }
}
