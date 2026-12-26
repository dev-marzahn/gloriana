package dev.marzahn.gloriana.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.OverlayScene
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope

interface WideDialogRoute : NavKey

private object WideDialogOverlayMetadata {
  private val key = WideDialogOverlayMetadata::class.qualifiedName ?: "WideDialogOverlayMetadata"
  val entryMetadata: Map<String, Any> = mapOf(key to this)

  fun matches(entry: NavEntry<*>): Boolean = entry.metadata[key] === this
}

internal fun decorateWideDialogOverlay(
  stack: List<KeyedEntry>,
  decorateScreen: (depth: Int, item: KeyedEntry) -> NavEntry<NavKey>,
): List<NavEntry<NavKey>> = stack.mapIndexed { depth, item ->
  if (item.key is WideDialogRoute) {
    NavEntry(
      key = item.key,
      contentKey = item.entry.contentKey,
      metadata = item.entry.metadata + WideDialogOverlayMetadata.entryMetadata,
      content = { item.entry.Content() },
    )
  } else {
    decorateScreen(depth, item)
  }
}

internal object WideDialogSceneStrategy : SceneStrategy<NavKey> {
  override fun SceneStrategyScope<NavKey>.calculateScene(entries: List<NavEntry<NavKey>>): Scene<NavKey>? =
    entries.lastOrNull()
      ?.takeIf(WideDialogOverlayMetadata::matches)
      ?.let { WideDialogOverlayScene(it, overlaidEntries = entries.dropLast(1)) }
}

private data class WideDialogOverlayScene(
  private val entry: NavEntry<NavKey>,
  override val overlaidEntries: List<NavEntry<NavKey>>,
) : OverlayScene<NavKey> {
  override val key: Any = entry.contentKey
  override val entries: List<NavEntry<NavKey>> = listOf(entry)
  override val previousEntries: List<NavEntry<NavKey>> = overlaidEntries
  override val content: @Composable () -> Unit = { entry.Content() }
}
