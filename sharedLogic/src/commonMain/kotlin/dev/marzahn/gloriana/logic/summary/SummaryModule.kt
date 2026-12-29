package dev.marzahn.gloriana.logic.summary

import dev.marzahn.gloriana.logic.storage.ChatSnippetRemoval
import dev.marzahn.gloriana.logic.storage.ConnectionChoice
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.MessageSnippetChanges
import dev.marzahn.gloriana.logic.storage.SummaryConnectionChoice
import dev.marzahn.gloriana.logic.summary.storage.ChatSnippetRemovals
import dev.marzahn.gloriana.logic.summary.storage.SnippetStaleness
import dev.marzahn.gloriana.logic.summary.storage.SnippetWrites
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.bind
import org.koin.dsl.binds
import org.koin.dsl.module

val summaryModule = module {
  single { get<GlorianaDatabase>().snippetDao() }
  singleOf(::ChatSnippetRemovals) bind ChatSnippetRemoval::class
  singleOf(::SnippetStaleness) bind MessageSnippetChanges::class
  singleOf(::SummarySettingsStore) binds arrayOf(
    SummaryConnectionChoice::class,
    ConnectionChoice::class,
  )
  singleOf(::SummaryWarnings)
  singleOf(::SnippetWrites)
  singleOf(::WindowTokenCounter)
  singleOf(::SnippetRepository)
  singleOf(::SummaryTranscripts)
  singleOf(::SummarySetups)
  singleOf(::SummaryRequester)
  singleOf(::SummaryJobRunner)
  singleOf(::DueSummaries)
  singleOf(::SummaryRunState)
  singleOf(::ChatStepQueue)
  singleOf(::ChatSummaryRuns)
  singleOf(::SummaryRunProgress)
  singleOf(::SummaryScheduler)
}
