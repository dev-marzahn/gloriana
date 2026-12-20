import java.util.concurrent.TimeUnit

internal sealed interface CommandOutcome {
  data class Completed(val exitCode: Int) : CommandOutcome
  data object TimedOut : CommandOutcome
  data object Cancelled : CommandOutcome
  data class StartFailed(val errorType: String) : CommandOutcome
}

internal fun interface DeviceCommandRunner {
  fun run(command: List<String>, timeoutMs: Long, onLine: (String) -> Unit): CommandOutcome
}

internal object ProcessDeviceCommandRunner : DeviceCommandRunner {
  private const val CLEANUP_WAIT_MS = 1_000L

  override fun run(command: List<String>, timeoutMs: Long, onLine: (String) -> Unit): CommandOutcome {
    if (Thread.currentThread().isInterrupted) {
      return CommandOutcome.Cancelled
    }
    if (timeoutMs <= 0L) {
      return CommandOutcome.TimedOut
    }

    val process = try {
      ProcessBuilder(command)
        .redirectErrorStream(true)
        .start()
    } catch (e: Exception) {
      val errorName = e::class.java.simpleName.ifEmpty { "ProcessStartFailure" }
      return CommandOutcome.StartFailed(errorName)
    }

    val callbackLock = Any()
    var acceptLines = true

    val reader = Thread(
      {
        runCatching {
          process.inputStream.bufferedReader(Charsets.UTF_8).use { stream ->
            var line = stream.readLine()
            while (line != null && !Thread.currentThread().isInterrupted) {
              val accepted = synchronized(callbackLock) {
                if (acceptLines) {
                  onLine(line)
                  true
                } else {
                  false
                }
              }
              if (!accepted) {
                break
              }
              line = stream.readLine()
            }
          }
        }
      },
      "device-watchdog-reader",
    ).apply {
      isDaemon = true
      start()
    }

    return try {
      val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
      if (!finished) {
        terminateProcessAndReader(process, reader)
        CommandOutcome.TimedOut
      } else {
        reader.join(CLEANUP_WAIT_MS)
        if (reader.isAlive) {
          runCatching { process.inputStream.close() }
          reader.interrupt()
          reader.join(CLEANUP_WAIT_MS)
        }
        CommandOutcome.Completed(process.exitValue())
      }
    } catch (_: InterruptedException) {
      terminateProcessAndReader(process, reader)
      Thread.currentThread().interrupt()
      CommandOutcome.Cancelled
    } finally {
      synchronized(callbackLock) {
        acceptLines = false
      }
    }
  }

  private fun terminateProcessAndReader(process: Process, reader: Thread) {
    process.destroyForcibly()
    runCatching { process.inputStream.close() }
    reader.interrupt()
    runCatching { process.waitFor(CLEANUP_WAIT_MS, TimeUnit.MILLISECONDS) }
    runCatching { reader.join(CLEANUP_WAIT_MS) }
  }
}
