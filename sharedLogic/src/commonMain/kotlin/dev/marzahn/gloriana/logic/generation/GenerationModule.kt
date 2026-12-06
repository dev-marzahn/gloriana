package dev.marzahn.gloriana.logic.generation

import dev.marzahn.gloriana.logic.prompt.PromptAssembly
import org.koin.dsl.module

val generationModule = module {
  single { ReplyPreparation(get(), get(), get(), get(), get(), get(), get(), get(), get()) }
  single { ReplyStream(get(), get(), get()) }
  single { LiveReplies() }
  single { PromptAssembly(get(), get()) }
  single { GenerationRun(get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
  single { ReplyRun(get(), get(), get(), get(), get()) }
  single { ImpersonationRun(get(), get(), get(), get()) }
  single { GenerationStarts(get(), get(), get()) }
  single { ReplyWriter(get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
  single { ImpersonationWriter(get(), get(), get()) }
  single { MessageRemovals(get(), get(), get(), get()) }
}
