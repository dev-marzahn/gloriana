package dev.marzahn.gloriana.logic.janitor.signin

import dev.marzahn.gloriana.logic.janitor.JanitorFailure
import dev.marzahn.gloriana.logic.janitor.JanitorSession
import dev.marzahn.gloriana.logic.janitor.JanitorSessionLookup
import dev.marzahn.gloriana.logic.keys.ErasingResult
import dev.marzahn.gloriana.logic.keys.KeyFileResult
import dev.marzahn.gloriana.logic.keys.KeysOpening
import dev.marzahn.gloriana.logic.keys.OpenResult
import dev.marzahn.gloriana.logic.keys.SessionSaveResult
import dev.marzahn.gloriana.logic.keys.VaultState
import dev.marzahn.gloriana.logic.keys.Vaults
import dev.marzahn.gloriana.logic.keys.passphrase
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.logging.Handler
import java.util.logging.Level
import java.util.logging.LogManager
import java.util.logging.LogRecord
import java.util.logging.SimpleFormatter
import kotlin.io.path.isRegularFile
import kotlin.io.path.readBytes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val SESSION_MARKER_TOKEN = "jwt-janitor-marker-9c4b2e7a1f8d"
private const val SESSION_EXPIRES_AT = 1_950_000_000L
private const val TEST_PASSPHRASE = "correct horse"

class JanitorSessionStoreTest {
  @TempDir
  lateinit var library: Path

  @Test
  fun signInSealsSessionAtRestNeverLogsItAndSignOutDeletesKeyBeforeCiphertext() = runTest {
    val vaults = Vaults(library)
    val vault = vaults.start()
    val store = JanitorSessionStore(vault)
    var clearedWebStorage = 0
    val coordinator = JanitorSessionCoordinator(
      webStorage = { clearedWebStorage++ },
      store = store,
    )

    val output = capturedOutput {
      assertFalse(coordinator.isSignedIn())
      assertEquals(
        JanitorSignInOutcome.SignedIn,
        coordinator.completeSignIn(
          JanitorSignInResult.SignedIn(JanitorSession(SESSION_MARKER_TOKEN, SESSION_EXPIRES_AT)),
        ),
      )
      assertTrue(coordinator.isSignedIn())
      assertEquals(1, clearedWebStorage)

      val keyFile = library.resolve("keys").resolve("janitor-key.json")
      val ciphertextFile = library.resolve("keys").resolve("janitor-session.json")
      assertTrue(Files.isRegularFile(keyFile))
      assertTrue(Files.isRegularFile(ciphertextFile))
      assertEquals(emptyList(), filesHoldingMarker(SESSION_MARKER_TOKEN))

      val savedCiphertextFile = Files.readAllBytes(ciphertextFile)
      val lookedUp = assertIs<JanitorSessionLookup.SignedIn>(store.current())
      assertEquals(JanitorSession(SESSION_MARKER_TOKEN, SESSION_EXPIRES_AT), lookedUp.session)

      assertEquals(KeyFileResult.Done, coordinator.signOut())
      assertFalse(coordinator.isSignedIn())
      assertEquals(2, clearedWebStorage)
      assertFalse(Files.exists(keyFile))
      assertFalse(Files.exists(ciphertextFile))
      assertEquals(JanitorSessionLookup.SignedOut, store.current())

      Files.write(ciphertextFile, savedCiphertextFile)
      assertEquals(OpenResult.Missing, vault.janitorSession.load())
      val restarted = vaults.start()
      assertEquals(OpenResult.Missing, restarted.janitorSession.load())
    }
    assertFalse(output.holdsMarker(SESSION_MARKER_TOKEN))
  }

  @Test
  fun startupSweepDeletesOrphanedSessionFileWhenKeyIsGone() = runTest {
    val vaults = Vaults(library)
    val vault = vaults.start()
    val store = JanitorSessionStore(vault)
    val coordinator = JanitorSessionCoordinator(NoOpJanitorWebStorage, store)

    assertEquals(
      JanitorSignInOutcome.SignedIn,
      coordinator.completeSignIn(
        JanitorSignInResult.SignedIn(JanitorSession(SESSION_MARKER_TOKEN, SESSION_EXPIRES_AT)),
      ),
    )

    val keyFile = library.resolve("keys").resolve("janitor-key.json")
    val ciphertextFile = library.resolve("keys").resolve("janitor-session.json")
    Files.delete(keyFile)
    assertTrue(Files.isRegularFile(ciphertextFile))

    val restarted = vaults.start()
    restarted.prepare(KeysOpening.IfPassphraseProtected)
    assertFalse(Files.exists(ciphertextFile))
  }

