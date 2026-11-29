package dev.marzahn.gloriana.android.tasks

import android.annotation.SuppressLint
import android.app.ForegroundServiceStartNotAllowedException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import dev.marzahn.gloriana.logic.tasks.KeepAlive
import dev.marzahn.gloriana.logic.tasks.KeepAliveLosses
import dev.marzahn.gloriana.logic.tasks.TaskHold
import dev.marzahn.gloriana.logic.tasks.BackgroundNotice
import dev.marzahn.gloriana.ui.tasks.DrawnNotice
import dev.marzahn.gloriana.ui.tasks.drawn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlin.time.Duration.Companion.minutes

private val cpuHeldAtMostPerTask = 30.minutes

internal const val SESSION_EXTRA = "session"

internal const val NO_SESSION = 0

internal class KeepAliveSession(
  val id: Int,
  val opening: DrawnNotice,
  val shown: Flow<DrawnNotice?>,
  val losses: KeepAliveLosses,
)

internal sealed interface LatestSession {
  val session: KeepAliveSession

  class Held(override val session: KeepAliveSession) : LatestSession

  class Ended(override val session: KeepAliveSession) : LatestSession
}

internal inline fun <T> foregroundStartOr(refused: T, sdk: Int, start: () -> T): T = try {
  start()
} catch (failure: IllegalStateException) {
  if (!isForegroundStartRefusal(failure, sdk)) throw failure
  refused
}

@SuppressLint("NewApi")
internal fun isForegroundStartRefusal(failure: IllegalStateException, sdk: Int): Boolean =
  sdk >= Build.VERSION_CODES.S && failure is ForegroundServiceStartNotAllowedException

enum class ServiceStart { Started, Refused }

fun interface TaskServiceStart {
  fun start(session: Int): ServiceStart

  companion object {
    fun of(context: Context) = TaskServiceStart { session ->
      foregroundStartOr(ServiceStart.Refused, Build.VERSION.SDK_INT) {
        context.startForegroundService(Intent(context, TaskService::class.java).putExtra(SESSION_EXTRA, session))
        ServiceStart.Started
      }
    }
  }
}

fun interface WakeLocks {
  fun acquire(): TaskHold

  companion object {
    fun of(context: Context) = WakeLocks {
      val power = context.getSystemService(PowerManager::class.java)
      val lock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gloriana:task").apply {
        setReferenceCounted(false)
        acquire(cpuHeldAtMostPerTask.inWholeMilliseconds)
      }
      TaskHold { lock.release() }
    }
  }
}

fun interface NoticeDrawing {
  suspend fun draw(notice: BackgroundNotice): DrawnNotice

  companion object {
    val Strings = NoticeDrawing { it.drawn() }
  }
}

class AndroidKeepAlive(
  private val service: TaskServiceStart,
  private val wakeLocks: WakeLocks,
  private val drawing: NoticeDrawing,
) : KeepAlive {
  private val latest = MutableStateFlow<LatestSession?>(null)
  private var started = NO_SESSION

  internal val latestSession: StateFlow<LatestSession?> = latest.asStateFlow()

  override suspend fun start(shown: Flow<BackgroundNotice?>, losses: KeepAliveLosses) {
    val drawnShown = shown.map { notice -> notice?.let { drawing.draw(it) } }
    val session = KeepAliveSession(++started, drawing.draw(BackgroundNotice.Starting), drawnShown, losses)
    latest.value = LatestSession.Held(session)
    if (service.start(session.id) == ServiceStart.Refused) losses.refused()
  }

  override fun stop() {
    latest.update { it?.let { last -> LatestSession.Ended(last.session) } }
  }

  override fun holdWhileRunning(): TaskHold = wakeLocks.acquire()
}
