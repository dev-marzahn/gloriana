package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.prompt.PromptAssembly
import dev.marzahn.gloriana.logic.storage.SummaryLeftOutEvents
import org.koin.dsl.bind
import org.koin.dsl.module

val generationModule = module {
  single { ReplyPreparation(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
  single { ReplyCollector(get(), get(), get()) }
  single { ReplyStream(get(), get(), get()) }
  single { LiveReplies() } bind SummaryLeftOutEvents::class
  single { PromptAssembly(get(), get()) }
  single { ChatRequestRun(get(), get(), get()) }
  single { ChatTaskLauncher(get(), get()) }
  single { GenerationRun(get(), get(), get(), get(), get(), get(), get(), get(), get()) }
  single { ReplyRun(get(), get(), get(), get(), get(), get()) }
  single { ImpersonationRun(get(), get(), get(), get()) }
  single { GenerationStarts(get(), get()) }
  single { ReplyWriter(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
  single { ImpersonationWriter(get(), get(), get()) }
  single { MessageRemovals(get(), get(), get(), get()) }
}
