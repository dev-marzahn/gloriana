package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.images.ImageLoading
import dev.marzahn.gloriana.logic.rendering.storage.BlockKind
import dev.marzahn.gloriana.logic.rendering.storage.BlockStateRepository
import dev.marzahn.gloriana.logic.rendering.storage.ChatScriptsAllowed
import dev.marzahn.gloriana.logic.rendering.storage.RenderingTier
import dev.marzahn.gloriana.logic.rendering.storage.TierOverrideRepository
import dev.marzahn.gloriana.logic.settings.JavaScriptLevel
import dev.marzahn.gloriana.logic.settings.JavaScriptLevels
import dev.marzahn.gloriana.logic.testing.HANG_LIMIT
import dev.marzahn.gloriana.ui.rendering.web.snapshots.JavaScriptPolicy
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StoredChatDisplayTest {
  @Test
  fun aChatPageIsDrawnWithTheDisplayChoicesStoredForIt() = LiveLibrary.use { library ->
    runBlocking {
      val koin = library.koin
      val chatId = library.startedChat()
      val greetingId = koin.get<ChatRepository>().messages(chatId).first().first().id
      val overrides = koin.get<TierOverrideRepository>()
      overrides.setChatOverride(chatId, RenderingTier.Web)
      overrides.setMessageOverride(chatId, greetingId, RenderingTier.Native)
      val reasoningRevision = koin.get<BlockStateRepository>().setOpen(chatId, BlockKind.Reasoning, open = true)
      assertNull(koin.get<JavaScriptLevels>().choose(JavaScriptLevel.ChatAfterFirstScript))
      koin.get<ChatScriptsAllowed>().setAllowed(chatId, allowed = true)
      koin.get<ImageLoading>().allow(true)

      val display = withTimeout(HANG_LIMIT) {
        koin.get<ChatPageSource>().of(chatId)
          .filterIsInstance<ChatPageState.Shown>()
          .map { it.page.display }
          .first { it.javaScript.gateAllowed }
      }

      assertEquals(
        ChatDisplayState(
          chatOverride = RenderingTier.Web,
          messageOverrides = mapOf(greetingId to RenderingTier.Native),
          javaScript = JavaScriptPolicy(
            level = JavaScriptLevel.ChatAfterFirstScript,
            chatScriptsAllowed = true,
            gateAllowed = true,
          ),
          blockStates = mapOf(BlockKind.Reasoning to true),
          loadImages = true,
          blockRevisions = mapOf(BlockKind.Reasoning to reasoningRevision),
        ),
        display,
      )
    }
  }
}
