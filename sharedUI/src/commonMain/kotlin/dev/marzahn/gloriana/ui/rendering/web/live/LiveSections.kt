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
  targeting: TapTargeting,
  evaluate: suspend R.(String) -> String?,
): SectionTaps? {
  val input = sections
  if (renderer == null || input == null) return null
  val current by input.latest
  val density = environment.density
  val config = LocalViewConfiguration.current
  val scope = rememberCoroutineScope()
  val taps = remember(renderer, density, config, input, targeting) {
    SectionTaps(
      scope, density, config.touchSlop, config.longPressTimeoutMillis,
      evaluate = { renderer.evaluate(it) },
      repeatChoice = { id, open -> current.toggle(id, open) && current.choices[id] == !open },
      toggles = input.toggles,
      targeting = targeting,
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

internal sealed class SectionHit(val id: String, val open: Boolean) {
  class Opening(id: String) : SectionHit(id, open = false)

  class Closing(id: String, private val closedPageCssPx: Float) : SectionHit(id, open = true) {
    fun closedPagePx(density: Float): Int = PageExtent.devicePx(closedPageCssPx, density)
  }

  companion object {
    private const val SAMPLE_FIELDS = 3

    fun parse(sample: String?): SectionHit? {
      val (state, closedPage, id) = sample?.split('|', limit = SAMPLE_FIELDS)?.takeIf { it.size == SAMPLE_FIELDS }
        ?: return null
      return when (state) {
        "0" -> Opening(id)
        "1" -> PageExtent.cssPx(closedPage)?.let { Closing(id, it) }
        else -> null
      }
    }
  }
}

internal class SectionTap internal constructor(private val hit: Deferred<String?>, private val density: Float) {
  val decided: Boolean get() = hit.isCompleted

  val section: SectionHit? get() = hit.knownHit()

  fun closedPagePx(): Int? = (section as? SectionHit.Closing)?.closedPagePx(density)

  fun whenDecided(action: () -> Unit) {
    hit.invokeOnCompletion { action() }
  }
}

internal object SectionTapScripts {
  const val TAPPED = "data-gloriana-tapped"
  private const val OPEN_AT_PRESS = "glorianaOpenAtPress"
  private const val SECTION = "details[$DETAIL_KEY]"
  private const val SUMMARY = "$SECTION>summary:first-of-type"
  private const val MARK_TAPPED =
    "document.querySelectorAll('details[$TAPPED]').forEach(x => x.removeAttribute('$TAPPED')); d.setAttribute('$TAPPED', '');"

  fun press(node: String): String = """
    (() => {
      const node = $node;
      if (!node || node.closest('a[href],button,input,select,textarea')) return '';
      const row = node.closest('$SUMMARY');
      if (!row) {
        document.querySelectorAll('$SECTION').forEach(x => { x.$OPEN_AT_PRESS = x.open; });
        return '';
      }
      const d = row.parentElement;
      const key = d.getAttribute('$DETAIL_KEY');
      const shrinkOf = x => {
        const open = x.getBoundingClientRect();
        const closed = x.cloneNode(true);
        closed.removeAttribute('open');
        closed.style.cssText += ';position:absolute;visibility:hidden;margin:0;box-sizing:border-box;width:' + open.width + 'px';
        x.after(closed);
        const shrink = Math.max(0, open.height - closed.getBoundingClientRect().height);
        closed.remove();
        return shrink;
      };
      const closedPageOf = () => {
        const closing = [...document.querySelectorAll('$SECTION')].filter(x => x.open && x.getAttribute('$DETAIL_KEY') === key);
        const outermost = closing.filter(x => !closing.some(other => other !== x && other.contains(x)));
        return Math.max(0, ${PageExtent.CSS_PX} - outermost.reduce((sum, x) => sum + shrinkOf(x), 0));
      };
      const closedPage = d.open ? closedPageOf() : 0;
      $MARK_TAPPED
      return (d.open ? '1' : '0') + '|' + closedPage + '|' + key;
    })()
  """

  val retarget: String = """
    (() => {
      const row = document.activeElement && document.activeElement.closest('$SUMMARY');
      const d = row && row.parentElement;
      const was = d ? d.$OPEN_AT_PRESS : undefined;
      document.querySelectorAll('$SECTION').forEach(x => { delete x.$OPEN_AT_PRESS; });
      if (was === undefined || was === d.open) return '';
      $MARK_TAPPED
      return (was ? '1' : '0') + '|0|' + d.getAttribute('$DETAIL_KEY');
    })()
  """

  fun showsTapped(open: Boolean): String = """
    (() => {
      const d = document.querySelector('details[$TAPPED]');
      if (!d) return 'false';
      const moving = document.getAnimations().some(a => a instanceof CSSTransition && a.effect?.target?.closest?.('details'));
      return String(d.open === $open && !moving);
    })()
  """

  fun apply(changes: Map<String, Boolean>, toggledByThePage: Pair<String, Boolean>?): String {
    val updates = changes.entries.joinToString("\n") { (id, open) ->
      val skipTheTapped = if (toggledByThePage == id to open) ":not([$TAPPED])" else ""
      "document.querySelectorAll('details[$DETAIL_KEY=\"$id\"]$skipTheTapped').forEach(d => d.open = $open);"
    }
    return "(() => { $updates })()"
  }
}

internal fun interface PageDrawn {
  suspend fun await()
}

internal sealed interface TapTargeting {
  data object UnderThePointer : TapTargeting

  class RetargetedByThePage(val releaseDrawn: PageDrawn) : TapTargeting
}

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
  private val targeting: TapTargeting,
) {
  private var down = Offset.Zero
  private var started = 0L
  private var hit: Deferred<String?>? = null
  private var lastTap: Pair<String, Boolean>? = null

  fun start(position: Offset, time: Long): Deferred<String?> {
    cancel()
    down = position
    started = time
    return sampleAt(position).also { hit = it }
  }

  fun activateFocused(deliverKey: () -> Unit) {
    val pending = sample("document.activeElement")
    pending.invokeOnCompletion { deliverKey() }
    commit(pending)
  }

  fun activateAt(position: Offset, dispatch: () -> Boolean): Boolean {
    val pending = sampleAt(position)
    val handled = dispatch()
    if (handled) commit(pending, skipNativeToggle = false) else pending.cancel()
    return handled
  }

  private fun sampleAt(position: Offset) =
    sample("document.elementFromPoint(${position.x / density},${position.y / density})")

  private fun sample(node: String): Deferred<String?> =
    scope.async(start = CoroutineStart.UNDISPATCHED) { evaluate(SectionTapScripts.press(node)) }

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
      val hit = SectionHit.parse(pending.await()) ?: sectionThePageToggledInstead() ?: return@launch
      toggles.toggled()
      lastTap = if (skipNativeToggle) hit.id to !hit.open else null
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
    toggles.toggled()
    evaluate(script)
  }
}
