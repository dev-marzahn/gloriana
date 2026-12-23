package dev.marzahn.gloriana.logic.storage

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.characters.CharacterLookup
import dev.marzahn.gloriana.logic.chat.ChatLookup
import dev.marzahn.gloriana.logic.lorebook.storage.AttachmentRows
import dev.marzahn.gloriana.logic.lorebook.storage.ChatLorebookForks
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookLinkRemovals
import dev.marzahn.gloriana.logic.lorebook.storage.TimedStateWrites
import dev.marzahn.gloriana.logic.prompt.AssemblyWritesCommit
import dev.marzahn.gloriana.logic.regexscripts.storage.ChatRegexSetForks
import dev.marzahn.gloriana.logic.regexscripts.storage.ChatRegexSetRemovals
import dev.marzahn.gloriana.logic.rendering.storage.ChatRenderingForks
import dev.marzahn.gloriana.logic.rendering.storage.RenderingStateRemovals
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.summary.SummaryWarnings
import dev.marzahn.gloriana.logic.summary.storage.ChatSnippetForks
import dev.marzahn.gloriana.logic.summary.storage.ChatSnippetRemovals
import dev.marzahn.gloriana.logic.summary.storage.SnippetStaleness
import dev.marzahn.gloriana.logic.tags.storage.TagWrites
import dev.marzahn.gloriana.logic.variables.VariableRepository
import dev.marzahn.gloriana.logic.variables.storage.ChatVariableRemovals
import dev.marzahn.gloriana.logic.variables.storage.VariableRowWrites

internal fun GlorianaDatabase.lorebookLinkRemoval(clock: UpdatedAtClock): LorebookLinkRemoval =
  LorebookLinkRemovals(lorebookDao(), lorebookAttachmentDao(), lorebookTimedStateDao(), clock)

internal fun GlorianaDatabase.tagLinkStore(clock: UpdatedAtClock): TagLinkStore =
  TagWrites(this, tagDao(), libraryItemTables(), UuidV7IdFactory, clock, Tombstones(this, clock))

internal fun GlorianaDatabase.characterLookup(clock: UpdatedAtClock): CharacterLookup =
  CharacterLookup(characterDao(), tagLinkStore(clock))

internal fun GlorianaDatabase.attachmentRows(clock: UpdatedAtClock): AttachmentRows =
  AttachmentRows(lorebookDao(), lorebookAttachmentDao(), clock, Tombstones(this, clock))

internal fun GlorianaDatabase.chatVariableRemoval(clock: UpdatedAtClock): ChatVariableRemoval =
  ChatVariableRemovals(variableDao(), clock)

internal fun GlorianaDatabase.chatSnippetRemoval(clock: UpdatedAtClock): ChatSnippetRemoval =
  ChatSnippetRemovals(snippetDao(), clock, SummaryWarnings(LibrarySettings(this, clock), ProblemLog { _, _ -> }))

internal fun GlorianaDatabase.chatSnippetFork(): ChatSnippetFork =
  ChatSnippetForks(snippetDao(), UuidV7IdFactory)

internal fun GlorianaDatabase.chatLorebookFork(): ChatLorebookFork =
  ChatLorebookForks(lorebookAttachmentDao())

internal fun GlorianaDatabase.renderingStateRemoval(clock: UpdatedAtClock): RenderingStateRemoval =
  RenderingStateRemovals(renderingStorageDao(), clock, Tombstones(this, clock))

internal fun GlorianaDatabase.chatRenderingFork(): ChatRenderingFork =
  ChatRenderingForks(renderingStorageDao(), UuidV7IdFactory)

internal fun GlorianaDatabase.chatRegexSetRemoval(clock: UpdatedAtClock): ChatRegexSetRemoval =
  ChatRegexSetRemovals(regexSetDao(), Tombstones(this, clock))

internal fun GlorianaDatabase.chatRegexSetFork(): ChatRegexSetFork =
  ChatRegexSetForks(regexSetDao())

internal fun GlorianaDatabase.messageSnippetChanges(clock: UpdatedAtClock): MessageSnippetChanges =
  SnippetStaleness(snippetDao(), clock, Tombstones(this, clock))

internal fun GlorianaDatabase.variableRowWrites(clock: UpdatedAtClock) =
  VariableRowWrites(this, variableDao(), ChatLookup(chatDao()), UuidV7IdFactory, clock, Tombstones(this, clock))

internal fun GlorianaDatabase.variableRepository(clock: UpdatedAtClock): VariableRepository =
  VariableRepository(variableDao(), variableRowWrites(clock))

internal fun GlorianaDatabase.assemblyWritesCommit(clock: UpdatedAtClock): AssemblyWritesCommit = AssemblyWritesCommit(
  this,
  variableRowWrites(clock),
  TimedStateWrites(this, lorebookTimedStateDao(), ChatLookup(chatDao()), UuidV7IdFactory, clock),
)