  @Test
  fun passphraseLockAndResetClearJanitorSession() = runTest {
    val vaults = Vaults(library).apply { keychain.noKeychain = true }
    val firstVault = vaults.start()
    val firstStore = JanitorSessionStore(firstVault)
    val firstCoordinator = JanitorSessionCoordinator(NoOpJanitorWebStorage, firstStore)
    val session = JanitorSession(SESSION_MARKER_TOKEN, SESSION_EXPIRES_AT)

    assertEquals(
      JanitorSignInOutcome.NeedsPassphrase,
      firstCoordinator.completeSignIn(JanitorSignInResult.SignedIn(session)),
    )

    firstVault.setPassphrase(TEST_PASSPHRASE.passphrase())
    assertEquals(
      JanitorSignInOutcome.SignedIn,
      firstCoordinator.completeSignIn(JanitorSignInResult.SignedIn(session)),
    )

    val lockedVault = vaults.start()
    val lockedStore = JanitorSessionStore(lockedVault)
    assertEquals(VaultState.Locked, lockedVault.prepare(KeysOpening.IfStored))
    assertEquals(JanitorSessionLookup.KeysLocked, lockedStore.current())

    assertEquals(ErasingResult.Done, lockedVault.reset("another passphrase".passphrase()))
    assertFalse(Files.exists(library.resolve("keys").resolve("janitor-key.json")))
    assertFalse(Files.exists(library.resolve("keys").resolve("janitor-session.json")))
    assertEquals(JanitorSessionLookup.SignedOut, lockedStore.current())
  }

  @Test
  fun startOverDeletesJanitorSession() = runTest {
    val vaults = Vaults(library)
    val firstVault = vaults.start()
    val firstStore = JanitorSessionStore(firstVault)
    val session = JanitorSession(SESSION_MARKER_TOKEN, SESSION_EXPIRES_AT)
    assertEquals(
      JanitorSignInOutcome.SignedIn,
      JanitorSessionCoordinator(NoOpJanitorWebStorage, firstStore)
        .completeSignIn(JanitorSignInResult.SignedIn(session)),
    )

    val keysetFile = library.resolve("keys").resolve("keyset-device.json")
    Files.write(keysetFile, "not-a-valid-keyset".encodeToByteArray())

    val damagedVault = vaults.start()
    val damagedStore = JanitorSessionStore(damagedVault)
    assertEquals(JanitorSessionLookup.KeysUnavailable, damagedStore.current())
    assertEquals(
      JanitorSignInOutcome.KeysUnreadable,
      JanitorSessionCoordinator(NoOpJanitorWebStorage, damagedStore)
        .completeSignIn(JanitorSignInResult.SignedIn(session)),
    )

    assertEquals(ErasingResult.Done, damagedVault.replaceDeviceKeyset())
    assertFalse(Files.exists(library.resolve("keys").resolve("janitor-key.json")))
    assertFalse(Files.exists(library.resolve("keys").resolve("janitor-session.json")))
    assertEquals(JanitorSessionLookup.SignedOut, damagedStore.current())
  }

  @Test
  fun cancelledAndFailedSignInClearWebStorageAndStoreNothing() = runTest {
    val vaults = Vaults(library)
    val vault = vaults.start()
    val store = JanitorSessionStore(vault)
    var clearedCount = 0
    val coordinator = JanitorSessionCoordinator(
      webStorage = { clearedCount++ },
      store = store,
    )

    assertEquals(JanitorSignInOutcome.Cancelled, coordinator.completeSignIn(JanitorSignInResult.Cancelled))
    assertEquals(1, clearedCount)
    assertFalse(coordinator.isSignedIn())

    assertEquals(
      JanitorSignInOutcome.Failed(JanitorFailure.Offline),
      coordinator.completeSignIn(JanitorSignInResult.Failed(JanitorFailure.Offline)),
    )
    assertEquals(2, clearedCount)
    assertFalse(coordinator.isSignedIn())

    assertEquals(
      JanitorSignInOutcome.Failed(JanitorFailure.Unreadable),
      coordinator.completeSignIn(JanitorSignInResult.Failed(JanitorFailure.Unreadable)),
    )
    assertEquals(3, clearedCount)
    assertFalse(coordinator.isSignedIn())
  }

