package dev.marzahn.gloriana.logic.regexscripts

import dev.marzahn.gloriana.logic.chat.MessageEditTransform
import dev.marzahn.gloriana.logic.chat.MessageReceiveTransform
import dev.marzahn.gloriana.logic.regexscripts.import.RegexSetZipImporter
import dev.marzahn.gloriana.logic.regexscripts.import.regexSetImportModule
import dev.marzahn.gloriana.logic.summary.SummarySourceTransform
import org.koin.dsl.bind
import org.koin.dsl.binds
import org.koin.dsl.module
import org.koin.dsl.onClose

val regexScriptsModule = module {
  includes(regexSetImportModule)
  single { ChatRegexScripts(get()) }
  single { ChatMacroContexts(get(), get(), get(), get(), get()) }
  single { DisplayRegexRunner(get(), get(), get(), get()) } onClose { it?.close() }
  single { MessageRegexRewriter(get(), get(), get(), get()) } binds
    arrayOf(MessageEditTransform::class, MessageReceiveTransform::class)
  single { SummarisationRegexTransform(get(), get(), get(), get()) } bind SummarySourceTransform::class
  single { RegexSetZipImporter(get(), get(), get()) }
}
