package dev.marzahn.gloriana.logic.janitor.signin

import dev.marzahn.gloriana.logic.janitor.JanitorFailure
import dev.marzahn.gloriana.logic.janitor.JanitorSession
import dev.marzahn.gloriana.logic.testing.RecordedFallbacks
import kotlinx.coroutines.CancellationException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val TRACKER_BASE_URL = "https://janitorai.com"
private const val TRACKER_TOKEN = "tracker-jwt-token"
private const val TRACKER_EXPIRES_AT = 1_955_555_555L

class JanitorSignInSessionTrackerTest {
  @Test
  fun googleOAuthReturningToLoginThenSpaHistoryPushSignsInAfterAsyncStorageWrite() {
    var scriptSession: JanitorSession? = null
    val pendingRetries = ArrayDeque<() -> Unit>()
    val results = mutableListOf<JanitorSignInResult>()
    val tracker = JanitorSignInSessionTracker(
      apiBaseUrl = TRACKER_BASE_URL,
      readCookieSession = { null },
      readScriptSession = { deliver -> deliver(scriptSession) },
      scheduleRetry = { _, action -> pendingRetries.addLast(action) },
      onTerminal = results::add,
      retryPolicy = JanitorSignInRetryPolicy(maxAttempts = 3, retryDelayMs = 100L),
    )

    tracker.onUrlChanged("$TRACKER_BASE_URL/login")
    tracker.onUrlChanged("https://accounts.google.com/v3/signin/identifier?redirect_uri=https%3A%2F%2Fsupabase.co")
    tracker.onUrlChanged("https://mcmzxtzommpnxkynddbo.supabase.co/auth/v1/callback?code=oauth-code")
    tracker.onUrlChanged("$TRACKER_BASE_URL/login?code=oauth-code")
    assertEquals(emptyList(), results)

    tracker.onUrlChanged("$TRACKER_BASE_URL/")
    assertEquals(emptyList(), results)
    assertEquals(1, pendingRetries.size)

    scriptSession = JanitorSession(TRACKER_TOKEN, TRACKER_EXPIRES_AT)
    pendingRetries.removeFirst().invoke()

    assertEquals(
      listOf<JanitorSignInResult>(JanitorSignInResult.SignedIn(JanitorSession(TRACKER_TOKEN, TRACKER_EXPIRES_AT))),
      results,
    )
  }

  @Test
  fun pageLoadedJoinsRunningProbeInsteadOfCancellingOrFailingEarly() {
    var scriptSession: JanitorSession? = null
    val pendingRetries = ArrayDeque<() -> Unit>()
    val results = mutableListOf<JanitorSignInResult>()
    val tracker = JanitorSignInSessionTracker(
      apiBaseUrl = TRACKER_BASE_URL,
      readCookieSession = { null },
      readScriptSession = { deliver -> deliver(scriptSession) },
      scheduleRetry = { _, action -> pendingRetries.addLast(action) },
      onTerminal = results::add,
      retryPolicy = JanitorSignInRetryPolicy(maxAttempts = 3, retryDelayMs = 100L),
    )

    tracker.onUrlChanged("$TRACKER_BASE_URL/")
    assertEquals(emptyList(), results)
    assertEquals(1, pendingRetries.size)

    tracker.onPageLoaded("$TRACKER_BASE_URL/")
    assertEquals(emptyList(), results)
    assertEquals(1, pendingRetries.size)

    scriptSession = JanitorSession(TRACKER_TOKEN, TRACKER_EXPIRES_AT)
    pendingRetries.removeFirst().invoke()

    assertEquals(
      listOf<JanitorSignInResult>(JanitorSignInResult.SignedIn(JanitorSession(TRACKER_TOKEN, TRACKER_EXPIRES_AT))),
      results,
    )
  }

  @Test
  fun googleOAuthImplicitFragmentOnLoginSignsInImmediately() {
    val results = mutableListOf<JanitorSignInResult>()
    val tracker = JanitorSignInSessionTracker(
      apiBaseUrl = TRACKER_BASE_URL,
      readCookieSession = { null },
      readScriptSession = { deliver -> deliver(null) },
      scheduleRetry = { _, _ -> },
      onTerminal = results::add,
    )

    tracker.onUrlChanged("$TRACKER_BASE_URL/login#access_token=$TRACKER_TOKEN&expires_at=$TRACKER_EXPIRES_AT")

    assertEquals(
      listOf<JanitorSignInResult>(JanitorSignInResult.SignedIn(JanitorSession(TRACKER_TOKEN, TRACKER_EXPIRES_AT))),
      results,
    )
  }

  @Test
  fun navigationLeftAppFailsSignInInsteadOfStayingSilent() {
    val results = mutableListOf<JanitorSignInResult>()
    val tracker = JanitorSignInSessionTracker(
      apiBaseUrl = TRACKER_BASE_URL,
      readCookieSession = { null },
      readScriptSession = { deliver -> deliver(null) },
      scheduleRetry = { _, _ -> },
      onTerminal = results::add,
    )

    assertTrue(JanitorSupabaseSessionParser.isAllowedNavigationScheme("https://accounts.google.com/v3/signin"))
    assertFalse(JanitorSupabaseSessionParser.isAllowedNavigationScheme("intent://janitorai.com/login#Intent;end"))
    assertEquals(emptyList(), results)

    tracker.onNavigationLeftApp()
    assertEquals(listOf<JanitorSignInResult>(JanitorSignInResult.Failed(JanitorFailure.Unreadable)), results)
  }

