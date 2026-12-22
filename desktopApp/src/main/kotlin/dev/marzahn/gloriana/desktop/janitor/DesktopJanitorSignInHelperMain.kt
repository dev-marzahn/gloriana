package dev.marzahn.gloriana.desktop.janitor

import dev.marzahn.gloriana.logic.app.ChoosesFallbackLog
import dev.marzahn.gloriana.logic.app.FallbackLog
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.janitor.JanitorFailure
import dev.marzahn.gloriana.logic.janitor.JanitorHostPolicy
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInResult
import dev.marzahn.gloriana.ui.rendering.web.DesktopJcefApp
import dev.marzahn.gloriana.ui.rendering.web.DesktopJcefProfile
import dev.marzahn.gloriana.ui.rendering.web.DesktopSandboxPolicy
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import org.cef.CefApp
import org.cef.CefClient
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.browser.CefRendering
import org.cef.callback.CefCookieVisitor
import org.cef.callback.CefMediaAccessCallback
import org.cef.handler.CefDisplayHandlerAdapter
import org.cef.handler.CefLoadHandler
import org.cef.handler.CefLoadHandlerAdapter
import org.cef.handler.CefPermissionHandler
import org.cef.misc.BoolRef
import org.cef.network.CefCookie
import org.cef.network.CefCookieManager
import java.awt.BorderLayout
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.swing.JFrame
import javax.swing.SwingUtilities
import javax.swing.WindowConstants
import kotlin.system.exitProcess

private const val COOKIE_READ_TIMEOUT_MS = 500L
private const val DEVTOOLS_EVAL_TIMEOUT_MS = 5_000L
private const val SIGN_IN_WINDOW_TITLE = "janitorai.com"

fun main(args: Array<String>) {
  sendFallbacksToTheApp()
  if (args.size < 2) {
    emitProtocolAndExit(JanitorSignInResult.Failed(JanitorFailure.Offline))
  }
  val loginUrl = args[0]
  val apiBaseUrl = args[1]
  if (!JanitorHostPolicy.isAllowedLoginUrl(loginUrl, apiBaseUrl)) {
    emitProtocolAndExit(JanitorSignInResult.Failed(JanitorFailure.DisallowedHost))
  }

  val result = fallingBackTo(JanitorSignInResult.Failed(JanitorFailure.Offline)) {
    runJcefSignInWindow(loginUrl, apiBaseUrl)
  }
  emitProtocolAndExit(result)
}

@OptIn(ChoosesFallbackLog::class)
internal fun sendFallbacksToTheApp() {
  FallbackLog.replaceLog(ProblemLog { _, cause -> println(DesktopJanitorSignInProtocol.encodeProblem(cause)) })
}

private fun runJcefSignInWindow(loginUrl: String, apiBaseUrl: String): JanitorSignInResult {
  val app = DesktopJcefApp.acquire(
    sandboxDecision = DesktopSandboxPolicy.resolveForInProcessApp(),
    profile = DesktopJcefProfile.SignInHelper,
  )
  val worker = Executors.newSingleThreadScheduledExecutor { runnable ->
    Thread(runnable, "janitor-signin-worker").apply { isDaemon = true }
  }
  val terminalResult = AtomicReference<JanitorSignInResult?>(null)
  val doneLatch = CountDownLatch(1)
  val client = app.createClient()
  val browser = client.createBrowser(loginUrl, CefRendering.DEFAULT, false)

  val session = DesktopJanitorSignInSession(
    apiBaseUrl = apiBaseUrl,
    readCookies = ::readCookiesForOrigin,
    evaluateScript = { script -> evaluateReadOnlyScript(browser, script) },
    scheduleRetry = { delayMs, action ->
      worker.schedule(action, delayMs, TimeUnit.MILLISECONDS)
    },
    onTerminal = { terminal ->
      terminalResult.set(terminal)
      doneLatch.countDown()
    },
  )

  attachHandlers(client, session, worker)
  val frame = showSignInFrame(browser, session, worker)

  try {
    doneLatch.await()
    return terminalResult.get() ?: JanitorSignInResult.Cancelled
  } finally {
    session.dispose()
    worker.shutdownNow()
    clearGlobalCefCookies()
    closeUiAndBrowser(frame, browser, client, app)
  }
}

