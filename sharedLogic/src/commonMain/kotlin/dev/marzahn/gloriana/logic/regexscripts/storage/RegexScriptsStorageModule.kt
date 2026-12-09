package dev.marzahn.gloriana.logic.regexscripts.storage

import dev.marzahn.gloriana.logic.storage.ChatRegexSetFork
import dev.marzahn.gloriana.logic.storage.ChatRegexSetRemoval
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import org.koin.dsl.bind
import org.koin.dsl.module

internal val regexScriptsStorageModule = module {
  single { get<GlorianaDatabase>().regexSetDao() }
  single { RegexSetRepository(get(), get(), get(), get(), get()) }
  single { RegexSetReads(get()) }
  single { RegexSetLinkSaves(get(), get()) }
  single { ChatRegexSetRemovals(get(), get()) } bind ChatRegexSetRemoval::class
  single { ChatRegexSetForks(get()) } bind ChatRegexSetFork::class
}