  @Test
  fun settledSpaNavigationWithUnreadableSessionFailsAfterRetries() {
    val pendingRetries = ArrayDeque<() -> Unit>()
    val results = mutableListOf<JanitorSignInResult>()
    val tracker = JanitorSignInSessionTracker(
      apiBaseUrl = TRACKER_BASE_URL,
      readCookieSession = { null },
      readScriptSession = { deliver -> deliver(null) },
      scheduleRetry = { _, action -> pendingRetries.addLast(action) },
      onTerminal = results::add,
      retryPolicy = JanitorSignInRetryPolicy(maxAttempts = 3, retryDelayMs = 100L),
    )

    tracker.onUrlChanged("$TRACKER_BASE_URL/")
    assertEquals(emptyList(), results)
    assertEquals(1, pendingRetries.size)

    pendingRetries.removeFirst().invoke()
    assertEquals(emptyList(), results)
    assertEquals(1, pendingRetries.size)

    pendingRetries.removeFirst().invoke()
    assertEquals(listOf<JanitorSignInResult>(JanitorSignInResult.Failed(JanitorFailure.Unreadable)), results)
    assertTrue(pendingRetries.isEmpty())
  }

  @Test
  fun aFailingCookieReadIsRecordedOnceForAllRetriesOfASignIn() {
    val results = mutableListOf<JanitorSignInResult>()
    val tracker = JanitorSignInSessionTracker(
      apiBaseUrl = TRACKER_BASE_URL,
      readCookieSession = { error("cookie $TRACKER_TOKEN") },
      readScriptSession = { deliver -> deliver(null) },
      scheduleRetry = { _, action -> action() },
      onTerminal = results::add,
      retryPolicy = JanitorSignInRetryPolicy(maxAttempts = 3, retryDelayMs = 0L),
    )

    RecordedFallbacks().use { fallbacks ->
      tracker.onUrlChanged("$TRACKER_BASE_URL/")

      assertEquals(listOf<JanitorSignInResult>(JanitorSignInResult.Failed(JanitorFailure.Unreadable)), results)
      assertContains(fallbacks.entries.single(), "java.lang.IllegalStateException")
      assertFalse(TRACKER_TOKEN in fallbacks.entries.single())
    }
  }

  @Test
  fun aCancelledReadIsThrownOnAndLeavesNoEntry() {
    val read = RetriedRead<JanitorSession> { throw CancellationException("left") }

    RecordedFallbacks().use { fallbacks ->
      assertFailsWith<CancellationException> { read.orNull() }

      assertEquals(emptyList(), fallbacks.entries)
    }
  }

  @Test
  fun redirectBackToLoginCancelsPendingSettledRetry() {
    val pendingRetries = ArrayDeque<() -> Unit>()
    val results = mutableListOf<JanitorSignInResult>()
    val tracker = JanitorSignInSessionTracker(
      apiBaseUrl = TRACKER_BASE_URL,
      readCookieSession = { null },
      readScriptSession = { deliver -> deliver(null) },
      scheduleRetry = { _, action -> pendingRetries.addLast(action) },
      onTerminal = results::add,
      retryPolicy = JanitorSignInRetryPolicy(maxAttempts = 2, retryDelayMs = 100L),
    )

    tracker.onUrlChanged("$TRACKER_BASE_URL/")
    assertEquals(1, pendingRetries.size)

    tracker.onUrlChanged("$TRACKER_BASE_URL/login")
    pendingRetries.removeFirst().invoke()

    assertEquals(emptyList(), results)
  }

  @Test
  fun concurrentWindowCloseAndProbeCompletionEmitOnlyOnce() {
    val rounds = 20_000
    val trackers = ArrayList<JanitorSignInSessionTracker>(rounds)
    val deliveries = ArrayList<(JanitorSession?) -> Unit>(rounds)
    val counts = Array(rounds) { AtomicInteger(0) }
    val session = JanitorSession(TRACKER_TOKEN, TRACKER_EXPIRES_AT)

    repeat(rounds) { i ->
      var deliverRef: ((JanitorSession?) -> Unit)? = null
      val tracker = JanitorSignInSessionTracker(
        apiBaseUrl = TRACKER_BASE_URL,
        readCookieSession = { null },
        readScriptSession = { deliver -> deliverRef = deliver },
        scheduleRetry = { _, _ -> },
        onTerminal = { counts[i].incrementAndGet() },
      )
      tracker.onUrlChanged("$TRACKER_BASE_URL/")
      trackers.add(tracker)
      deliveries.add(requireNotNull(deliverRef))
    }

    val stage = AtomicInteger(-1)
    val workerThread = thread {
      for (i in 0 until rounds) {
        while (stage.get() < i) {
          Thread.onSpinWait()
        }
        deliveries[i](session)
      }
    }
    val edtThread = thread {
      for (i in 0 until rounds) {
        stage.set(i)
        trackers[i].onClosed()
      }
    }
    workerThread.join()
    edtThread.join()

    val doubleEmits = counts.count { it.get() != 1 }
    assertEquals(0, doubleEmits, "Expected single terminal emission in every round, got $doubleEmits mismatches")
  }

  @Test
  fun defaultHandoffTimeoutMatchesRetryBudgetCoveringRecordedPhoneFlow() {
    val recordedPhoneHandoffMs = 1_204L
    assertEquals(
      JanitorSignInRetryPolicy.DEFAULT_MAX_ATTEMPTS * JanitorSignInRetryPolicy.DEFAULT_RETRY_DELAY_MS,
      JanitorSignInRetryPolicy.DEFAULT_HANDOFF_TIMEOUT_MS,
    )
    assertTrue(JanitorSignInRetryPolicy.DEFAULT_HANDOFF_TIMEOUT_MS > recordedPhoneHandoffMs * 2)
  }
}
