package dev.marzahn.gloriana.logic.regexscripts

import dev.marzahn.gloriana.logic.characters.CardRegexScriptStore
import dev.marzahn.gloriana.logic.summary.SummarySourceTransform
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.dsl.onClose

val regexScriptsModule = module {
  single { ChatRegexScripts(get(), get()) }
  single { ChatMacroContexts(get(), get(), get(), get(), get()) }
  single { DisplayRegexRunner(get(), get(), get(), get()) } onClose { it?.close() }
  single { SummarisationRegexTransform(get(), get(), get(), get()) } bind SummarySourceTransform::class
  single { CardRegexScripts(get(), get()) } bind CardRegexScriptStore::class
}
