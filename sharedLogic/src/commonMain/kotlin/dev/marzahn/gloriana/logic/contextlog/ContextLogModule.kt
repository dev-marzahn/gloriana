package dev.marzahn.gloriana.logic.contextlog

import dev.marzahn.gloriana.logic.storage.LogsOfChats
import org.koin.dsl.bind
import org.koin.dsl.module

val contextLogModule = module {
  single { ContextLogs(get(), get(), get()) } bind LogsOfChats::class
  single(createdAtStart = true) { ContextLogsSweptAtStart(get(), get(), get(), get()) }
}
