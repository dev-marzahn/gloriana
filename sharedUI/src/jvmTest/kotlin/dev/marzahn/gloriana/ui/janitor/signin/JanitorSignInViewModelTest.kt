package dev.marzahn.gloriana.ui.janitor.signin

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.connection.KeysUnlock
import dev.marzahn.gloriana.logic.debug.DebugSetting
import dev.marzahn.gloriana.logic.debug.DebugSignal
import dev.marzahn.gloriana.logic.debug.DebugSwitch
import dev.marzahn.gloriana.logic.debug.DebugSwitches
import dev.marzahn.gloriana.logic.janitor.JanitorDebugSetting
import dev.marzahn.gloriana.logic.janitor.JanitorFailure
import dev.marzahn.gloriana.logic.janitor.JanitorSession
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSessionCoordinator
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSessionStore
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInResult
import dev.marzahn.gloriana.logic.janitor.signin.JanitorWebStorage
import dev.marzahn.gloriana.logic.keys.KeyVault
import dev.marzahn.gloriana.logic.keys.PassphraseResult
import dev.marzahn.gloriana.logic.testing.HANG_LIMIT
import dev.marzahn.gloriana.ui.connections.PassphraseIntent
import dev.marzahn.gloriana.ui.connections.SecretText
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.NoKeychain
import dev.marzahn.gloriana.ui.testing.beforeTheNextState
import dev.marzahn.gloriana.ui.testing.inLibraryWithMainOnItsOwnThread
import dev.marzahn.gloriana.ui.testing.whenIt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val PASSPHRASE = "correct horse"
private val SIGNED_IN = JanitorSignInResult.SignedIn(JanitorSession("jwt-ui-test-token", 1_960_000_000L))

class JanitorSignInViewModelTest {
  @Test
  fun offlineAndUnreadableFailuresClearWebStorageShowExpectedPhasesAndRetryReloads() =
    inLibraryWithMainOnItsOwnThread { live ->
      val webStorage = RecordingWebStorage()
      val coordinator = live.coordinator(webStorage)
      val viewModel = live.signInViewModel(coordinator)

      beforeTheNextState { viewModel.onWebViewResult(JanitorSignInResult.Failed(JanitorFailure.Offline)) }
      viewModel.awaitPhase(JanitorSignInPhase.LoadFailed)
      assertEquals(0, viewModel.state.value.attempt)
      assertEquals(1, webStorage.clearedCount)

      beforeTheNextState { viewModel.onRetry() }
      assertEquals(JanitorSignInPhase.WebView, viewModel.state.value.phase)
      assertEquals(1, viewModel.state.value.attempt)

      beforeTheNextState { viewModel.onWebViewResult(JanitorSignInResult.Failed(JanitorFailure.Unreadable)) }
      viewModel.awaitPhase(JanitorSignInPhase.KeepFailed)
      assertEquals(2, webStorage.clearedCount)
      assertFalse(coordinator.isSignedIn())
    }

  @Test
  fun disallowedDebugHostShowsLoadFailedRatherThanKeepFailed() = inLibraryWithMainOnItsOwnThread { live ->
    val disallowedSwitches = object : DebugSwitches {
      override fun isOn(switch: DebugSwitch): Boolean = false

      override fun take(signal: DebugSignal): Boolean = false

      override fun string(setting: DebugSetting): String? = when (setting) {
        JanitorDebugSetting.ApiBaseUrl -> "https://evil.example"
        else -> null
      }
    }
    val viewModel = live.signInViewModel(live.coordinator(switches = disallowedSwitches))

    assertNull(viewModel.state.value.loginUrl)
    assertEquals(JanitorSignInPhase.LoadFailed, viewModel.state.value.phase)

    beforeTheNextState { viewModel.onRetry() }
    assertEquals(JanitorSignInPhase.LoadFailed, viewModel.state.value.phase)
  }

  @Test
  fun lockedPassphraseVaultSavesPendingSessionOnUnlockAndMovesToKeepFailedWhenDismissed() = withLockedKeys { live ->
    val coordinator = live.coordinator()
    val viewModel = live.signInViewModel(coordinator)

    viewModel.awaitUnlockPrompt()
    beforeTheNextState { viewModel.onUnlockIntent(PassphraseIntent.Cancel) }
    assertNull(viewModel.state.value.unlockPrompt)
    assertEquals(JanitorSignInPhase.WebView, viewModel.state.value.phase)

    beforeTheNextState { viewModel.onWebViewResult(SIGNED_IN) }
    viewModel.awaitUnlockPrompt()
    beforeTheNextState { viewModel.onUnlockIntent(PassphraseIntent.Cancel) }
    assertNull(viewModel.state.value.unlockPrompt)
    assertEquals(JanitorSignInPhase.KeepFailed, viewModel.state.value.phase)

    beforeTheNextState { viewModel.onRetry() }
    assertEquals(JanitorSignInPhase.WebView, viewModel.state.value.phase)
    assertEquals(1, viewModel.state.value.attempt)

    beforeTheNextState { viewModel.onWebViewResult(SIGNED_IN) }
    viewModel.awaitUnlockPrompt()
    beforeTheNextState { viewModel.unlock() }
    viewModel.awaitPhase(JanitorSignInPhase.SignedIn)
    assertNull(viewModel.state.value.unlockPrompt)
    assertTrue(coordinator.isSignedIn())
  }

