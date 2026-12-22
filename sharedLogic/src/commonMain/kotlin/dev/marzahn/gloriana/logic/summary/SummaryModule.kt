package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.storage.ChatSnippetRemoval
import dev.marzahn.gloriana.logic.storage.ConnectionChoice
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.MessageSnippetChanges
import dev.marzahn.gloriana.logic.storage.SummaryConnectionChoice
import dev.marzahn.gloriana.logic.summary.storage.ChatSnippetRemovals
import dev.marzahn.gloriana.logic.summary.storage.SnippetStaleness
import dev.marzahn.gloriana.logic.summary.storage.SnippetWrites
import org.koin.dsl.bind
import org.koin.dsl.binds
import org.koin.dsl.module

val summaryModule = module {
  single { get<GlorianaDatabase>().snippetDao() }
  single { ChatSnippetRemovals(get(), get(), get()) } bind ChatSnippetRemoval::class
  single { SnippetStaleness(get(), get(), get()) } bind MessageSnippetChanges::class
  single { SummarySettingsStore(get(), get(), get()) } binds arrayOf(
    SummaryConnectionChoice::class,
    ConnectionChoice::class,
  )
  single { SummaryWarnings(get(), get()) }
  single { SnippetWrites(get(), get(), get(), get(), get()) }
  single { WindowTokenCounter(get(), get(), get()) }
  single { SnippetRepository(get(), get(), get(), get(), get(), get()) }
  single {
    SummaryRequester(
      characters = get(),
      personas = get(),
      connections = get(),
      tokenFactors = get(),
      collector = get(),
      tokens = get(),
      windowTokens = get(),
      contextLogs = get(),
      transform = get(),
      moments = get(),
      variables = get(),
      problems = get(),
      clock = get(),
    )
  }
  single { SummaryJobRunner(get(), get(), get(), get(), get()) }
  single { SummaryScheduler(get(), get(), get(), get(), get()) }
}
