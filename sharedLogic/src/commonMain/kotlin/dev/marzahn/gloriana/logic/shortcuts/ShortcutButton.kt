package dev.marzahn.gloriana.logic.shortcuts

import kotlin.uuid.Uuid

const val SHORTCUT_LABEL_MAX_CHARACTERS = 40

private val lineBreaks = Regex("\\s*\\R\\s*")

data class ShortcutFields(val label: String, val text: String) {
  val textOnOneLine: String get() = text.trim().replace(lineBreaks, " ")

  val refusals: Set<ShortcutRefusal>
    get() = buildSet {
      val label = label.trim()
      if (label.isEmpty()) add(ShortcutRefusal.EmptyLabel)
      if (label.characterCount() > SHORTCUT_LABEL_MAX_CHARACTERS) add(ShortcutRefusal.LongLabel)
      if (text.isEmpty()) add(ShortcutRefusal.EmptyText)
    }

  fun normalised(): ShortcutFields = copy(label = label.trim())

  companion object {
    val Blank = ShortcutFields(label = "", text = "")
  }
}

fun String.characterCount(): Int = count { !it.isLowSurrogate() }

data class ShortcutButton(val id: Uuid, val fields: ShortcutFields)

enum class ShortcutRefusal { EmptyLabel, LongLabel, EmptyText }

sealed interface ShortcutSaveResult {
  data class Saved(val id: Uuid) : ShortcutSaveResult

  data class Refused(val refusals: Set<ShortcutRefusal>) : ShortcutSaveResult

  data object Gone : ShortcutSaveResult

  data object StorageFull : ShortcutSaveResult

  data object Failed : ShortcutSaveResult
}

enum class ShortcutDeleteResult { Deleted, Gone, Failed }
