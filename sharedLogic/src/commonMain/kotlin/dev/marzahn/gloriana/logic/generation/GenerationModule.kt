package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.prompt.PromptAssembly
import dev.marzahn.gloriana.logic.storage.SummaryLeftOutEvents
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.bind
import org.koin.dsl.module

val generationModule = module {
  singleOf(::ChatPromptSources)
  singleOf(::ReplyPreparation)
  singleOf(::ReplyCollector)
  singleOf(::TextRequests)
  single { ReplyStream(get(), get(), get()) }
  single { LiveReplies() } bind SummaryLeftOutEvents::class
  singleOf(::PromptAssembly)
  singleOf(::ChatRequestRun)
  singleOf(::ChatTaskLauncher)
  singleOf(::GenerationPrompts)
  singleOf(::GenerationRun)
  singleOf(::ReplyRun)
  singleOf(::ImpersonationRun)
  singleOf(::GenerationStarts)
  singleOf(::ReplyDraftStarts)
  singleOf(::ReplyWriter) bind ReplyRequests::class
  singleOf(::ImpersonationWriter)
  singleOf(::MessageRemovals)
}