private fun attachHandlers(
  client: CefClient,
  session: DesktopJanitorSignInSession,
  worker: ExecutorService,
) {
  client.addPermissionHandler(
    object : CefPermissionHandler {
      override fun onRequestMediaAccessPermission(
        browser: CefBrowser?,
        frame: CefFrame?,
        requestingUrl: String?,
        requestedPermissions: Int,
        callback: CefMediaAccessCallback?,
      ): Boolean {
        callback?.Cancel()
        return true
      }
    },
  )
  client.addDisplayHandler(
    object : CefDisplayHandlerAdapter() {
      override fun onAddressChange(browser: CefBrowser?, frame: CefFrame?, url: String?) {
        if (frame?.isMain == true) {
          worker.execute { session.onMainFrameNavigated(url) }
        }
      }
    },
  )
  client.addLoadHandler(
    object : CefLoadHandlerAdapter() {
      override fun onLoadEnd(browser: CefBrowser?, frame: CefFrame?, httpStatusCode: Int) {
        if (frame?.isMain == true) {
          val url = browser?.url
          worker.execute { session.onMainFrameLoadEnd(url) }
        }
      }

      override fun onLoadError(
        browser: CefBrowser?,
        frame: CefFrame?,
        errorCode: CefLoadHandler.ErrorCode?,
        errorText: String?,
        failedUrl: String?,
      ) {
        if (frame?.isMain == true) {
          val aborted = errorCode == CefLoadHandler.ErrorCode.ERR_ABORTED
          worker.execute { session.onMainFrameLoadError(aborted) }
        }
      }
    },
  )
}

private fun showSignInFrame(
  browser: CefBrowser,
  session: DesktopJanitorSignInSession,
  worker: ExecutorService,
): JFrame {
  val frameRef = AtomicReference<JFrame>()
  SwingUtilities.invokeAndWait {
    val frame = JFrame(SIGN_IN_WINDOW_TITLE).apply {
      defaultCloseOperation = WindowConstants.DO_NOTHING_ON_CLOSE
      layout = BorderLayout()
      add(browser.uiComponent, BorderLayout.CENTER)
      setSize(DesktopJanitorSignInLaunch.WINDOW_WIDTH, DesktopJanitorSignInLaunch.WINDOW_HEIGHT)
      setLocationRelativeTo(null)
      addWindowListener(
        object : WindowAdapter() {
          override fun windowClosing(event: WindowEvent?) {
            try {
              worker.execute { session.onWindowClosed() }
            } catch (_: RejectedExecutionException) {
              return
            }
          }
        },
      )
      isVisible = true
      toFront()
    }
    frameRef.set(frame)
  }
  return frameRef.get()
}

private fun readCookiesForOrigin(apiBaseUrl: String): Map<String, String> {
  val manager = CefCookieManager.getGlobalManager() ?: return emptyMap()
  val collected = ConcurrentHashMap<String, String>()
  val latch = CountDownLatch(1)
  val started = manager.visitUrlCookies(
    apiBaseUrl,
    true,
    object : CefCookieVisitor {
      override fun visit(cookie: CefCookie?, count: Int, total: Int, delete: BoolRef?): Boolean {
        if (cookie != null && !cookie.name.isNullOrEmpty() && cookie.value != null) {
          collected[cookie.name] = cookie.value
        }
        if (count + 1 >= total) {
          latch.countDown()
        }
        return true
      }
    },
  )
  if (started) {
    latch.await(COOKIE_READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
  }
  return collected.toMap()
}

private fun evaluateReadOnlyScript(browser: CefBrowser, script: String): String? {
  val params = buildJsonObject {
    put("expression", script)
    put("returnByValue", true)
  }.toString()
  val devTools = browser.devToolsClient
  return try {
    val raw = devTools.executeDevToolsMethod("Runtime.evaluate", params)
      .get(DEVTOOLS_EVAL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
    extractDevToolsStringResult(raw)
  } finally {
    devTools.close()
  }
}

internal fun extractDevToolsStringResult(rawDevToolsJson: String?): String? {
  val root = rawDevToolsJson
    ?.trim()
    ?.takeIf(String::isNotEmpty)
    ?.let(::parsedJsonObject)
  val result = root?.takeIf { it["exceptionDetails"] == null }?.get("result") as? JsonObject
  val isString = (result?.get("type") as? JsonPrimitive)?.contentOrNull == "string"
  return if (isString) (result["value"] as? JsonPrimitive)?.contentOrNull else null
}

private fun clearGlobalCefCookies() {
  fallingBackTo(null) { CefCookieManager.getGlobalManager()?.deleteCookies("", "") }
}

private fun closeUiAndBrowser(
  frame: JFrame,
  browser: CefBrowser,
  client: CefClient,
  app: CefApp,
) {
  fallingBackTo(Unit) {
    SwingUtilities.invokeAndWait {
      frame.isVisible = false
      frame.dispose()
    }
  }
  fallingBackTo(Unit) { browser.close(true) }
  fallingBackTo(Unit) { client.dispose() }
  fallingBackTo(Unit) { app.dispose() }
}

private fun emitProtocolAndExit(result: JanitorSignInResult): Nothing {
  println(DesktopJanitorSignInProtocol.encode(result))
  System.out.flush()
  exitProcess(0)
}