  @Test
  fun aSignInRetriedTheMomentItsUnlockPromptShowsIsNotDropped() = withLockedKeysAndUnconfinedMain { live ->
    val saves = ApplicationScope { throw it }
    val viewModel = live.signInViewModel(live.coordinator(), saves = saves)
    viewModel.awaitUnlockPrompt()
    viewModel.onUnlockIntent(PassphraseIntent.Cancel)

    val retry = launch(Dispatchers.Main) {
      viewModel.awaitUnlockPrompt()
      viewModel.onUnlockIntent(PassphraseIntent.Cancel)
      viewModel.onRetry()
      viewModel.onWebViewResult(SIGNED_IN)
    }
    viewModel.onWebViewResult(SIGNED_IN)
    withTimeout(HANG_LIMIT) { retry.join() }
    saves.awaitFinished()

    assertEquals(1, viewModel.state.value.attempt)
    assertNotNull(viewModel.state.value.unlockPrompt)
  }

  @Test
  fun dismissingTheFirstUnlockPromptDuringASaveKeepsTheSignInForTheNextPrompt() = withLockedKeys { live ->
    val webStorage = HeldWebStorage()
    val coordinator = live.coordinator(webStorage)
    val viewModel = live.signInViewModel(coordinator)
    viewModel.awaitUnlockPrompt()

    beforeTheNextState { viewModel.onWebViewResult(SIGNED_IN) }
    webStorage.clearing.awaitReached()
    beforeTheNextState { viewModel.onUnlockIntent(PassphraseIntent.Cancel) }
    assertEquals(JanitorSignInPhase.WebView, viewModel.state.value.phase)
    webStorage.clearing.letPass()

    viewModel.awaitUnlockPrompt()
    beforeTheNextState { viewModel.unlock() }
    viewModel.awaitPhase(JanitorSignInPhase.SignedIn)
    assertTrue(coordinator.isSignedIn())
  }

  @Test
  fun unlockingDuringASaveThatFoundTheKeysLockedSignsInWithoutAskingAgain() = withLockedKeys { live ->
    val webStorage = HeldWebStorage()
    val coordinator = live.coordinator(webStorage)
    val viewModel = live.signInViewModel(coordinator)
    viewModel.awaitUnlockPrompt()

    beforeTheNextState { viewModel.onWebViewResult(SIGNED_IN) }
    webStorage.clearing.awaitReached()
    beforeTheNextState { viewModel.unlock() }
    viewModel.state.whenIt<JanitorSignInState> { it.unlockPrompt == null }
    webStorage.clearing.letPass()

    val answered = viewModel.state.whenIt<JanitorSignInState> {
      it.phase == JanitorSignInPhase.SignedIn || it.unlockPrompt != null
    }
    assertEquals(JanitorSignInPhase.SignedIn, answered.phase)
    assertTrue(coordinator.isSignedIn())
  }

  @Test
  fun aPassphraseTypedDuringASaveThatFoundTheKeysLockedIsKeptAndSignsIn() = withLockedKeys { live ->
    val saves = ApplicationScope { throw it }
    val webStorage = HeldWebStorage()
    val coordinator = live.coordinator(webStorage)
    val viewModel = live.signInViewModel(coordinator, saves = saves)
    viewModel.awaitUnlockPrompt()

    beforeTheNextState { viewModel.onWebViewResult(SIGNED_IN) }
    webStorage.clearing.awaitReached()
    beforeTheNextState { viewModel.onUnlockIntent(PassphraseIntent.Type(SecretText(PASSPHRASE))) }
    val typed = viewModel.state.value.unlockPrompt
    webStorage.clearing.letPass()
    saves.awaitFinished()

    assertEquals(typed, beforeTheNextState { viewModel.state.value.unlockPrompt })
    beforeTheNextState { viewModel.onUnlockIntent(PassphraseIntent.Submit) }
    viewModel.awaitPhase(JanitorSignInPhase.SignedIn)
    assertTrue(coordinator.isSignedIn())
  }

  @Test
  fun aPassphraseStillBeingCheckedWhenTheSaveFindsTheKeysLockedSignsIn() = withLockedKeys { live ->
    val saves = ApplicationScope { throw it }
    val webStorage = HeldWebStorage()
    val vault = HeldUnlockVault(live.koin.get<KeyVault>())
    val coordinator = live.coordinator(webStorage)
    val viewModel = live.signInViewModel(coordinator, vault, saves)
    viewModel.awaitUnlockPrompt()

    beforeTheNextState { viewModel.onWebViewResult(SIGNED_IN) }
    webStorage.clearing.awaitReached()
    beforeTheNextState { viewModel.unlock() }
    vault.unlocking.awaitReached()
    webStorage.clearing.letPass()
    saves.awaitFinished()

    beforeTheNextState { viewModel.onUnlockIntent(PassphraseIntent.Cancel) }
    assertEquals(true, viewModel.state.value.unlockPrompt?.busy)
    assertEquals(JanitorSignInPhase.WebView, viewModel.state.value.phase)
    vault.unlocking.letPass()
    viewModel.awaitPhase(JanitorSignInPhase.SignedIn)
    assertTrue(coordinator.isSignedIn())
  }

