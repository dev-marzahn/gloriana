package dev.marzahn.gloriana.logic.lorebook

import dev.marzahn.gloriana.logic.characters.CardLorebookStore
import dev.marzahn.gloriana.logic.characters.CharacterLookup
import dev.marzahn.gloriana.logic.chat.ChatLookup
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.lorebook.file.CardLorebookFiles
import dev.marzahn.gloriana.logic.lorebook.storage.AttachmentWrites
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookWrites
import dev.marzahn.gloriana.logic.personas.PersonaLookup
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory

internal fun GlorianaDatabase.cardLorebookStore(
  clock: UpdatedAtClock,
  faults: Faults,
  personas: PersonaLookup,
): CardLorebookStore {
  val dao = lorebookDao()
  val attachments = lorebookAttachmentDao()
  val targets = AttachTargets(CharacterLookup(characterDao()), personas, ChatLookup(chatDao()))
  return CardLorebookFiles(
    this,
    dao,
    attachments,
    LorebookWrites(this, dao, attachments, lorebookTimedStateDao(), clock, faults),
    AttachmentWrites(this, dao, attachments, targets, clock, Tombstones(this, clock)),
    UuidV7IdFactory,
  )
}
