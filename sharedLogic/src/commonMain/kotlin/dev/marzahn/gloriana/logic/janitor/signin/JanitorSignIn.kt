package dev.marzahn.gloriana.logic.janitor.signin

import dev.marzahn.gloriana.logic.janitor.JanitorFailure
import dev.marzahn.gloriana.logic.janitor.JanitorSession

sealed interface JanitorSignInResult {
  data class SignedIn(val session: JanitorSession) : JanitorSignInResult

  data object Cancelled : JanitorSignInResult

  data class Failed(val failure: JanitorFailure) : JanitorSignInResult
}

fun interface JanitorWebStorage {
  suspend fun clear()
}

object NoOpJanitorWebStorage : JanitorWebStorage {
  override suspend fun clear() = Unit
}
