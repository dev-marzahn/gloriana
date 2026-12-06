package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.storage.ChatSnippetRemoval
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.MessageSnippetChanges
import dev.marzahn.gloriana.logic.storage.SummaryConnectionOnDelete
import dev.marzahn.gloriana.logic.summary.storage.ChatSnippetRemovals
import dev.marzahn.gloriana.logic.summary.storage.SnippetStaleness
import dev.marzahn.gloriana.logic.summary.storage.SnippetWrites
import org.koin.dsl.bind
import org.koin.dsl.module

val summaryModule = module {
  single { get<GlorianaDatabase>().snippetDao() }
  single { ChatSnippetRemovals(get(), get()) } bind ChatSnippetRemoval::class
  single { SnippetStaleness(get(), get(), get()) } bind MessageSnippetChanges::class
  single { SummarySettingsStore(get(), get(), get()) } bind SummaryConnectionOnDelete::class
  single { SnippetWrites(get(), get(), get(), get()) }
  single { SnippetRepository(get(), get(), get(), get(), get()) }
}
