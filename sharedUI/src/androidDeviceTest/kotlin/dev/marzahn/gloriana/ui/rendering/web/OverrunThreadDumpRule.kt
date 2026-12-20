package dev.marzahn.gloriana.ui.rendering.web

import android.os.Looper
import android.util.Log
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.concurrent.thread

private const val MAX_OVERRUN_DUMP_FRAMES = 20
private const val OVERRUN_TEST_RUNNER_TAG = "TestRunner"
private const val TIMED_TEST_THREAD_NAME = "Time-limited test"

internal class TestOverrunException(
  message: String,
  cause: Throwable? = null,
) : RuntimeException(message, cause)

internal class OverrunThreadDumpRule(
  private val timeoutMs: Long,
) : TestRule {
  override fun apply(base: Statement, description: Description): Statement = object : Statement() {
    override fun evaluate() {
      val task = FutureTask<Unit> { base.evaluate() }
      val worker = thread(
        isDaemon = true,
        name = "test-overrun-${description.methodName ?: description.className}",
      ) { task.run() }
      try {
        task.get(timeoutMs, TimeUnit.MILLISECONDS)
      } catch (_: TimeoutException) {
        val timedTestThread = findTimedTestThread()
        val overrun = buildOverrunException(
          description = description,
          timeoutMs = timeoutMs,
          threads = listOfNotNull(Looper.getMainLooper().thread, worker, timedTestThread).distinct(),
        )
        Log.e(OVERRUN_TEST_RUNNER_TAG, "", overrun)
        timedTestThread?.interrupt()
        throw overrun
      } catch (execution: ExecutionException) {
        throw execution.cause ?: execution
      } finally {
        task.cancel(true)
      }
    }
  }
}

private data class ThreadSnapshot(
  val name: String,
  val state: Thread.State,
  val frames: List<StackTraceElement>,
)

private fun findTimedTestThread(): Thread? =
  Thread.getAllStackTraces().keys.firstOrNull { it.name == TIMED_TEST_THREAD_NAME }

private fun buildOverrunException(
  description: Description,
  timeoutMs: Long,
  threads: List<Thread>,
): TestOverrunException {
  val snapshots = threads.map { thread ->
    ThreadSnapshot(thread.name, thread.state, thread.stackTrace.take(MAX_OVERRUN_DUMP_FRAMES))
  }
  val summary = buildString {
    append("Test ${description.displayName} exceeded ${timeoutMs}ms")
    snapshots.forEach { snapshot ->
      append("\n${snapshot.name} (${snapshot.state}):")
      snapshot.frames.forEach { frame -> append("\n  at $frame") }
    }
  }
  val cause = snapshots.drop(1).foldRight<ThreadSnapshot, TestOverrunException?>(null) { snapshot, next ->
    TestOverrunException("${snapshot.name} (${snapshot.state})", next).apply {
      stackTrace = snapshot.frames.toTypedArray()
    }
  }
  return TestOverrunException(summary, cause).apply {
    stackTrace = snapshots.first().frames.toTypedArray()
  }
}
