package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.chat.file.ChatExport
import dev.marzahn.gloriana.logic.chat.file.ChatFileReads
import dev.marzahn.gloriana.logic.chat.fork.ChatFork
import dev.marzahn.gloriana.logic.chat.fork.ChatForkWrites
import dev.marzahn.gloriana.logic.chat.fork.ChatRowsCopy
import dev.marzahn.gloriana.logic.chat.storage.CharacterChats
import dev.marzahn.gloriana.logic.chat.storage.ChatReferences
import dev.marzahn.gloriana.logic.chat.storage.ChatRemovals
import dev.marzahn.gloriana.logic.chat.storage.ChatRowRemovals
import dev.marzahn.gloriana.logic.chat.storage.ChatSummaryMessages
import dev.marzahn.gloriana.logic.chat.storage.ChatWrites
import dev.marzahn.gloriana.logic.chat.storage.DraftRows
import dev.marzahn.gloriana.logic.chat.storage.DraftSettling
import dev.marzahn.gloriana.logic.chat.storage.LeftoverDrafts
import dev.marzahn.gloriana.logic.chat.storage.MessageRowChanges
import dev.marzahn.gloriana.logic.chat.storage.MessageWrites
import dev.marzahn.gloriana.logic.chat.storage.ReplyRows
import dev.marzahn.gloriana.logic.prompt.AssemblyWritesCommit
import dev.marzahn.gloriana.logic.storage.ChatLinkedForks
import dev.marzahn.gloriana.logic.storage.ChatLinkedRemovals
import dev.marzahn.gloriana.logic.storage.ChatSnippetFork
import dev.marzahn.gloriana.logic.storage.ChatsUsing
import dev.marzahn.gloriana.logic.storage.ChatsWithCharacter
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.SummaryChatMessages
import dev.marzahn.gloriana.logic.summary.storage.ChatSnippetForks
import org.koin.core.module.dsl.createdAtStart
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.bind
import org.koin.dsl.module

val chatsModule = module {
  single { get<GlorianaDatabase>().chatDao() }
  single { get<GlorianaDatabase>().swipeDraftDao() }
  single { get<GlorianaDatabase>().chatReferenceDao() }
  single { get<GlorianaDatabase>().chatRemovalDao() }
  singleOf(::ChatReferences) bind ChatsUsing::class
  singleOf(::ChatLinkedRemovals)
  singleOf(::ChatRowRemovals)
  singleOf(::ChatRemovals)
  singleOf(::CharacterChats) bind ChatsWithCharacter::class
  singleOf(::ChatSummaryMessages) bind SummaryChatMessages::class
  singleOf(::ChatWrites)
  singleOf(::GreetingRendering)
  singleOf(::ChatOpenings)
  singleOf(::GreetingEjsChecker)
  singleOf(::ChatSettingTargets)
  singleOf(::MessageRegexErrors)
  singleOf(::MessageRowChanges)
  singleOf(::MessageWrites)
  singleOf(::MessageActions)
  singleOf(::ChatRepository)
  singleOf(::ChatImport)
  singleOf(::ChatLookup)
  singleOf(::ChatFileReads)
  singleOf(::ChatExport)
  singleOf(::ChatSnippetForks) bind ChatSnippetFork::class
  singleOf(::ChatLinkedForks)
  singleOf(::ChatRowsCopy)
  singleOf(::ChatForkWrites)
  singleOf(::ChatFork)
  singleOf(::DraftSettling)
  singleOf(::LeftoverDrafts)
  singleOf(::AssemblyWritesCommit)
  singleOf(::DraftRows)
  singleOf(::ReplyRows)
  singleOf(::LeftoverDraftsAtStart) { createdAtStart() }
}
