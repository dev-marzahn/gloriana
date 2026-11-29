package dev.marzahn.gloriana.android.tasks

import android.app.ForegroundServiceStartNotAllowedException
import android.os.Build
import dev.marzahn.gloriana.logic.tasks.KeepAliveLosses
import dev.marzahn.gloriana.logic.tasks.TaskHold
import dev.marzahn.gloriana.logic.tasks.BackgroundNotice
import dev.marzahn.gloriana.ui.tasks.DrawnNotice
import dev.marzahn.gloriana.ui.tasks.NoticeTap
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

private class RecordingLosses : KeepAliveLosses {
  val reported = mutableListOf<String>()

  override fun refused() {
    reported += "refused"
  }

  override fun backgroundTimeRanOut() {
    reported += "background time ran out"
  }
}

private class RecordingForeground : Foreground {
  val events = mutableListOf<String>()
  var refuses = false

  override fun enter(notice: DrawnNotice): Boolean {
    events += "enter ${notice.text ?: notice.title}"
    return !refuses
  }

  override fun show(notice: DrawnNotice) {
    events += "show ${notice.text ?: notice.title}"
  }

  override fun leave() {
    events += "leave"
  }
}

private fun notice(title: String, text: String? = null) = DrawnNotice(title, text, progress = null, NoticeTap.App)

private fun importing(file: Int, of: Int) = notice("Importing Character Cards", "$file of $of")

private fun session(id: Int, shown: MutableStateFlow<DrawnNotice?>, losses: KeepAliveLosses) =
  KeepAliveSession(id, notice("opening $id"), shown, losses)

@OptIn(ExperimentalCoroutinesApi::class)
class TaskForegroundTest {
  private val losses = RecordingLosses()
  private val shown = MutableStateFlow<DrawnNotice?>(null)
  private val first = session(1, shown, losses)
  private val latestSession = MutableStateFlow<LatestSession?>(LatestSession.Held(first))
  private val foreground = RecordingForeground()

  private fun TestScope.tasks() =
    TaskForeground(
      latestSession,
      foreground,
      backgroundScope + UnconfinedTestDispatcher(testScheduler),
    )

  @Test
  fun `the service enters the foreground with the session's opening notice`() = runTest {
    tasks().started(session = 1)
    assertEquals(listOf("enter opening 1"), foreground.events)
  }

  @Test
  fun `a refused foreground start tells its own session and stops the service`() = runTest {
    foreground.refuses = true
    tasks().started(session = 1)
    assertEquals(listOf("refused"), losses.reported)
    assertEquals(listOf("enter opening 1", "leave"), foreground.events)
  }

  @Test
  fun `a refused start of an earlier session tells the current one nothing`() = runTest {
    val later = RecordingLosses()
    latestSession.value = LatestSession.Held(session(2, MutableStateFlow(null), later))
    foreground.refuses = true
    tasks().started(session = 1)
    assertEquals(emptyList(), later.reported)
    assertEquals(emptyList(), losses.reported)
  }

  @Test
  fun `the system's time-out leaves the foreground and winds the tasks down`() = runTest {
    val tasks = tasks()
    tasks.started(session = 1)
    tasks.timedOut()
    assertEquals(listOf("background time ran out"), losses.reported)
    assertEquals(listOf("enter opening 1", "leave"), foreground.events)
  }

  @Test
  fun `a time-out after the session ended tells nobody`() = runTest {
    val tasks = tasks()
    tasks.started(session = 1)
    latestSession.value = LatestSession.Ended(first)
    tasks.timedOut()
    assertEquals(emptyList(), losses.reported)
  }

  @Test
  fun `the notification follows the session's notice and leaves when the session ends`() = runTest {
    val tasks = tasks()
    tasks.started(session = 1)
    shown.value = importing(1, of = 2)
    shown.value = importing(2, of = 2)
    latestSession.value = LatestSession.Ended(first)
    assertEquals(listOf("enter opening 1", "show 1 of 2", "show 2 of 2", "leave"), foreground.events)
  }

