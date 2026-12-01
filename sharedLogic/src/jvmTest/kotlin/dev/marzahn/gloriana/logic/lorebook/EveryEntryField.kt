package dev.marzahn.gloriana.logic.lorebook

import dev.marzahn.gloriana.logic.lorebook.file.FileExtras
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

fun everyEntryFieldSet() = LorebookEntryFields(
  keys = listOf("harbor", "/dock(s)?/i"),
  secondaryKeys = listOf("night", "fog"),
  comment = "The harbor",
  content = "Fog rolls over the docks.",
  constant = true,
  vectorized = true,
  selective = false,
  keyLogic = KeyLogic.NotAll,
  addMemo = false,
  order = 250,
  position = EntryPosition.Outlet,
  disabled = true,
  ignoreBudget = true,
  excludeRecursion = true,
  preventRecursion = true,
  delayUntilRecursion = 3,
  alsoScans = ScanSource.entries.toSet(),
  probability = 40,
  useProbability = false,
  depth = 7,
  role = DepthRole.Assistant,
  outletName = "harbor-outlet",
  group = "places",
  groupOverride = true,
  groupWeight = 60,
  useGroupScoring = true,
  scanDepth = 5,
  caseSensitive = false,
  matchWholeWords = true,
  automationId = "tide",
  sticky = 2,
  cooldown = 4,
  delay = 1,
  characterFilter = CharacterFilter(names = listOf("Ada"), tags = listOf("sailor"), exclude = true),
  triggers = listOf("normal", "continue"),
)

fun everyFieldLorebook(name: String = "Harbor town") = Lorebook(
  id = UuidV7IdFactory.newId(),
  name = name,
  global = false,
  entries = listOf(
    LorebookEntry(UuidV7IdFactory.newId(), everyEntryFieldSet()),
    LorebookEntry(UuidV7IdFactory.newId(), LorebookEntryFields(keys = listOf("lighthouse"), comment = "Light")),
    LorebookEntry(
      UuidV7IdFactory.newId(),
      LorebookEntryFields(keys = listOf("pier"), position = EntryPosition.AtDepth),
    ),
  ),
)

internal fun Lorebook.withExtras(
  format: FileExtras,
  entryExtra: Pair<String, String>,
  bookExtra: Pair<String, String>,
) = copy(
  entries = entries.map { entry -> entry.copy(fields = entry.fields.copy(extra = jsonOf(format, entryExtra))) },
  extra = jsonOf(format, bookExtra),
)

private fun jsonOf(format: FileExtras, pair: Pair<String, String>) =
  JsonObject(format.keeping(mapOf(pair.first to JsonPrimitive(pair.second))))

fun Lorebook.entryFields() = entries.map { it.fields }
