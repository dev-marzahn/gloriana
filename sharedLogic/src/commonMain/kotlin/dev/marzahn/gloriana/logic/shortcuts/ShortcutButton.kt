package dev.marzahn.gloriana.logic.shortcuts

import kotlin.uuid.Uuid

const val SHORTCUT_LABEL_MAX_CHARACTERS = 40

private val lineBreaks = Regex("""\s*\R\s*""")

data class ShortcutFields(val label: String, val text: String, val caretOffset: Int? = null) {
  val textOnOneLine: String get() = text.trim().replace(lineBreaks, " ")

  val caretIndex: Int
    get() = text.storedCaretOffset(caretOffset)?.let(text::codeUnitIndexAt) ?: text.length

  val refusals: Set<ShortcutRefusal>
    get() = buildSet {
      val label = label.trim()
      if (label.isEmpty()) add(ShortcutRefusal.EmptyLabel)
      if (label.characterCount() > SHORTCUT_LABEL_MAX_CHARACTERS) add(ShortcutRefusal.LongLabel)
      if (text.isEmpty()) add(ShortcutRefusal.EmptyText)
    }

  fun normalised(): ShortcutFields = copy(
    label = label.trim(),
    caretOffset = text.storedCaretOffset(caretOffset),
  )

  companion object {
    val Blank = ShortcutFields(label = "", text = "")
  }
}

fun String.characterCount(): Int = count { !it.isLowSurrogate() }

fun String.storedCaretOffset(characterOffset: Int?): Int? = characterOffset?.takeIf { it in 0 until characterCount() }

fun String.characterOffsetAt(codeUnitIndex: Int): Int {
  val end = codeUnitIndex.coerceIn(0, length)
  var characters = 0
  for (index in 0 until end) {
    if (!this[index].isLowSurrogate()) characters++
  }
  return characters
}

fun String.codeUnitIndexAt(characterOffset: Int): Int {
  if (characterOffset <= 0) return 0
  var seen = 0
  var index = 0
  while (index < length && seen < characterOffset) {
    val pair = this[index].isHighSurrogate() && index + 1 < length && this[index + 1].isLowSurrogate()
    index += if (pair) 2 else 1
    seen++
  }
  return index
}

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