  @Test
  fun `a later start keeps the notice already shown`() = runTest {
    val tasks = tasks()
    tasks.started(session = 1)
    shown.value = importing(1, of = 2)
    tasks.started(session = 1)
    assertEquals(listOf("enter opening 1", "show 1 of 2", "enter 1 of 2"), foreground.events)
  }

  @Test
  fun `a new session's start never shows the notice of the session before`() = runTest {
    val tasks = tasks()
    tasks.started(session = 1)
    shown.value = importing(1, of = 2)
    latestSession.value = LatestSession.Held(session(2, MutableStateFlow(null), losses))
    tasks.started(session = 2)
    assertEquals("enter opening 2", foreground.events.last())
  }

  @Test
  fun `a start that comes after its session ended enters with that session's notice and leaves`() = runTest {
    latestSession.value = LatestSession.Ended(first)
    tasks().started(session = 1)
    assertEquals(listOf("enter opening 1", "leave"), foreground.events)
  }

  @Test
  fun `a start before any session leaves without a notice`() = runTest {
    latestSession.value = null
    tasks().started(session = NO_SESSION)
    assertEquals(listOf("leave"), foreground.events)
  }
}

class ForegroundStartTest {
  private val refusal = ForegroundServiceStartNotAllowedException("not allowed")

  @Test
  fun `a refused foreground start from Android 12 on gives the refused answer`() {
    assertEquals("refused", foregroundStartOr("refused", Build.VERSION_CODES.S) { throw refusal })
  }

  @Test
  fun `a start that goes through gives its own answer`() {
    assertEquals("started", foregroundStartOr("refused", Build.VERSION_CODES.S) { "started" })
  }

  @Test
  fun `before Android 12 nothing counts as a refusal`() {
    assertFailsWith<IllegalStateException> { foregroundStartOr("refused", Build.VERSION_CODES.R) { throw refusal } }
  }

  @Test
  fun `any other failure is passed on`() {
    assertFailsWith<IllegalStateException> {
      foregroundStartOr("refused", Build.VERSION_CODES.S) { throw IllegalStateException("broken") }
    }
  }
}

class AndroidKeepAliveTest {
  private val losses = RecordingLosses()
  private var answer = ServiceStart.Started
  private val startedSessions = mutableListOf<Int>()
  private val keepAlive = AndroidKeepAlive(
    { session -> answer.also { startedSessions += session } },
    { TaskHold { } },
    { background -> notice(background.toString()) },
  )

  @Test
  fun `a refused service start is reported as refused`() = runTest {
    answer = ServiceStart.Refused
    keepAlive.start(MutableStateFlow(null), losses)
    assertEquals(listOf("refused"), losses.reported)
  }

  @Test
  fun `a session opens on the starting notice and draws every notice shown after it`() = runTest {
    val shown = MutableStateFlow<BackgroundNotice?>(BackgroundNotice.Replies(chats = 2))
    keepAlive.start(shown, losses)
    val session = assertIs<LatestSession.Held>(keepAlive.latestSession.value).session
    assertEquals(notice("Starting"), session.opening)
    assertEquals(notice("Replies(chats=2)"), session.shown.first())
  }

  @Test
  fun `each start names a new session and stop keeps it as the latest, no longer held`() = runTest {
    keepAlive.start(MutableStateFlow(null), losses)
    keepAlive.stop()
    keepAlive.start(MutableStateFlow(null), losses)
    assertEquals(listOf(1, 2), startedSessions)
    assertEquals(2, assertIs<LatestSession.Held>(keepAlive.latestSession.value).session.id)
    keepAlive.stop()
    assertEquals(2, assertIs<LatestSession.Ended>(keepAlive.latestSession.value).session.id)
    assertEquals(emptyList(), losses.reported)
  }
}
