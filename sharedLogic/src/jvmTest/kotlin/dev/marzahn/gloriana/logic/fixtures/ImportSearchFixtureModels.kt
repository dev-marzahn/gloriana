package dev.marzahn.gloriana.logic.fixtures

import kotlinx.serialization.Serializable

@Serializable
data class SillyTavernFixtureManifest(
  val sillyTavernVersion: String,
  val counts: SillyTavernFixtureCounts,
  val markers: SillyTavernFixtureMarkers,
  val presetWithSamplers: SillyTavernSamplerPreset,
  val tags: Map<String, String>,
  val characterTags: Map<String, List<String>>,
  val lorebookTagFilters: List<LorebookTagFilterExpectation>,
  val chats: List<SillyTavernChatExpectation>,
  val skippedFiles: List<String>,
)

@Serializable
data class SillyTavernFixtureCounts(
  val characters: Int,
  val personas: Int,
  val lorebooks: Int,
  val presets: Int,
  val regexSets: Int,
  val regexScripts: Int,
  val chats: Int,
  val skippedGroupChats: Int,
  val skippedOrphanChats: Int,
  val skippedThemes: Int,
  val skippedSettings: Int,
  val skippedSecrets: Int,
)

@Serializable
data class SillyTavernFixtureMarkers(
  val proxyUrl: String,
  val proxyPassword: String,
  val customUrl: String,
  val customHeaders: String,
  val customBody: String,
  val customExcludeBody: String,
  val secretKeyOpenAi: String,
  val secretKeyClaude: String,
) {
  val all: List<String>
    get() = listOf(
      proxyUrl,
      proxyPassword,
      customUrl,
      customHeaders,
      customBody,
      customExcludeBody,
      secretKeyOpenAi,
      secretKeyClaude,
    )
}

@Serializable
data class SillyTavernSamplerPreset(
  val file: String,
  val temperature: Double,
  val topP: Double,
  val topK: Int,
  val frequencyPenalty: Double,
  val presencePenalty: Double,
  val seed: Long,
)

@Serializable
data class LorebookTagFilterExpectation(
  val file: String,
  val comment: String,
  val exclude: Boolean,
  val tagIds: List<String>,
  val expectedTagNames: List<String>,
)

@Serializable
data class SillyTavernChatExpectation(
  val character: String,
  val file: String,
  val messageCount: Int,
)

@Serializable
data class TavoExportsFixtureManifest(
  val counts: TavoExportsCounts,
  val files: List<TavoExportFileEntry>,
)

@Serializable
data class TavoExportsCounts(
  val characters: Int,
  val lorebooks: Int,
  val presets: Int,
  val regexSets: Int,
  val skipped: Int,
)

@Serializable
data class TavoExportFileEntry(
  val file: String,
  val kind: String,
  val name: String,
)

@Serializable
data class Bulk500Manifest(
  val count: Int,
  val zipFileName: String,
)

@Serializable
data class SearchCorpusManifest(
  val counts: SearchCorpusCounts,
  val fillerEmbeddedLorebook: FillerEmbeddedLorebookSpec,
  val folders: List<SearchFolderSpec>,
  val spotlightCharacters: List<SpotlightCharacterSpec>,
  val personas: List<SearchPersonaSpec>,
  val lorebooks: List<SearchLorebookSpec>,
  val spotlightChats: List<SearchChatSpec>,
  val expectedQueries: List<ExpectedSearchQuery>,
)

@Serializable
data class FillerEmbeddedLorebookSpec(
  val every: Int,
  val namePrefix: String,
  val contentPrefix: String,
)

@Serializable
data class SearchCorpusCounts(
  val spotlightCharacters: Int,
  val fillerCharacters: Int,
  val totalCharacters: Int,
  val personas: Int,
  val lorebooks: Int,
  val spotlightChats: Int,
  val fillerChats: Int,
  val totalChats: Int,
  val fillerChatsWithSummary: Int,
  val fillerChatsWithoutSummary: Int,
)

@Serializable
data class SearchFolderSpec(
  val path: String,
  val parent: String? = null,
)

@Serializable
data class SpotlightCharacterSpec(
  val name: String,
  val creator: String,
  val description: String,
  val creatorNotes: String,
  val tags: List<String>,
  val embeddedLorebook: String? = null,
  val folder: String? = null,
  val favourite: Boolean,
  val addedOrder: Int,
)

@Serializable
data class SearchPersonaSpec(
  val name: String,
  val avatarFile: String,
  val title: String,
  val description: String,
  val tags: List<String>,
  val folder: String? = null,
  val favourite: Boolean,
)

@Serializable
data class SearchLorebookSpec(
  val name: String,
  val file: String,
  val key: String,
  val content: String,
  val tags: List<String>,
  val folder: String? = null,
  val favourite: Boolean,
)

@Serializable
data class SearchChatSpec(
  val title: String,
  val character: String,
  val summary: String? = null,
  val lastMessageEpochMs: Long,
)

@Serializable
data class ExpectedSearchQuery(
  val id: String,
  val kind: String,
  val query: String,
  val includeTags: List<String> = emptyList(),
  val excludeTags: List<String> = emptyList(),
  val folderPath: String? = null,
  val favouritesOnly: Boolean = false,
  val hasLorebook: Boolean = false,
  val characterName: String? = null,
  val sort: String? = null,
  val expectedNames: List<String>,
)
