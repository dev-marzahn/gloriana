package dev.marzahn.gloriana.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import dev.marzahn.gloriana.desktop.di.DesktopJcefLifecycle
import dev.marzahn.gloriana.desktop.di.desktopAppModule
import dev.marzahn.gloriana.desktop.janitor.DesktopJanitorSignInProcesses
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.settings.Appearances
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.navigation.QuitRequests
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.app_name
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.stringResource
import org.koin.core.context.startKoin
import java.awt.Desktop
import java.awt.Dimension

private const val SLF4J_VERBOSITY = "slf4j.internal.verbosity"
private const val ONLY_ERRORS = "ERROR"
private const val USE_SYSTEM_PROXIES = "java.net.useSystemProxies"
private const val SHUTDOWN_CLOSE_TIMEOUT_MS = 3_000L
private val OpeningSize = DpSize(1280.dp, 800.dp)
private val MinimumSize = DpSize(400.dp, 600.dp)

private fun DpSize.inAwtUnits() = Dimension(width.value.toInt(), height.value.toInt())

private fun askBeforeSystemQuit(quits: QuitRequests) {
  if (!Desktop.isDesktopSupported()) return
  val desktop = Desktop.getDesktop()
  if (!desktop.isSupported(Desktop.Action.APP_QUIT_HANDLER)) return
  desktop.setQuitHandler { _, response -> quits.request(quit = response::performQuit, stay = response::cancelQuit) }
}

private fun startJcefOrLog(jcefLifecycle: DesktopJcefLifecycle, problemLog: ProblemLog) {
  try {
    jcefLifecycle.start()
  } catch (failure: IllegalStateException) {
    problemLog.record("Desktop web renderer failed to start", failure)
  } catch (failure: LinkageError) {
    problemLog.record("Desktop web renderer failed to start", failure)
  }
}

private fun registerRuntimeShutdownHook(hook: Thread): () -> Unit {
  val runtime = Runtime.getRuntime()
  runtime.addShutdownHook(hook)
  return { fallingBackTo(Unit) { val _ = runtime.removeShutdownHook(hook) } }
}

private fun closeWithTimeout(jcefLifecycle: DesktopJcefLifecycle, timeoutMs: Long) {
  val worker = Thread(
    { fallingBackTo(Unit) { runBlocking { jcefLifecycle.closeIfInitialized() } } },
    "gloriana-jcef-shutdown-worker",
  ).apply {
    isDaemon = true
    start()
  }
  try {
    worker.join(timeoutMs)
  } catch (_: InterruptedException) {
    Thread.currentThread().interrupt()
  } finally {
    if (worker.isAlive) {
      worker.interrupt()
    }
  }
}

internal fun launchDesktopApp(
  jcefLifecycle: DesktopJcefLifecycle,
  problemLog: ProblemLog,
  registerQuitHandler: () -> Unit,
  onShutdown: () -> Unit = {},
  registerShutdownHook: (Thread) -> () -> Unit = ::registerRuntimeShutdownHook,
  shutdownCloseTimeoutMs: Long = SHUTDOWN_CLOSE_TIMEOUT_MS,
  runUi: () -> Unit,
) {
  val shutdownHook = Thread(
    {
      fallingBackTo(Unit, onShutdown)
      closeWithTimeout(jcefLifecycle, shutdownCloseTimeoutMs)
    },
    "gloriana-jcef-shutdown",
  )
  val unregisterShutdownHook = registerShutdownHook(shutdownHook)
  try {
    startJcefOrLog(jcefLifecycle, problemLog)
    registerQuitHandler()
    runUi()
  } finally {
    unregisterShutdownHook()
    fallingBackTo(Unit, onShutdown)
    runBlocking { jcefLifecycle.closeIfInitialized() }
  }
}

fun main() {
  System.setProperty(SLF4J_VERBOSITY, ONLY_ERRORS)
  System.setProperty(USE_SYSTEM_PROXIES, true.toString())
  val koin = startKoin { modules(desktopAppModule) }.koin
  val quits = koin.get<QuitRequests>()
  val signInProcesses = koin.get<DesktopJanitorSignInProcesses>()
  val openingAppearance = runBlocking { koin.get<Appearances>().current() }
  launchDesktopApp(
    jcefLifecycle = koin.get<DesktopJcefLifecycle>(),
    problemLog = koin.get<ProblemLog>(),
    registerQuitHandler = { askBeforeSystemQuit(quits) },
    onShutdown = signInProcesses::terminateAll,
    runUi = {
      application {
        Window(
          onCloseRequest = { quits.request(quit = ::exitApplication) },
          state = rememberWindowState(size = OpeningSize),
          title = stringResource(Res.string.app_name),
        ) {
          LaunchedEffect(window) { window.minimumSize = MinimumSize.inAwtUnits() }
          App(initialAppearance = openingAppearance)
        }
      }
    },
  )
}
