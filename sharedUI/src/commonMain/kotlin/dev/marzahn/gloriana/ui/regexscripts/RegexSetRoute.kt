package dev.marzahn.gloriana.ui.regexscripts

import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EditedItem
import dev.marzahn.gloriana.ui.navigation.FullWidthDetailRoute
import dev.marzahn.gloriana.ui.navigation.ItemPageRoute
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.navigation.SharedContainerRoute
import dev.marzahn.gloriana.ui.navigation.SharedItem
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.detailPage
import dev.marzahn.gloriana.ui.navigation.replaceTop
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_chat
import dev.marzahn.gloriana.ui.resources.back_to_regex_sets
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.StringResource
import kotlin.uuid.Uuid

enum class RegexSetPageFrom(val destination: Destination, val backLabel: StringResource) {
  Library(Destination.Library, Res.string.back_to_regex_sets),
  Chat(Destination.Chats, Res.string.back_to_chat),
}

sealed interface EditedRegexSet : EditedItem {
  val id: Uuid

  data class Stored(override val id: Uuid) : EditedRegexSet

  data class New(val opening: Opening) : EditedRegexSet {
    override val id: Uuid get() = opening.id
  }
}

sealed interface RegexSetPart : ItemPageRoute, FullWidthDetailRoute {
  override val edited: EditedRegexSet
  val from: RegexSetPageFrom
}

@Serializable
sealed interface RegexSetPageRoute : RegexSetPart

@Serializable
data class RegexSetRoute(
  val id: Uuid,
  override val from: RegexSetPageFrom = RegexSetPageFrom.Library,
) : RegexSetPageRoute, SharedContainerRoute {
  override val edited: EditedRegexSet get() = EditedRegexSet.Stored(id)
  override val sharedContainerKey: String get() = SharedItem.regexSet(id).containerKey
}

@Serializable
data class NewRegexSetRoute(val opening: Opening) : RegexSetPageRoute {
  override val edited: EditedRegexSet get() = EditedRegexSet.New(opening)
  override val from: RegexSetPageFrom get() = RegexSetPageFrom.Library
}

@Serializable
data class RegexReplacementRoute(
  val set: RegexSetPageRoute,
  val scriptId: Uuid,
) : RegexSetPart {
  override val edited: EditedRegexSet get() = set.edited
  override val from: RegexSetPageFrom get() = set.from
}

fun RegexSetPageRoute.replacementRoute(scriptId: Uuid): RegexReplacementRoute = RegexReplacementRoute(this, scriptId)

val RegexSetPart.page: RegexSetPageRoute
  get() = when (this) {
    is RegexReplacementRoute -> set
    is RegexSetPageRoute -> this
  }

internal fun RegexSetPart.onPage(page: RegexSetPageRoute): RegexSetPart = when (this) {
  is RegexReplacementRoute -> page.replacementRoute(scriptId)
  is RegexSetPageRoute -> page
}

fun ShellNavigator.showRegexSets() = showLibraryKind(LibraryKind.RegexSets)

fun ShellNavigator.openRegexSet(id: Uuid) {
  showLibraryKind(LibraryKind.RegexSets) { push(RegexSetRoute(id), Destination.Library) }
}

fun ShellNavigator.openRegexSetFromChat(id: Uuid) {
  push(RegexSetRoute(id, RegexSetPageFrom.Chat), Destination.Chats)
}

fun ShellNavigator.pickRegexSet(id: Uuid) {
  replaceTop(Destination.Library, RegexSetRoute(id))
}

fun ShellNavigator.createRegexSet(ids: IdFactory) {
  replaceTop(Destination.Library, NewRegexSetRoute(Opening.fresh(ids)))
}

fun ShellNavigator.shownRegexSet(): Uuid? =
  stack(Destination.Library).filterIsInstance<RegexSetRoute>().firstOrNull()?.id

fun ShellNavigator.regexSetPageInDetail(): Uuid? = (detailPage(Destination.Library) as? RegexSetRoute)?.id
