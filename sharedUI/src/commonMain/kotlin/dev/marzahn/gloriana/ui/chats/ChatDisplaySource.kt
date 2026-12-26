package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.images.ImageLoading
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import dev.marzahn.gloriana.logic.rendering.storage.BlockStateRepository
import dev.marzahn.gloriana.logic.rendering.storage.TierOverrideRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.uuid.Uuid

internal class ChatDisplaySource(
  private val javaScript: JavaScriptPolicySource,
  private val tierOverrides: TierOverrideRepository,
  private val blockStates: BlockStateRepository,
  private val regexSets: RegexSetRepository,
  private val imageLoading: ImageLoading,
) {
  fun of(chatId: Uuid): Flow<ChatDisplayState> {
    val overrides = combine(
      tierOverrides.observeChatOverride(chatId).fallingBackTo(null),
      tierOverrides.observeMessageOverrides(chatId).fallingBackTo(emptyMap()),
      ::Pair,
    )
    return combine(
      overrides,
      javaScript.of(chatId),
      blockStates.observeStored(chatId).fallingBackTo(emptyMap()),
      regexSets.observeForChat(chatId).fallingBackTo(emptyList()).distinctUntilChanged(),
      imageLoading.allowed.fallingBackTo(false),
    ) { (chatOverride, messageOverrides), jsPolicy, blocks, sets, loadsImages ->
      ChatDisplayState(
        chatOverride, messageOverrides, jsPolicy, blocks.mapValues { it.value.open }, sets, loadsImages,
        blockRevisions = blocks.mapValues { it.value.updatedAt },
      )
    }
  }
}
