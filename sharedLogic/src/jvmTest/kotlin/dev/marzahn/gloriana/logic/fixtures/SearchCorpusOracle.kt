package dev.marzahn.gloriana.logic.fixtures

import java.text.Normalizer
import java.util.Locale

private val COMBINING_MARKS = Regex("\\p{Mn}+")
private val WHITESPACE = Regex("\\s+")

class SearchCorpusOracle(
  private val manifest: SearchCorpusManifest,
  cards: List<GeneratedCardEntry>,
  private val chats: List<SearchChatSpec>,
) {
  private val characters: List<IndexedCharacter>

  init {
    val spotlightByName = manifest.spotlightCharacters.associateBy { it.name }
    val lastChattedByCharacter = chats.groupBy { it.character }
      .mapValues { (_, list) -> list.maxOf { it.lastMessageEpochMs } }
    characters = cards.mapIndexed { index, card ->
      val spotlight = spotlightByName[card.name]
      IndexedCharacter(
        name = card.name,
        creator = card.creator,
        description = card.description,
        creatorNotes = card.creatorNotes,
        tags = card.tags,
        hasEmbeddedLorebook = card.hasEmbeddedLorebook,
        folder = spotlight?.folder,
        favourite = spotlight?.favourite ?: false,
        addedOrder = spotlight?.addedOrder ?: (index + 1),
        lastChattedEpochMs = lastChattedByCharacter[card.name],
      )
    }
  }

  fun evaluate(query: ExpectedSearchQuery): List<String> = when (query.kind) {
    "characters" -> evaluateCharacters(query)
    "personas" -> evaluatePersonas(query)
    "lorebooks" -> evaluateLorebooks(query)
    "chats" -> evaluateChats(query)
    else -> error("Unknown query kind ${query.kind}")
  }

  private fun evaluateCharacters(query: ExpectedSearchQuery): List<String> {
    val tokens = tokenize(query.query)
    val filtered = characters.filter { ch ->
      matchesTokens(tokens, listOf(ch.name, ch.creator, ch.description, ch.creatorNotes) + ch.tags) &&
        matchesFolder(ch.folder, query.folderPath) &&
        (!query.favouritesOnly || ch.favourite) &&
        matchesTags(ch.tags, query.includeTags, query.excludeTags) &&
        (!query.hasLorebook || ch.hasEmbeddedLorebook)
    }
    return sortCharacters(filtered, query.sort).map { it.name }
  }

  private fun evaluatePersonas(query: ExpectedSearchQuery): List<String> {
    val tokens = tokenize(query.query)
    return manifest.personas.filter { p ->
      matchesTokens(tokens, listOf(p.name, p.title, p.description) + p.tags) &&
        matchesFolder(p.folder, query.folderPath) &&
        (!query.favouritesOnly || p.favourite) &&
        matchesTags(p.tags, query.includeTags, query.excludeTags)
    }.sortedBy { it.name }.map { it.name }
  }

  private fun evaluateLorebooks(query: ExpectedSearchQuery): List<String> {
    val tokens = tokenize(query.query)
    return manifest.lorebooks.filter { lb ->
      matchesTokens(tokens, listOf(lb.name, lb.key, lb.content) + lb.tags) &&
        matchesFolder(lb.folder, query.folderPath) &&
        (!query.favouritesOnly || lb.favourite) &&
        matchesTags(lb.tags, query.includeTags, query.excludeTags)
    }.sortedBy { it.name }.map { it.name }
  }

  private fun evaluateChats(query: ExpectedSearchQuery): List<String> {
    val tokens = tokenize(query.query)
    return chats.filter { chat ->
      val fields = listOfNotNull(chat.title, chat.character, chat.summary)
      matchesTokens(tokens, fields) &&
        (query.characterName == null || chat.character == query.characterName)
    }.sortedBy { it.title }.map { it.title }
  }

  private fun sortCharacters(list: List<IndexedCharacter>, sort: String?): List<IndexedCharacter> = when (sort) {
    null, "name" -> list.sortedBy { it.name }
    "dateAddedDesc" -> list.sortedWith(compareByDescending<IndexedCharacter> { it.addedOrder }.thenBy { it.name })
    "lastChattedDesc" -> list.sortedWith(
      compareByDescending<IndexedCharacter> { it.lastChattedEpochMs != null }
        .thenByDescending { it.lastChattedEpochMs ?: Long.MIN_VALUE }
        .thenBy { it.name },
    )
    else -> error("Unknown character sort $sort")
  }

  private fun matchesTokens(tokens: List<String>, fields: List<String>): Boolean {
    if (tokens.isEmpty()) return true
    val foldedFields = fields.map(::foldText)
    return tokens.all { token -> foldedFields.any { field -> token in field } }
  }

  private fun matchesFolder(itemFolder: String?, queryFolder: String?): Boolean =
    queryFolder == null || (itemFolder != null && (itemFolder == queryFolder || itemFolder.startsWith("$queryFolder/")))

  private fun matchesTags(
    itemTags: List<String>,
    includeTags: List<String>,
    excludeTags: List<String>,
  ): Boolean {
    val folded = itemTags.map(::foldText).toSet()
    val includesOk = includeTags.all { foldText(it) in folded }
    val excludesOk = excludeTags.none { foldText(it) in folded }
    return includesOk && excludesOk
  }

  private fun tokenize(query: String): List<String> =
    query.trim().takeIf { it.isNotEmpty() }?.split(WHITESPACE)?.map(::foldText).orEmpty()

  private fun foldText(text: String): String =
    COMBINING_MARKS.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "").lowercase(Locale.ROOT)

  private data class IndexedCharacter(
    val name: String,
    val creator: String,
    val description: String,
    val creatorNotes: String,
    val tags: List<String>,
    val hasEmbeddedLorebook: Boolean,
    val folder: String?,
    val favourite: Boolean,
    val addedOrder: Int,
    val lastChattedEpochMs: Long?,
  )
}