  @Test
  fun writeFailureErasesKeyAndReturnsKeepFailedInsteadOfKeychainUnavailable() = runTest {
    val vaults = Vaults(library)
    val vault = vaults.start()
    vault.prepare()
    val store = JanitorSessionStore(vault)
    val coordinator = JanitorSessionCoordinator(NoOpJanitorWebStorage, store)
    val keysDir = library.resolve("keys")
    val blockingDir = keysDir.resolve("janitor-session.json")
    Files.createDirectories(blockingDir)
    Files.write(blockingDir.resolve("blocker"), byteArrayOf(1))

    val session = JanitorSession(SESSION_MARKER_TOKEN, SESSION_EXPIRES_AT)
    assertEquals(JanitorSessionSaveResult.WriteFailed, store.save(session))
    assertFalse(Files.exists(keysDir.resolve("janitor-key.json")))

    assertEquals(
      JanitorSignInOutcome.KeepFailed,
      coordinator.completeSignIn(JanitorSignInResult.SignedIn(session)),
    )
    assertFalse(Files.exists(keysDir.resolve("janitor-key.json")))
  }

  @Test
  fun malformedStoredPayloadErasesSessionAndReturnsSignedOut() = runTest {
    val vaults = Vaults(library)
    val vault = vaults.start()
    val store = JanitorSessionStore(vault)
    val keysDir = library.resolve("keys")
    val keyFile = keysDir.resolve("janitor-key.json")
    val sessionFile = keysDir.resolve("janitor-session.json")

    assertEquals(SessionSaveResult.Saved, vault.janitorSession.save("not-json"))
    assertTrue(Files.isRegularFile(keyFile))
    assertTrue(Files.isRegularFile(sessionFile))
    assertEquals(JanitorSessionLookup.SignedOut, store.current())
    assertFalse(Files.exists(keyFile))
    assertFalse(Files.exists(sessionFile))
    assertFalse(store.hasStoredSession())

    assertEquals(
      SessionSaveResult.Saved,
      vault.janitorSession.save("""{"access_token":" ","expires_at":0}"""),
    )
    assertTrue(Files.isRegularFile(keyFile))
    assertTrue(Files.isRegularFile(sessionFile))
    assertEquals(JanitorSessionLookup.SignedOut, store.current())
    assertFalse(Files.exists(keyFile))
    assertFalse(Files.exists(sessionFile))
    assertFalse(store.hasStoredSession())
  }

  private fun filesHoldingMarker(marker: String): List<Path> =
    library.toFile().walkTopDown()
      .map { it.toPath() }
      .filter { it.isRegularFile() }
      .filter { it.readBytes().holdsMarker(marker) }
      .toList()

  private inline fun capturedOutput(action: () -> Unit): ByteArray {
    val captured = ByteArrayOutputStream()
    val out = System.out
    val err = System.err
    val root = LogManager.getLogManager().getLogger("")
    val logged = SimpleCaptureHandler(captured)
    val level = root.level
    PrintStream(captured, true).use { stream ->
      System.setOut(stream)
      System.setErr(stream)
      root.addHandler(logged)
      root.level = Level.ALL
      try {
        action()
      } finally {
        root.removeHandler(logged)
        root.level = level
        System.setOut(out)
        System.setErr(err)
      }
    }
    return captured.toByteArray()
  }
}

private fun ByteArray.holdsMarker(marker: String): Boolean {
  val needles = listOf(
    marker.toByteArray(Charsets.UTF_8),
    marker.toByteArray(Charsets.UTF_16LE),
    marker.toByteArray(Charsets.UTF_16BE),
  )
  return needles.any { needle -> containsSequence(needle) }
}

private fun ByteArray.containsSequence(needle: ByteArray): Boolean =
  needle.isNotEmpty() && needle.size <= size && (0..(size - needle.size)).any { start ->
    needle.indices.all { offset -> this[start + offset] == needle[offset] }
  }

private class SimpleCaptureHandler(private val out: ByteArrayOutputStream) : Handler() {
  private val format = SimpleFormatter()

  init {
    level = Level.ALL
  }

  override fun publish(record: LogRecord) {
    out.write(format.format(record).encodeToByteArray())
  }

  override fun flush() = out.flush()

  override fun close() = Unit
}
