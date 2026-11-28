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
  private val sessions = MutableStateFlow<KeepAliveSession?>(first)
  private var lastOpening = first.opening
  private val foreground = RecordingForeground()

  private fun TestScope.tasks() =
    TaskForeground(
      sessions,
      { lastOpening },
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
    sessions.value = session(2, MutableStateFlow(null), later)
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
    sessions.value = null
    tasks.timedOut()
    assertEquals(emptyList(), losses.reported)
  }

  @Test
  fun `the notification follows the session's notice and leaves when the session ends`() = runTest {
    val tasks = tasks()
    tasks.started(session = 1)
    shown.value = importing(1, of = 2)
    shown.value = importing(2, of = 2)
    sessions.value = null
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
    sessions.value = session(2, MutableStateFlow(null), losses)
    tasks.started(session = 2)
    assertEquals("enter opening 2", foreground.events.last())
  }

  @Test
  fun `a start that comes after its session ended enters with that session's notice and leaves`() = runTest {
    sessions.value = null
    tasks().started(session = 1)
    assertEquals(listOf("enter opening 1", "leave"), foreground.events)
  }

  @Test
  fun `a start before any session enters with the starting notice and leaves`() = runTest {
    sessions.value = null
    lastOpening = notice("Working in the background")
    tasks().started(session = NO_SESSION)
    assertEquals(listOf("enter Working in the background", "leave"), foreground.events)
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
    keepAlive.start(BackgroundNotice.Starting, MutableStateFlow(null), losses)
    assertEquals(listOf("refused"), losses.reported)
  }

  @Test
  fun `a session draws its opening notice and every notice shown after it`() = runTest {
    val shown = MutableStateFlow<BackgroundNotice?>(BackgroundNotice.Replies(chats = 2))
    keepAlive.start(BackgroundNotice.Starting, shown, losses)
    val session = checkNotNull(keepAlive.session.value)
    assertEquals(notice("Starting"), session.opening)
    assertEquals(notice("Replies(chats=2)"), session.shown.first())
  }

  @Test
  fun `before any session the last opening is the drawn starting notice`() {
    assertEquals(notice("Starting"), keepAlive.lastOpening())
  }

  @Test
  fun `after a session the last opening is that session's opening`() = runTest {
    keepAlive.start(BackgroundNotice.Replies(chats = 2), MutableStateFlow(null), losses)
    keepAlive.stop()
    assertEquals(notice("Replies(chats=2)"), keepAlive.lastOpening())
  }

  @Test
  fun `each start names a new session and stop ends it`() = runTest {
    keepAlive.start(BackgroundNotice.Starting, MutableStateFlow(null), losses)
    keepAlive.stop()
    keepAlive.start(BackgroundNotice.Starting, MutableStateFlow(null), losses)
    assertEquals(listOf(1, 2), startedSessions)
    assertEquals(2, keepAlive.session.value?.id)
    keepAlive.stop()
    assertEquals(null, keepAlive.session.value)
    assertEquals(2, keepAlive.lastStarted?.id)
    assertEquals(emptyList(), losses.reported)
  }
}
