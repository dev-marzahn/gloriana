package dev.marzahn.gloriana.desktop.janitor

import dev.marzahn.gloriana.logic.janitor.JanitorFailure
import dev.marzahn.gloriana.logic.janitor.JanitorHostPolicy
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInResult
import dev.marzahn.gloriana.logic.janitor.signin.JanitorWebStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

private const val PROCESS_DESTROY_WAIT_MS = 1_500L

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
    snapshot.forEach { process -> runCatching { process.destroy() } }
  }
}

internal class DesktopJanitorWebStorage(
  private val processes: DesktopJanitorSignInProcesses,
) : JanitorWebStorage {
  override suspend fun clear() {
    withContext(Dispatchers.IO) {
      processes.terminateAll()
    }
  }
}

internal class DesktopJanitorSignInProcessRunner(
  private val processes: DesktopJanitorSignInProcesses,
  private val commandBuilder: (loginUrl: String, apiBaseUrl: String) -> List<String> = { loginUrl, apiBaseUrl ->
    DesktopJanitorSignInLaunch.buildHelperCommand(loginUrl, apiBaseUrl)
  },
) : DesktopJanitorSignInRunner {
  override suspend fun run(loginUrl: String, apiBaseUrl: String): JanitorSignInResult {
    if (!JanitorHostPolicy.isAllowedLoginUrl(loginUrl, apiBaseUrl)) {
      return JanitorSignInResult.Failed(JanitorFailure.DisallowedHost)
    }
    return withContext(Dispatchers.IO) {
      val command = commandBuilder(loginUrl, apiBaseUrl)
      val process = runCatching {
        ProcessBuilder(command)
          .redirectError(ProcessBuilder.Redirect.DISCARD)
          .start()
      }.getOrNull() ?: return@withContext JanitorSignInResult.Failed(JanitorFailure.Offline)

      val handle = object : ManagedSignInProcess {
        override fun destroy() {
          terminateProcess(process)
        }
      }
      processes.track(handle)
      val cancelHandle = currentCoroutineContext().job.invokeOnCompletion { cause ->
        if (cause != null) {
          terminateProcess(process)
        }
      }
      try {
        val output = process.inputStream.bufferedReader().use { it.readText() }
        process.waitFor()
        DesktopJanitorSignInProtocol.decode(output) ?: JanitorSignInResult.Failed(JanitorFailure.Offline)
      } finally {
        cancelHandle.dispose()
        processes.untrack(handle)
        terminateProcess(process)
      }
    }
  }
}

private fun terminateProcess(process: Process) {
  if (!process.isAlive) return
  process.destroy()
  if (!process.waitFor(PROCESS_DESTROY_WAIT_MS, TimeUnit.MILLISECONDS)) {
    process.destroyForcibly()
  }
}
