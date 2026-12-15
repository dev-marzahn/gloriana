package dev.marzahn.gloriana.logic.lorebook

import dev.marzahn.gloriana.logic.characters.CardLorebookStore
import dev.marzahn.gloriana.logic.lorebook.file.CardLorebookFiles
import dev.marzahn.gloriana.logic.lorebook.storage.AttachmentRows
import dev.marzahn.gloriana.logic.lorebook.storage.AttachmentWrites
import dev.marzahn.gloriana.logic.lorebook.storage.ChatLorebookForks
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookLinkRemovals
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookLinkSaves
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookWrites
import dev.marzahn.gloriana.logic.lorebook.storage.TimedStateWrites
import dev.marzahn.gloriana.logic.storage.ChatLorebookFork
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.LorebookLinkRemoval
import org.koin.dsl.bind
import org.koin.dsl.module

val lorebookModule = module {
  single { get<GlorianaDatabase>().lorebookDao() }
  single { get<GlorianaDatabase>().lorebookAttachmentDao() }
  single { get<GlorianaDatabase>().lorebookTimedStateDao() }
  single { AttachTargets(get(), get(), get()) }
  single { LorebookWrites(get(), get(), get(), get(), get(), get(), get()) }
  single { AttachmentRows(get(), get(), get(), get()) }
  single { AttachmentWrites(get(), get(), get()) }
  single { TimedStateWrites(get(), get(), get(), get(), get()) }
  single { LorebookLinkRemovals(get(), get(), get(), get()) } bind LorebookLinkRemoval::class
  single { ChatLorebookForks(get()) } bind ChatLorebookFork::class
  single { LorebookLinkSaves(get()) }
  single { LorebookRepository(get(), get(), get(), get(), get(), get()) }
  single { LorebookLinks(get()) }
  single { LorebookExport(get(), get()) }
  single { CardLorebooks(get(), get()) }
  single { CardLorebookFiles(get(), get(), get(), get(), get(), get(), get()) } bind CardLorebookStore::class
  single { get<GlorianaDatabase>().lorebookPlacesDao() }
  single { LorebookPlacesReads(get()) }
  single { LorebookTimedStates(get(), get()) }
}
