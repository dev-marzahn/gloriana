package dev.marzahn.gloriana.ui.regexscripts

import dev.marzahn.gloriana.logic.regexscripts.RegexPlacement
import dev.marzahn.gloriana.logic.regexscripts.RegexTiming
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.regex_placement_lorebooks
import dev.marzahn.gloriana.ui.resources.regex_placement_reasoning
import dev.marzahn.gloriana.ui.resources.regex_placement_replies
import dev.marzahn.gloriana.ui.resources.regex_placement_slash
import dev.marzahn.gloriana.ui.resources.regex_placement_slash_hint
import dev.marzahn.gloriana.ui.resources.regex_placement_user
import dev.marzahn.gloriana.ui.state.DraftEdit
import org.jetbrains.compose.resources.StringResource
import kotlin.uuid.Uuid

internal val RegexPlacementOrder: List<RegexPlacement> = listOf(
  RegexPlacement.UserInput,
  RegexPlacement.AiOutput,
  RegexPlacement.Reasoning,
  RegexPlacement.WorldInfo,
  RegexPlacement.SlashCommand,
)

internal val RegexPlacement.label: StringResource
  get() = when (this) {
    RegexPlacement.UserInput -> Res.string.regex_placement_user
    RegexPlacement.AiOutput -> Res.string.regex_placement_replies
    RegexPlacement.Reasoning -> Res.string.regex_placement_reasoning
    RegexPlacement.WorldInfo -> Res.string.regex_placement_lorebooks
    RegexPlacement.SlashCommand -> Res.string.regex_placement_slash
  }

internal val RegexPlacement.hint: StringResource?
  get() = when (this) {
    RegexPlacement.SlashCommand -> Res.string.regex_placement_slash_hint
    else -> null
  }

fun blankRegexScript(id: Uuid): RegexScript = RegexScript(
  id = id,
  scriptName = "",
  findRegex = "",
  replaceString = "",
  placement = listOf(RegexPlacement.AiOutput.code),
  disabled = false,
  markdownOnly = RegexTiming.Display.markdownOnly,
  promptOnly = RegexTiming.Display.promptOnly,
  runOnEdit = RegexTiming.Display.runOnEdit,
)

fun RegexScript.withTiming(timing: RegexTiming): RegexScript = copy(
  markdownOnly = timing.markdownOnly,
  promptOnly = timing.promptOnly,
  runOnEdit = timing.runOnEdit,
)

internal fun RegexScript.runningOn(where: RegexPlacement, runs: Boolean): RegexScript = when {
  !runs -> copy(placement = placement.filterNot { it == where.code })
  where.code in placement -> this
  else -> copy(placement = placement + where.code)
}

sealed interface RegexSetEdit : DraftEdit<RegexSet> {
  data class SetName(val text: String) : RegexSetEdit {
    override fun applied(to: RegexSet) = to.copy(name = text)

    override fun replaces(earlier: DraftEdit<RegexSet>) = earlier is SetName
  }

  data class SetScriptOn(val scriptId: Uuid, val on: Boolean) : RegexSetEdit {
    override fun applied(to: RegexSet) = to.withScript(scriptId) { it.copy(disabled = !on) }
  }

  data class SetScript(val script: RegexScript) : RegexSetEdit {
    override fun applied(to: RegexSet) = to.withScript(script.id) { script }

    override fun replaces(earlier: DraftEdit<RegexSet>) = earlier is SetScript && earlier.script.id == script.id
  }

  data class AddScript(val scriptId: Uuid) : RegexSetEdit {
    override fun applied(to: RegexSet): RegexSet =
      if (to.scripts.any { it.id == scriptId }) to else to.copy(scripts = to.scripts + blankRegexScript(scriptId))
  }

  data class AppendScripts(val scripts: List<RegexScript>) : RegexSetEdit {
    override fun applied(to: RegexSet): RegexSet {
      val existing = to.scripts.mapTo(HashSet(), RegexScript::id)
      val added = scripts.filter { it.id !in existing }
      return if (added.isEmpty()) to else to.copy(scripts = to.scripts + added)
    }
  }

  data class DeleteScript(val scriptId: Uuid) : RegexSetEdit {
    override fun applied(to: RegexSet) = to.copy(scripts = to.scripts.filterNot { it.id == scriptId })
  }

  data class ReorderScripts(val orderedIds: List<Uuid>) : RegexSetEdit {
    override fun applied(to: RegexSet): RegexSet {
      val byId = to.scripts.associateBy(RegexScript::id)
      val reordered = orderedIds.mapNotNull(byId::get)
      return if (reordered.size == to.scripts.size) to.copy(scripts = reordered) else to
    }
  }
}

private fun RegexSet.withScript(id: Uuid, change: (RegexScript) -> RegexScript): RegexSet =
  copy(scripts = scripts.map { script -> if (script.id == id) change(script) else script })

val RegexSet.scriptsOn: Int get() = scripts.count { !it.disabled }

val RegexTiming.isPermanent: Boolean
  get() = this == RegexTiming.Receive || this == RegexTiming.ReceiveAndEdit
