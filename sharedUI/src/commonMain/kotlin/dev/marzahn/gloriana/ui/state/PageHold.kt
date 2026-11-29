package dev.marzahn.gloriana.ui.state

interface OutlivesItsPage<S> {
  val isSaving: Boolean

  val holdsWhatThePageShouldGetBack: Boolean

  fun withoutWhatOnlyThePageShows(): S
}

data class PageHold<S : OutlivesItsPage<S>>(val kept: S? = null, val openPages: Int = 0) {
  val isShown: Boolean get() = openPages > 0

  val holdsNothing: Boolean get() = kept == null && !isShown

  fun opened(): PageHold<S> = copy(openPages = openPages + 1)

  fun closed(): PageHold<S> = when {
    openPages > 1 -> copy(openPages = openPages - 1)
    else -> PageHold(kept?.withoutWhatOnlyThePageShows()?.takeIf { it.isSaving })
  }

  fun with(session: S): PageHold<S> = copy(
    kept = if (isShown) session else session.withoutWhatOnlyThePageShows().takeIf { it.holdsWhatThePageShouldGetBack },
  )
}
