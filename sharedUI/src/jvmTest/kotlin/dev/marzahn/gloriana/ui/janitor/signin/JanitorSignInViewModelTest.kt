package dev.marzahn.gloriana.ui.janitor.signin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.CreationExtras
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
import dev.marzahn.gloriana.ui.connections.PassphraseIntent
import dev.marzahn.gloriana.ui.connections.SecretText
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.NoKeychain
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import java.nio.file.Files
import kotlin.reflect.KClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val TOKEN = "jwt-ui-test-token"
private const val EXPIRES = 1_960_000_000L
private const val WAIT_MILLIS = 5_000L
private const val POLL_MILLIS = 10L

@OptIn(ExperimentalCoroutinesApi::class)
class JanitorSignInViewModelTest {
  @BeforeEach
  fun setUp() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
  }

  @AfterEach
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun signInSuccessStoresSessionClearsWebStorageAndTransitionsToSignedIn() = runBlocking {
    LiveLibrary.use { live ->
      val vault = live.koin.get<KeyVault>()
      val store = live.koin.get<JanitorSessionStore>()
      val keysUnlock = live.koin.get<KeysUnlock>()
      val webStorage = RecordingWebStorage()
      val coordinator = JanitorSessionCoordinator(webStorage, store)
      val viewModel = JanitorSignInViewModel(coordinator, vault, keysUnlock, live.koin.get<ApplicationScope>())

      assertEquals(JanitorSignInPhase.WebView, viewModel.state.value.phase)
      viewModel.onWebViewResult(JanitorSignInResult.SignedIn(JanitorSession(TOKEN, EXPIRES)))
      awaitCondition { viewModel.state.value.phase == JanitorSignInPhase.SignedIn }

      assertTrue(coordinator.isSignedIn())
      assertEquals(1, webStorage.clearedCount)
    }
  }

  @Test
  fun offlineAndUnreadableFailuresClearWebStorageShowExpectedPhasesAndRetryReloads() = runBlocking {
    LiveLibrary.use { live ->
      val vault = live.koin.get<KeyVault>()
      val store = live.koin.get<JanitorSessionStore>()
      val keysUnlock = live.koin.get<KeysUnlock>()
      val webStorage = RecordingWebStorage()
      val coordinator = JanitorSessionCoordinator(webStorage, store)
      val viewModel = JanitorSignInViewModel(coordinator, vault, keysUnlock, live.koin.get<ApplicationScope>())

      viewModel.onWebViewResult(JanitorSignInResult.Failed(JanitorFailure.Offline))
      awaitCondition { viewModel.state.value.phase == JanitorSignInPhase.LoadFailed }
      assertEquals(0, viewModel.state.value.attempt)
      assertEquals(1, webStorage.clearedCount)

      viewModel.onRetry()
      assertEquals(JanitorSignInPhase.WebView, viewModel.state.value.phase)
      assertEquals(1, viewModel.state.value.attempt)

      viewModel.onWebViewResult(JanitorSignInResult.Failed(JanitorFailure.Unreadable))
      awaitCondition { viewModel.state.value.phase == JanitorSignInPhase.KeepFailed }
      assertEquals(2, webStorage.clearedCount)
      assertFalse(coordinator.isSignedIn())
    }
  }

  @Test
  fun disallowedDebugHostShowsLoadFailedRatherThanKeepFailed() = runBlocking {
    LiveLibrary.use { live ->
      val vault = live.koin.get<KeyVault>()
      val store = live.koin.get<JanitorSessionStore>()
      val keysUnlock = live.koin.get<KeysUnlock>()
      val disallowedSwitches = object : DebugSwitches {
        override fun isOn(switch: DebugSwitch): Boolean = false

        override fun take(signal: DebugSignal): Boolean = false

        override fun string(setting: DebugSetting): String? = when (setting) {
          JanitorDebugSetting.ApiBaseUrl -> "https://evil.example"
          else -> null
        }
      }
      val coordinator = JanitorSessionCoordinator(RecordingWebStorage(), store, disallowedSwitches)
      val viewModel = JanitorSignInViewModel(coordinator, vault, keysUnlock, live.koin.get<ApplicationScope>())

      assertNull(viewModel.state.value.loginUrl)
      assertEquals(JanitorSignInPhase.LoadFailed, viewModel.state.value.phase)

      viewModel.onRetry()
      assertEquals(JanitorSignInPhase.LoadFailed, viewModel.state.value.phase)
    }
  }

  @Test
  fun lockedPassphraseVaultSavesPendingSessionOnUnlockAndMovesToKeepFailedWhenDismissed() = runBlocking {
    LiveLibrary.use(keychain = NoKeychain) { live ->
      live.koin.get<KeyVault>().prepare()
      live.koin.get<KeyVault>().setPassphrase("correct horse".toCharArray())
      live.restart()

      val vault = live.koin.get<KeyVault>()
      val store = live.koin.get<JanitorSessionStore>()
      val keysUnlock = live.koin.get<KeysUnlock>()
      val coordinator = JanitorSessionCoordinator(RecordingWebStorage(), store)
      val viewModel = JanitorSignInViewModel(coordinator, vault, keysUnlock, live.koin.get<ApplicationScope>())

      awaitCondition { viewModel.state.value.unlockPrompt != null }
      viewModel.onUnlockIntent(PassphraseIntent.Cancel)
      awaitCondition { viewModel.state.value.unlockPrompt == null }
      assertEquals(JanitorSignInPhase.WebView, viewModel.state.value.phase)

      viewModel.onWebViewResult(JanitorSignInResult.SignedIn(JanitorSession(TOKEN, EXPIRES)))
      awaitCondition { viewModel.state.value.unlockPrompt != null }
      viewModel.onUnlockIntent(PassphraseIntent.Cancel)
      awaitCondition { viewModel.state.value.unlockPrompt == null }
      assertEquals(JanitorSignInPhase.KeepFailed, viewModel.state.value.phase)

      viewModel.onRetry()
      assertEquals(JanitorSignInPhase.WebView, viewModel.state.value.phase)
      assertEquals(1, viewModel.state.value.attempt)

      viewModel.onWebViewResult(JanitorSignInResult.SignedIn(JanitorSession(TOKEN, EXPIRES)))
      awaitCondition { viewModel.state.value.unlockPrompt != null }
      assertNotNull(viewModel.state.value.unlockPrompt)
      viewModel.onUnlockIntent(PassphraseIntent.Type(SecretText("correct horse")))
      viewModel.onUnlockIntent(PassphraseIntent.Submit)
      awaitCondition { viewModel.state.value.phase == JanitorSignInPhase.SignedIn }
      assertNull(viewModel.state.value.unlockPrompt)
      assertTrue(coordinator.isSignedIn())
    }
  }

  @Test
  fun damagedDeviceKeysetShowsKeysUnreadableWithNoStoredSession() = runBlocking {
    LiveLibrary.use { live ->
      live.koin.get<KeyVault>().prepare()
      val dir = live.koin.get<LibraryDirectory>().path()
      Files.write(dir.resolve("keys").resolve("keyset-device.json"), "damaged".encodeToByteArray())
      live.restart()

      val vault = live.koin.get<KeyVault>()
      val store = live.koin.get<JanitorSessionStore>()
      val keysUnlock = live.koin.get<KeysUnlock>()
      val coordinator = JanitorSessionCoordinator(RecordingWebStorage(), store)
      val viewModel = JanitorSignInViewModel(coordinator, vault, keysUnlock, live.koin.get<ApplicationScope>())

      viewModel.onWebViewResult(JanitorSignInResult.SignedIn(JanitorSession(TOKEN, EXPIRES)))
      awaitCondition { viewModel.state.value.phase == JanitorSignInPhase.KeysUnreadable }
      assertFalse(store.hasStoredSession())
    }
  }

  @Test
  fun clearingViewModelMidSaveFinishesSaveOnAppScopeAndSignalsSignIn() = runBlocking {
    LiveLibrary.use { live ->
      val vault = live.koin.get<KeyVault>()
      val store = live.koin.get<JanitorSessionStore>()
      val keysUnlock = live.koin.get<KeysUnlock>()
      val appScope = live.koin.get<ApplicationScope>()
      val clearStarted = CompletableDeferred<Unit>()
      val allowClearToFinish = CompletableDeferred<Unit>()
      val webStorage = RecordingWebStorage {
        clearStarted.complete(Unit)
        allowClearToFinish.await()
      }
      val coordinator = JanitorSessionCoordinator(webStorage, store)
      val viewModelStore = ViewModelStore()
      val viewModel = ViewModelProvider.create(
        store = viewModelStore,
        factory = object : ViewModelProvider.Factory {
          override fun <T : ViewModel> create(modelClass: KClass<T>, extras: CreationExtras): T {
            @Suppress("UNCHECKED_CAST")
            return JanitorSignInViewModel(coordinator, vault, keysUnlock, appScope) as T
          }
        },
      )[JanitorSignInViewModel::class]

      viewModel.onWebViewResult(JanitorSignInResult.SignedIn(JanitorSession(TOKEN, EXPIRES)))
      withTimeout(WAIT_MILLIS) { clearStarted.await() }
      viewModelStore.clear()
      allowClearToFinish.complete(Unit)

      awaitCondition { coordinator.signInVersion.value == 1 }
      assertTrue(coordinator.isSignedIn())
      assertEquals(1, webStorage.clearedCount)
    }
  }

  private suspend fun awaitCondition(predicate: () -> Boolean) {
    withTimeout(WAIT_MILLIS) {
      while (!predicate()) {
        delay(POLL_MILLIS)
      }
    }
  }
}

private class RecordingWebStorage(
  private val onClear: suspend () -> Unit = {},
) : JanitorWebStorage {
  var clearedCount: Int = 0

  override suspend fun clear() {
    onClear()
    clearedCount++
  }
}
