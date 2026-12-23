package dev.marzahn.gloriana.ui.components

import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.logic.tags.TagWithCount
import dev.marzahn.gloriana.logic.tags.tagsWithCounts
import dev.marzahn.gloriana.ui.state.WhileCollected
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

sealed interface KnownTags {
  val loadedTags: List<TagWithCount>? get() = (this as? Loaded)?.tags

  data object Loading : KnownTags

  data class Loaded(val tags: List<TagWithCount>) : KnownTags

  data object CouldNotLoad : KnownTags
}

fun TagRepository.knownTagsIn(scope: CoroutineScope): StateFlow<KnownTags> = tagsWithCounts()
  .map<List<TagWithCount>, KnownTags>(KnownTags::Loaded)
  .fallingBackTo(KnownTags.CouldNotLoad)
  .stateIn(scope, WhileCollected, KnownTags.Loading)
