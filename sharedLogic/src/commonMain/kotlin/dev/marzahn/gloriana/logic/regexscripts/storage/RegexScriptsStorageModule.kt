package dev.marzahn.gloriana.logic.regexscripts.storage

import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.RegexScriptLinkRemoval
import org.koin.dsl.bind
import org.koin.dsl.module

internal val regexScriptsStorageModule = module {
  single { get<GlorianaDatabase>().regexScriptDao() }
  single { RegexScriptRepository(get(), get(), get(), get()) }
  single { RegexTargetConsent(get(), get(), get()) }
  single { RegexScriptLinkRemovals(get(), get()) } bind RegexScriptLinkRemoval::class
}
