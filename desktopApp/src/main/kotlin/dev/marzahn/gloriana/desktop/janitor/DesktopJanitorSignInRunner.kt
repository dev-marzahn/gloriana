package dev.marzahn.gloriana.desktop.janitor

import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.janitor.JanitorFailure
import dev.marzahn.gloriana.logic.janitor.JanitorHostPolicy
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInResult
import dev.marzahn.gloriana.logic.janitor.signin.JanitorWebStorage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

private const val PROCESS_DESTROY_WAIT_MS = 1_500L

private class SignInHelperFailure : Exception()

internal fun interface DesktopJanitorSignInRunner {
  suspend fun run(loginUrl: String, apiBaseUrl: String): JanitorSignInResult
}

internal interface ManagedSignInProcess {
  fun destroy()
}

internal class DesktopJanitorSignInProcesses {
  private val active = CopyOnWriteArrayList<ManagedSignInProcess>()

  fun track(process: ManagedSignInProcess) {
    active.add(process)
  }

  fun untrack(process: ManagedSignInProcess) {
    active.remove(process)
  }

  internal fun activeCount(): Int = active.size

  fun terminateAll() {
    val snapshot = active.toList()
    active.removeAll(snapshot.toSet())
    snapshot.forEach { process -> fallingBackTo(Unit, process::destroy) }
  }
}

internal class DesktopJanitorWebStorage(
  private val processes: DesktopJanitorSignInProcesses,
  private val processWaits: CoroutineDispatcher = Dispatchers.IO,
) : JanitorWebStorage {
  override suspend fun clear() {
    withContext(processWaits) {
      processes.terminateAll()
    }
  }
}

internal class DesktopJanitorSignInProcessRunner(
  private val processes: DesktopJanitorSignInProcesses,
  private val problemLog: ProblemLog,
  private val commandBuilder: (loginUrl: String, apiBaseUrl: String) -> List<String> = { loginUrl, apiBaseUrl ->
    DesktopJanitorSignInLaunch.buildHelperCommand(loginUrl, apiBaseUrl)
  },
  private val processWaits: CoroutineDispatcher = Dispatchers.IO,
) : DesktopJanitorSignInRunner {
  override suspend fun run(loginUrl: String, apiBaseUrl: String): JanitorSignInResult {
    if (!JanitorHostPolicy.isAllowedLoginUrl(loginUrl, apiBaseUrl)) {
      return JanitorSignInResult.Failed(JanitorFailure.DisallowedHost)
    }
    return withContext(processWaits) {
      val command = commandBuilder(loginUrl, apiBaseUrl)
      val process = failingAs<Process?>(null) {
        ProcessBuilder(command)
          .redirectError(ProcessBuilder.Redirect.DISCARD)
          .start()
      } ?: return@withContext JanitorSignInResult.Failed(JanitorFailure.Offline)

      val handle = object : ManagedSignInProcess {
        override fun destroy() {
          terminateProcess(process)
        }
      }
      processes.track(handle)
      val terminator = launch(start = CoroutineStart.UNDISPATCHED) {
        try {
          awaitCancellation()
        } finally {
          terminateProcess(process)
        }
      }
      try {
        val output = readUntilExit(process)
        DesktopJanitorSignInProtocol.decodeProblemStacks(output).forEach { stack ->
          problemLog.record(
            "A failure in the sign-in window was replaced by a fallback: $stack",
            SignInHelperFailure(),
          )
        }
        DesktopJanitorSignInProtocol.decode(output) ?: JanitorSignInResult.Failed(JanitorFailure.Offline)
      } catch (failure: IOException) {
        currentCoroutineContext().ensureActive()
        throw failure
      } finally {
        terminator.cancel()
        processes.untrack(handle)
      }
    }
  }
}

private fun readUntilExit(process: Process): String {
  val text = process.inputStream.bufferedReader().use { it.readText() }
  process.waitFor()
  return text
}

private fun terminateProcess(process: Process) {
  if (!process.isAlive) return
  process.destroy()
  if (!process.waitFor(PROCESS_DESTROY_WAIT_MS, TimeUnit.MILLISECONDS)) {
    process.destroyForcibly()
  }
}
