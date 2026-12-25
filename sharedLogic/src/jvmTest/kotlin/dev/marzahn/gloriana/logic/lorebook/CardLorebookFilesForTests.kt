package dev.marzahn.gloriana.logic.lorebook

import dev.marzahn.gloriana.logic.characters.CardLorebookStore
import dev.marzahn.gloriana.logic.chat.ChatLookup
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.lorebook.file.CardLorebookFiles
import dev.marzahn.gloriana.logic.lorebook.storage.AttachmentWrites
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookWrites
import dev.marzahn.gloriana.logic.personas.PersonaLookup
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.storage.attachmentRows
import dev.marzahn.gloriana.logic.storage.characterLookup
import dev.marzahn.gloriana.logic.storage.lorebookLinkRemoval
import dev.marzahn.gloriana.logic.storage.tagLinkStore

internal fun GlorianaDatabase.lorebookWrites(clock: UpdatedAtClock, faults: Faults = Faults.None): LorebookWrites =
  LorebookWrites(this, lorebookDao(), lorebookLinkRemoval(clock), clock, faults, tagLinkStore(clock))

internal fun GlorianaDatabase.cardLorebookStore(
  clock: UpdatedAtClock,
  faults: Faults,
  personas: PersonaLookup,
): CardLorebookStore {
  val targets = AttachTargets(characterLookup(clock), personas, ChatLookup(chatDao()))
  return CardLorebookFiles(
    this,
    lorebookAttachmentDao(),
    lorebookWrites(clock, faults),
    AttachmentWrites(this, attachmentRows(clock), targets),
    characterLookup(clock),
    UuidV7IdFactory,
  )
}
