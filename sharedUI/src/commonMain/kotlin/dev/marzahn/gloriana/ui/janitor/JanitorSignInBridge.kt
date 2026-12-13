package dev.marzahn.gloriana.ui.janitor

interface JanitorSignInBridge {
  suspend fun signOut()

  fun onSessionExpired()

  fun requestSignIn(onCompleted: () -> Unit)
}

internal object DefaultJanitorSignInBridge : JanitorSignInBridge {
  override suspend fun signOut() = Unit

  override fun onSessionExpired() = Unit

  override fun requestSignIn(onCompleted: () -> Unit) = Unit
}
