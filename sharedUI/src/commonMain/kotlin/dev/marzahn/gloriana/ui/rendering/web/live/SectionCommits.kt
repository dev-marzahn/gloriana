package dev.marzahn.gloriana.ui.rendering.web.live

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.launch

internal class SectionCommits(
  private val scope: CoroutineScope,
  private val evaluate: suspend (String) -> String?,
  private val repeatChoice: (String, Boolean) -> Boolean,
  private val toggles: SectionToggles,
  private val targeting: TapTargeting,
  private val onApply: suspend (apply: suspend () -> Unit) -> Unit,
) {
  private var lastTap: Pair<String, Boolean>? = null

  fun commit(
    pending: Deferred<String?>,
    nativeToggled: Boolean,
    onNoRetarget: () -> Unit = {},
  ) {
    scope.launch {
      val direct = SectionHit.parse(pending.await())
      val hit = direct ?: sectionThePageToggledInstead()
      if (hit == null) {
        onNoRetarget()
        return@launch
      }
      toggles.toggled()
      lastTap = if (nativeToggled) hit.id to !hit.open else null
      if (repeatChoice(hit.id, hit.open)) applyChoices(mapOf(hit.id to !hit.open))
    }
  }

  private suspend fun sectionThePageToggledInstead(): SectionHit? = when (targeting) {
    TapTargeting.UnderThePointer -> null
    is TapTargeting.RetargetedByThePage -> {
      targeting.releaseDrawn.await()
      SectionHit.parse(evaluate(SectionTapScripts.retarget))
    }
  }

  suspend fun applyChoices(changes: Map<String, Boolean>) {
    val script = SectionTapScripts.apply(changes, toggledByThePage = lastTap)
    lastTap = null
    onApply {
      toggles.toggled()
      val _ = evaluate(script)
    }
  }
}