  @Test
  fun damagedDeviceKeysetShowsKeysUnreadableWithNoStoredSession() = inLibraryWithMainOnItsOwnThread { live ->
    live.koin.get<KeyVault>().prepare()
    val dir = live.koin.get<LibraryDirectory>().path()
    Files.write(dir.resolve("keys").resolve("keyset-device.json"), "damaged".encodeToByteArray())
    live.restart()
    val viewModel = live.signInViewModel(live.coordinator())

    beforeTheNextState { viewModel.onWebViewResult(SIGNED_IN) }
    viewModel.awaitPhase(JanitorSignInPhase.KeysUnreadable)
    assertFalse(live.koin.get<JanitorSessionStore>().hasStoredSession())
  }

  @Test
  fun clearingViewModelMidSaveFinishesSaveOnAppScopeAndSignalsSignIn() = inLibraryWithMainOnItsOwnThread { live ->
    val webStorage = HeldWebStorage()
    val coordinator = live.coordinator(webStorage)
    val viewModel = live.signInViewModel(coordinator)

    beforeTheNextState { viewModel.onWebViewResult(SIGNED_IN) }
    webStorage.clearing.awaitReached()
    beforeTheNextState { live.clearViewModels() }
    webStorage.clearing.letPass()

    coordinator.signInVersion.whenIt<Int> { it == 1 }
    assertTrue(coordinator.isSignedIn())
    assertEquals(1, webStorage.clearedCount)
  }
}

private fun LiveLibrary.lockKeys() {
  protectWithPassphrase(PASSPHRASE)
  restart()
}

private fun withLockedKeys(test: suspend CoroutineScope.(LiveLibrary) -> Unit) =
  inLibraryWithMainOnItsOwnThread(NoKeychain) { live ->
    live.lockKeys()
    test(live)
  }

@OptIn(ExperimentalCoroutinesApi::class)
private fun withLockedKeysAndUnconfinedMain(test: suspend CoroutineScope.(LiveLibrary) -> Unit) {
  Dispatchers.setMain(UnconfinedTestDispatcher())
  try {
    runBlocking {
      LiveLibrary.use(NoKeychain) { live ->
        live.lockKeys()
        test(live)
      }
    }
  } finally {
    Dispatchers.resetMain()
  }
}

private fun LiveLibrary.coordinator(
  webStorage: JanitorWebStorage = RecordingWebStorage(),
  switches: DebugSwitches = DebugSwitches.None,
) = JanitorSessionCoordinator(webStorage, koin.get<JanitorSessionStore>(), switches)

private suspend fun LiveLibrary.signInViewModel(
  coordinator: JanitorSessionCoordinator,
  vault: KeyVault = koin.get<KeyVault>(),
  saves: ApplicationScope = koin.get<ApplicationScope>(),
): JanitorSignInViewModel = beforeTheNextState {
  kept(JanitorSignInViewModel(coordinator, vault, koin.get<KeysUnlock>(), saves))
}

private suspend fun JanitorSignInViewModel.awaitUnlockPrompt() =
  state.whenIt<JanitorSignInState> { it.unlockPrompt != null }

private suspend fun JanitorSignInViewModel.awaitPhase(phase: JanitorSignInPhase) =
  state.whenIt<JanitorSignInState> { it.phase == phase }

private fun JanitorSignInViewModel.unlock() {
  onUnlockIntent(PassphraseIntent.Type(SecretText(PASSPHRASE)))
  onUnlockIntent(PassphraseIntent.Submit)
}

private suspend fun ApplicationScope.awaitFinished() {
  val running = coroutineContext.job.children.toList()
  withTimeout(HANG_LIMIT) { running.joinAll() }
}

private class HoldPoint {
  private val reached = CompletableDeferred<Unit>()
  private val mayPass = CompletableDeferred<Unit>()

  suspend fun awaitReached() = withTimeout(HANG_LIMIT) { reached.await() }

  fun letPass() = mayPass.complete(Unit)

  suspend fun pass() {
    reached.complete(Unit)
    mayPass.await()
  }
}

private class RecordingWebStorage : JanitorWebStorage {
  var clearedCount: Int = 0

  override suspend fun clear() {
    clearedCount++
  }
}

private class HeldWebStorage : JanitorWebStorage {
  val clearing = HoldPoint()

  var clearedCount: Int = 0

  override suspend fun clear() {
    clearing.pass()
    clearedCount++
  }
}

private class HeldUnlockVault(private val vault: KeyVault) : KeyVault by vault {
  val unlocking = HoldPoint()

  override suspend fun unlock(passphrase: CharArray): PassphraseResult {
    unlocking.pass()
    return vault.unlock(passphrase)
  }
}
