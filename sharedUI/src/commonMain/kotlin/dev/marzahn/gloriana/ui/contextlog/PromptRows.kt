package dev.marzahn.gloriana.ui.contextlog

import dev.marzahn.gloriana.logic.connection.api.SectionRole
import dev.marzahn.gloriana.logic.contextlog.CharacterPart
import dev.marzahn.gloriana.logic.contextlog.LogOrigin
import dev.marzahn.gloriana.logic.contextlog.LoggedSection
import dev.marzahn.gloriana.logic.template.ejs.EjsError
import dev.marzahn.gloriana.logic.tokens.TokenCount
import dev.marzahn.gloriana.logic.tokens.summed
import org.jetbrains.compose.resources.DrawableResource

private const val BLOCK_GAP = "\n\n"

internal sealed interface PromptRow {
  val count: TokenCount

  data class Section(
    val origin: LogOrigin.Placed,
    val role: SectionRole,
    val text: String,
    override val count: TokenCount,
    val ejsErrors: List<EjsError>,
  ) : PromptRow

  data class History(val messages: List<LoggedSection>) : PromptRow {
    override val count: TokenCount get() = messages.map { it.count }.summed()
  }
}

internal class OriginLine(val icon: DrawableResource, val text: String)

internal fun promptRows(sections: List<LoggedSection>): List<PromptRow> =
  sections.fold(emptyList()) { rows, section -> rows.adding(section) }

private fun List<PromptRow>.adding(section: LoggedSection): List<PromptRow> {
  val last = lastOrNull()
  return when (val origin = section.origin) {
    is LogOrigin.FromChat -> when (last) {
      is PromptRow.History -> dropLast(1) + PromptRow.History(last.messages + section)
      else -> this + PromptRow.History(listOf(section))
    }
    is LogOrigin.Placed -> if (last is PromptRow.Section && last.joins(origin)) {
      dropLast(1) + last.joinedWith(section)
    } else {
      this + PromptRow.Section(origin, section.role, section.text, section.count, section.ejsErrors)
    }
  }
}

private fun PromptRow.Section.joins(next: LogOrigin.Placed) = origin == ExampleMessages && next == ExampleMessages

private fun PromptRow.Section.joinedWith(next: LoggedSection) = copy(
  text = text + BLOCK_GAP + next.text,
  count = listOf(count, next.count).summed(),
  ejsErrors = ejsErrors + next.ejsErrors,
)

private val ExampleMessages = LogOrigin.Character(CharacterPart.ExampleMessages)
