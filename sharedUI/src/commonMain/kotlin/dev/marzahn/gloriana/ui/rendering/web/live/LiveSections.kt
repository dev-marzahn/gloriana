package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalViewConfiguration
import dev.marzahn.gloriana.ui.rendering.blocks.BlockStates
import dev.marzahn.gloriana.ui.rendering.blocks.DETAIL_KEY
import dev.marzahn.gloriana.ui.rendering.blocks.WebDetails
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal class LiveSections(details: WebDetails, states: BlockStates) {
  val choices = details.choices(states)
  val tree by lazy { details.withChoices(choices) }
  private val kinds = details.kinds
  private val toggleDisplayed = states::toggleDisplayed
  val hasSections = kinds.isNotEmpty()

  fun label(id: String): String? = kinds[id]?.summary

  fun toggle(id: String, open: Boolean): Boolean {
    val kind = kinds[id] ?: return false
    toggleDisplayed(kind, open)
    return true
  }
}

class SectionInput internal constructor(
  internal val latest: State<LiveSections>,
  internal val toggles: SectionToggles,
) {
  internal val initial = latest.value.choices
}

internal val LiveWebRequest.sectionToggles: SectionToggles? get() = sections?.toggles

@Composable
internal fun <R : Any> LiveWebRequest.rememberSectionTaps(
  renderer: R?,
  evaluate: suspend R.(String) -> String?,
): SectionTaps? {
  val input = sections
  if (renderer == null || input == null) return null
  val current by input.latest
  val density = environment.density
  val config = LocalViewConfiguration.current
  val scope = rememberCoroutineScope()
  val taps = remember(renderer, density, config, input) {
    SectionTaps(
      scope, density, config.touchSlop, config.longPressTimeoutMillis,
      evaluate = { renderer.evaluate(it) },
      repeatChoice = { id, open -> current.toggle(id, open) && current.choices[id] == !open },
      toggles = input.toggles,
    )
  }
  LaunchedEffect(taps) {
    var previous = input.initial
    snapshotFlow { current.choices }.collect { choices ->
      val changes = choices.filter { (id, open) -> previous[id] != open }
      if (changes.isNotEmpty()) taps.applyChoices(changes)
      previous = choices
    }
  }
  return taps
}

internal class SectionHit(val id: String, val open: Boolean, private val shrinkCssPx: Float) {
  fun closingShrinkPx(density: Float): Int? = (shrinkCssPx * density).roundToInt().takeIf { open && it > 0 }

  companion object {
    private const val SAMPLE_FIELDS = 3
    private val OPEN_BY_STATE = mapOf("1" to true, "0" to false)

    fun parse(sample: String?): SectionHit? {
      val (state, shrink, id) = sample?.split('|', limit = SAMPLE_FIELDS)?.takeIf { it.size == SAMPLE_FIELDS }
        ?: return null
      return OPEN_BY_STATE[state]?.let { open -> SectionHit(id, open, shrink.toFloatOrNull() ?: 0f) }
    }
  }
}

internal class SectionTap internal constructor(private val hit: Deferred<String?>, private val density: Float) {
  val decided: Boolean get() = hit.isCompleted

  val section: SectionHit? get() = hit.knownHit()

  fun closingShrinkPx(): Int? = section?.closingShrinkPx(density)

  fun whenDecided(action: () -> Unit) {
    hit.invokeOnCompletion { action() }
  }
}

internal fun sectionHitScript(node: String): String = """
  (() => {
    const node = $node;
    if (!node || node.closest('a[href],button,input,select,textarea')) return '';
    const row = node.closest('details[$DETAIL_KEY]>summary:first-of-type');
    if (!row) return '';
    const d = row.parentElement;
    let shrink = 0;
    if (d.open) {
      const open = d.getBoundingClientRect();
      const closed = d.cloneNode(true);
      closed.removeAttribute('open');
      closed.style.cssText += ';position:absolute;visibility:hidden;margin:0;box-sizing:border-box;width:' + open.width + 'px';
      d.after(closed);
      shrink = Math.max(0, open.height - closed.getBoundingClientRect().height);
      closed.remove();
    }
    document.querySelectorAll('details[data-gloriana-tapped]').forEach(x => x.removeAttribute('data-gloriana-tapped'));
    d.setAttribute('data-gloriana-tapped', '');
    return (d.open ? '1' : '0') + '|' + shrink + '|' + d.getAttribute('$DETAIL_KEY');
  })()
"""

@OptIn(ExperimentalCoroutinesApi::class)
private fun Deferred<String?>.knownHit(): SectionHit? =
  if (isCompleted && !isCancelled) SectionHit.parse(getCompleted()) else null

internal class SectionTaps(
  private val scope: CoroutineScope,
  private val density: Float,
  private val slop: Float,
  private val timeout: Long,
  private val evaluate: suspend (String) -> String?,
  private val repeatChoice: (String, Boolean) -> Boolean,
  private val toggles: SectionToggles,
) {
  private var down = Offset.Zero
  private var started = 0L
  private var hit: Deferred<String?>? = null
  private var lastTap: Pair<String, Boolean>? = null

  fun start(position: Offset, time: Long) {
    cancel()
    down = position
    started = time
    hit = sampleAt(position)
  }

  fun activateFocused() = commit(sample("document.activeElement"))

  fun activateAt(position: Offset, dispatch: () -> Boolean): Boolean {
    val pending = sampleAt(position)
    val handled = dispatch()
    if (handled) commit(pending, skipNativeToggle = false) else pending.cancel()
    return handled
  }

  private fun sampleAt(position: Offset) =
    sample("document.elementFromPoint(${position.x / density},${position.y / density})")

  private fun sample(node: String): Deferred<String?> =
    scope.async(start = CoroutineStart.UNDISPATCHED) { evaluate(sectionHitScript(node)) }

  fun move(position: Offset) {
    if ((position - down).getDistance() > slop) cancel()
  }

  fun cancel() {
    hit?.cancel()
    hit = null
  }

  fun finish(position: Offset, time: Long): SectionTap? {
    move(position)
    val pending = hit ?: return null
    hit = null
    val held = time - started >= timeout
    if (held) pending.cancel() else commit(pending)
    val beside = pending.isCompleted && pending.knownHit() == null
    return if (held || beside) null else SectionTap(pending, density)
  }

  private fun commit(pending: Deferred<String?>, skipNativeToggle: Boolean = true) {
    scope.launch {
      val hit = SectionHit.parse(pending.await()) ?: return@launch
      toggles.toggled()
      lastTap = if (skipNativeToggle) hit.id to !hit.open else null
      if (repeatChoice(hit.id, hit.open)) applyChoices(mapOf(hit.id to !hit.open))
    }
  }

  suspend fun applyChoices(changes: Map<String, Boolean>) {
    val updates = changes.entries.joinToString("\n") { (id, open) ->
      val skipNativeToggle = if (lastTap == id to open) ":not([data-gloriana-tapped])" else ""
      "document.querySelectorAll('details[$DETAIL_KEY=\"$id\"]$skipNativeToggle').forEach(d => d.open = $open);"
    }
    lastTap = null
    toggles.toggled()
    evaluate("(() => { $updates })()")
  }
}
