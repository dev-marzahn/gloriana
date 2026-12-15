package dev.marzahn.gloriana.desktop.di

import dev.marzahn.gloriana.desktop.launchDesktopApp
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.ui.rendering.web.DesktopJcefRuntime
import dev.marzahn.gloriana.ui.rendering.web.DesktopWebRenderer
import dev.marzahn.gloriana.ui.rendering.web.WebRendererPool
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopJcefLifecycleTest {
  @Test
  fun startDelegatesToRuntime() {
    var startCalls = 0
    val lifecycle = DesktopJcefLifecycle(
      runtime = fakeRuntime(onStart = { startCalls++ }),
    )

    lifecycle.start()

    assertEquals(1, startCalls)
  }

  @Test
  fun closeIfInitializedDisposesRuntimeEvenWhenNoPoolWasTracked() = runBlocking {
    var disposeCalls = 0
    val lifecycle = DesktopJcefLifecycle(
      runtime = fakeRuntime(onDispose = { disposeCalls++ }),
    )

    lifecycle.closeIfInitialized()

    assertEquals(1, disposeCalls)
  }

  @Test
  fun closeIfInitializedClosesPoolBeforeDisposingRuntime() = runBlocking {
    val events = mutableListOf<String>()
    val lifecycle = DesktopJcefLifecycle(
      runtime = fakeRuntime(onDispose = { events += "dispose" }),
    )
    lifecycle.track(fakePool { events += "close-pool" })

    lifecycle.closeIfInitialized()
    lifecycle.closeIfInitialized()

    assertEquals(listOf("close-pool", "dispose", "dispose"), events)
  }

  @Test
  fun closeIfInitializedDisposesRuntimeWhenPoolCloseFails() = runBlocking {
    var disposeCalls = 0
    val lifecycle = DesktopJcefLifecycle(
      runtime = fakeRuntime(onDispose = { disposeCalls++ }),
    )
    lifecycle.track(fakePool { throw IOException("pool close failed") })

    assertFailsWith<IOException> {
      lifecycle.closeIfInitialized()
    }
    assertEquals(1, disposeCalls)
  }

  @Test
  fun launchDesktopAppWaitsForJcefBeforeOpeningUiAndClosesOnExit() {
    val startEntered = CountDownLatch(1)
    val releaseStart = CountDownLatch(1)
    val uiStarted = AtomicBoolean(false)
    val events = mutableListOf<String>()
    val lifecycle = DesktopJcefLifecycle(
      runtime = fakeRuntime(
        onStart = {
          events += "jcef-start-begin"
          startEntered.countDown()
          assertTrue(releaseStart.await(5, TimeUnit.SECONDS))
          events += "jcef-start-done"
        },
        onDispose = { events += "jcef-dispose" },
      ),
    )
    val launcher = thread(name = "test-desktop-launch") {
      launchDesktopApp(
        jcefLifecycle = lifecycle,
        problemLog = ProblemLog { _, _ -> error("unexpected problem log") },
        registerQuitHandler = { events += "quit-handler" },
        runUi = {
          uiStarted.set(true)
          events += "ui"
        },
      )
    }

    assertTrue(startEntered.await(5, TimeUnit.SECONDS))
    Thread.sleep(40L)
    assertFalse(uiStarted.get())
    releaseStart.countDown()
    launcher.join(5_000L)

    assertTrue(uiStarted.get())
    assertEquals(
      listOf("jcef-start-begin", "jcef-start-done", "quit-handler", "ui", "jcef-dispose"),
      events,
    )
  }

  @Test
  fun launchDesktopAppOpensUiWhenJcefStartFails() {
    listOf(
      IllegalStateException("JCEF native startup failed"),
      UnsatisfiedLinkError("missing libjcef"),
    ).forEach { failure ->
      val recorded = mutableListOf<Throwable>()
      val events = mutableListOf<String>()
      val lifecycle = DesktopJcefLifecycle(
        runtime = fakeRuntime(
          onStart = { throw failure },
          onDispose = { events += "jcef-dispose" },
        ),
      )

      launchDesktopApp(
        jcefLifecycle = lifecycle,
        problemLog = ProblemLog { _, cause -> recorded += cause },
        registerQuitHandler = { events += "quit-handler" },
        runUi = { events += "ui" },
      )

      assertEquals(listOf<Throwable>(failure), recorded)
      assertEquals(listOf("quit-handler", "ui", "jcef-dispose"), events)
    }
  }

  @Test
  fun launchDesktopAppRegistersAndRemovesJcefShutdownHook() {
    var registeredHook: Thread? = null
    var hookRemoved = false
    val events = mutableListOf<String>()
    val lifecycle = DesktopJcefLifecycle(
      runtime = fakeRuntime(
        onStart = { events += "jcef-start" },
        onDispose = { events += "jcef-dispose" },
      ),
    )

    launchDesktopApp(
      jcefLifecycle = lifecycle,
      problemLog = ProblemLog { _, _ -> error("unexpected problem log") },
      registerQuitHandler = { events += "quit-handler" },
      registerShutdownHook = { hook ->
        registeredHook = hook
        events += "hook-registered"
        {
          hookRemoved = true
          events += "hook-removed"
        }
      },
      runUi = {
        events += "ui"
        assertFalse(hookRemoved)
      },
    )

    assertTrue(hookRemoved)
    assertEquals(
      listOf("hook-registered", "jcef-start", "quit-handler", "ui", "hook-removed", "jcef-dispose"),
      events,
    )

    events.clear()
    registeredHook!!.run()
    assertEquals(listOf("jcef-dispose"), events)
  }

  @Test
  fun launchDesktopAppRunsOnShutdownOnExitAndInShutdownHook() {
    var registeredHook: Thread? = null
    val events = mutableListOf<String>()
    val lifecycle = DesktopJcefLifecycle(
      runtime = fakeRuntime(
        onStart = { events += "jcef-start" },
        onDispose = { events += "jcef-dispose" },
      ),
    )

    launchDesktopApp(
      jcefLifecycle = lifecycle,
      problemLog = ProblemLog { _, _ -> error("unexpected problem log") },
      registerQuitHandler = {},
      onShutdown = { events += "sign-in-terminate" },
      registerShutdownHook = { hook ->
        registeredHook = hook
        {}
      },
      runUi = { events += "ui" },
    )

    assertEquals(listOf("jcef-start", "ui", "sign-in-terminate", "jcef-dispose"), events)

    events.clear()
    registeredHook!!.run()
    assertEquals(listOf("sign-in-terminate", "jcef-dispose"), events)
  }

  @Test
  fun launchDesktopAppShutdownHookReturnsWhenCloseNeverFinishes() {
    var registeredHook: Thread? = null
    val disposeEntered = CountDownLatch(1)
    val releaseDispose = CountDownLatch(1)
    var blockDispose = false
    val lifecycle = DesktopJcefLifecycle(
      runtime = fakeRuntime(
        onDispose = {
          if (blockDispose) {
            disposeEntered.countDown()
            try {
              releaseDispose.await(30, TimeUnit.SECONDS)
            } catch (_: InterruptedException) {
              Thread.currentThread().interrupt()
            }
          }
        },
      ),
    )

    launchDesktopApp(
      jcefLifecycle = lifecycle,
      problemLog = ProblemLog { _, _ -> error("unexpected problem log") },
      registerQuitHandler = {},
      registerShutdownHook = { hook ->
        registeredHook = hook
        {}
      },
      shutdownCloseTimeoutMs = 100L,
      runUi = {},
    )

    blockDispose = true
    val hook = registeredHook!!
    try {
      hook.start()
      assertTrue(disposeEntered.await(2, TimeUnit.SECONDS))
      hook.join(2_000L)
      assertFalse(hook.isAlive, "Expected shutdown hook to return after timeout even when close hangs")
    } finally {
      releaseDispose.countDown()
    }
  }

  private fun fakeRuntime(
    onStart: () -> Unit = {},
    onDispose: () -> Unit = {},
  ): DesktopJcefRuntime = object : DesktopJcefRuntime {
    override fun start() {
      onStart()
    }

    override fun disposeIfInitialized() {
      onDispose()
    }
  }

  private fun fakePool(onClose: () -> Unit): WebRendererPool<DesktopWebRenderer> =
    object : WebRendererPool<DesktopWebRenderer> {
      override val capacity: Int = 3

      override suspend fun acquire(dark: Boolean): DesktopWebRenderer = error("unused in lifecycle test")

      override suspend fun release(renderer: DesktopWebRenderer) = Unit

      override suspend fun discard(renderer: DesktopWebRenderer) = Unit

      override suspend fun close() {
        onClose()
      }
    }
}
