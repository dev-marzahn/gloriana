package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.lorebook.DepthRole
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.activation.FiredEntry
import dev.marzahn.gloriana.logic.presets.LoreMarker

private const val AUTHORS_NOTE_DEPTH = 4
private val authorsNoteRole = DepthRole.System

internal class LoreInChat(
  val depth: Int,
  val role: DepthRole,
  val injection: Injection,
  val entries: List<FiredEntry>,
  val text: String,
)

internal class FiredLore(fired: List<FiredEntry>) {
  private val placed = fired.filter { it.content.isNotEmpty() }.ascendingOrderLatestFiredFirst()

  fun atMarker(marker: LoreMarker): String = at(marker.position).joinedLines()

  fun examplesTop(): List<FiredEntry> = at(EntryPosition.ExamplesTop).asReversed()

  fun examplesBottom(): List<FiredEntry> = at(EntryPosition.ExamplesBottom)

  fun inChat(): List<LoreInChat> = listOfNotNull(authorsNote()) + atDepth()

  private fun authorsNote(): LoreInChat? {
    val top = at(EntryPosition.AuthorsNoteTop)
    val bottom = at(EntryPosition.AuthorsNoteBottom)
    val text = (top.joinedLines() + "\n\n" + bottom.joinedLines()).trim()
    return text.takeIf(String::isNotEmpty)?.let {
      LoreInChat(AUTHORS_NOTE_DEPTH, authorsNoteRole, Injection.AuthorsNote, top + bottom, it)
    }
  }

  private fun atDepth(): List<LoreInChat> = at(EntryPosition.AtDepth)
    .filter { it.depth >= 0 }
    .groupBy { it.depth to it.role }
    .map { (place, entries) ->
      LoreInChat(place.first, place.second, Injection.Lorebook, entries, entries.joinedLines().trim())
    }

  private fun at(position: EntryPosition): List<FiredEntry> = placed.filter { it.position == position }
}

internal fun List<FiredEntry>.ascendingOrderLatestFiredFirst(): List<FiredEntry> =
  sortedByDescending { it.order }.asReversed()

private fun List<FiredEntry>.joinedLines(): String = joinToString("\n") { it.content }

private val LoreMarker.position: EntryPosition
  get() = when (this) {
    LoreMarker.BeforeCharacter -> EntryPosition.BeforeCharacter
    LoreMarker.AfterCharacter -> EntryPosition.AfterCharacter
  }
