package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.images.AllowedWebImages
import dev.marzahn.gloriana.logic.images.ImageFetchResult
import dev.marzahn.gloriana.logic.images.ImageFetcher
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.cef.CefClient
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.browser.CefRendering
import org.cef.callback.CefBeforeDownloadCallback
import org.cef.callback.CefDownloadItem
import org.cef.callback.CefJSDialogCallback
import org.cef.callback.CefMediaAccessCallback
import org.cef.handler.CefDialogHandler
import org.cef.handler.CefDownloadHandlerAdapter
import org.cef.handler.CefJSDialogHandler
import org.cef.handler.CefJSDialogHandlerAdapter
import org.cef.handler.CefLifeSpanHandlerAdapter
import org.cef.handler.CefLoadHandler
import org.cef.handler.CefLoadHandlerAdapter
import org.cef.handler.CefPermissionHandler
import org.cef.handler.CefRequestHandlerAdapter
import org.cef.handler.CefResourceRequestHandler
import org.cef.misc.BoolRef
import org.cef.network.CefRequest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val BROWSER_CREATE_TIMEOUT: Duration = 10.seconds

fun desktopJcefPool(
  imageFetcher: ImageFetcher,
  gate: JavaScriptGate,
  sandboxDecision: DesktopSandboxPolicy.Decision = DesktopSandboxPolicy.resolveForInProcessApp(),
  capacity: Int = DesktopJcefConfig.DESKTOP_POOL_CAPACITY,
  creation: CoroutineDispatcher = Dispatchers.IO,
): WebRendererPool<DesktopWebRenderer> = BoundedWebRendererPool(capacity) {
  withContext(creation) {
    createDesktopWebRenderer(imageFetcher::fetch, gate, sandboxDecision)
  }
}

@Suppress("TooGenericExceptionCaught")
internal suspend fun createDesktopWebRenderer(
  fetchImage: suspend (String, AllowedWebImages) -> ImageFetchResult,
  gate: JavaScriptGate,
  sandboxDecision: DesktopSandboxPolicy.Decision = DesktopSandboxPolicy.resolveForInProcessApp(),
  imageFetches: CoroutineDispatcher = Dispatchers.IO,
  wrapResourceHandler: (CefResourceRequestHandler) -> CefResourceRequestHandler = { it },
): DesktopWebRenderer {
  val app = DesktopJcefApp.acquire(sandboxDecision)
  val client = app.createClient()
  val fetchScope = CoroutineScope(SupervisorJob() + imageFetches)
  var browser: CefBrowser? = null
  try {
    val requestState = DesktopRequestState()
    val renderHandler = DesktopOsrRenderHandler()
    val loadSignals = DesktopLoadSignals()
    val created = CompletableDeferred<Unit>()
    val resourceHandler = wrapResourceHandler(
      DesktopResourceRequestHandler(
        state = requestState,
        fetchScope = fetchScope,
        fetchImage = fetchImage,
      ),
    )

    attachHardenedHandlers(client, requestState, resourceHandler, loadSignals, created)

    val initialLoad = loadSignals.armLoadWait(DesktopJcefConfig.ABOUT_BLANK)
    val createdBrowser = client.createBrowser(
      DesktopJcefConfig.ABOUT_BLANK,
      CefRendering.CefRenderingWithHandler(renderHandler, null),
      true,
    )
    browser = createdBrowser
    createdBrowser.createImmediately()
    val ready = try {
      withTimeoutOrNull(BROWSER_CREATE_TIMEOUT) {
        created.await()
        initialLoad.await()
      }
    } finally {
      loadSignals.clearLoadWait()
    }
    check(ready == true) { "Timed out waiting for JCEF browser creation" }
    return DesktopWebRenderer(
      disposeClient = client::dispose,
      browser = createdBrowser,
      requestState = requestState,
      renderHandler = renderHandler,
      loadSignals = loadSignals,
      fetchScope = fetchScope,
      evaluateJavaScript = gate::evaluate,
    )
  } catch (failure: Throwable) {
    fetchScope.cancel()
    fallingBackTo(Unit) { browser?.close(true) }
    fallingBackTo(Unit, client::dispose)
    throw failure
  }
}

private fun attachHardenedHandlers(
  client: CefClient,
  requestState: DesktopRequestState,
  resourceHandler: CefResourceRequestHandler,
  loadSignals: DesktopLoadSignals,
  created: CompletableDeferred<Unit>,
) {
  client.addRequestHandler(
    object : CefRequestHandlerAdapter() {
      override fun onBeforeBrowse(
        browser: CefBrowser?,
        frame: CefFrame?,
        request: CefRequest?,
        userGesture: Boolean,
        isRedirect: Boolean,
      ): Boolean = DesktopJcefConfig.handleBeforeBrowse(
        url = request?.url,
        isMainFrame = frame?.isMain == true,
        isUserGesture = userGesture,
        onLinkTap = requestState.onLinkTap,
      )

      override fun onOpenURLFromTab(
        browser: CefBrowser?,
        frame: CefFrame?,
        targetUrl: String?,
        userGesture: Boolean,
      ): Boolean = DesktopJcefConfig.handleOpenUrlFromTab(
        targetUrl = targetUrl,
        isMainFrame = frame?.isMain == true,
        isUserGesture = userGesture,
        onLinkTap = requestState.onLinkTap,
      )

      override fun getResourceRequestHandler(
        browser: CefBrowser?,
        frame: CefFrame?,
        request: CefRequest?,
        isNavigation: Boolean,
        isDownload: Boolean,
        requestInitiator: String?,
        disableDefaultHandling: BoolRef?,
      ): CefResourceRequestHandler = resourceHandler
    },
  )

  client.addLifeSpanHandler(
    object : CefLifeSpanHandlerAdapter() {
      override fun onAfterCreated(browser: CefBrowser?) {
        created.complete(Unit)
      }

      override fun onBeforePopup(
        browser: CefBrowser?,
        frame: CefFrame?,
        targetUrl: String?,
        targetFrameName: String?,
      ): Boolean = true
    },
  )

  client.addJSDialogHandler(
    object : CefJSDialogHandlerAdapter() {
      override fun onJSDialog(
        browser: CefBrowser?,
        originUrl: String?,
        dialogType: CefJSDialogHandler.JSDialogType?,
        messageText: String?,
        defaultPromptText: String?,
        callback: CefJSDialogCallback?,
        suppressMessage: BoolRef?,
      ): Boolean {
        suppressMessage?.set(true)
        return false
      }

      override fun onBeforeUnloadDialog(
        browser: CefBrowser?,
        messageText: String?,
        isReload: Boolean,
        callback: CefJSDialogCallback?,
      ): Boolean {
        callback?.Continue(true, "")
        return true
      }
    },
  )

  client.addDialogHandler(CefDialogHandler { _, _, _, _, _, _, _, _ -> true })

  client.addDownloadHandler(
    object : CefDownloadHandlerAdapter() {
      override fun onBeforeDownload(
        browser: CefBrowser?,
        downloadItem: CefDownloadItem?,
        suggestedName: String?,
        callback: CefBeforeDownloadCallback?,
      ): Boolean = true
    },
  )

  client.addPermissionHandler(
    CefPermissionHandler { _, _, _, _, callback: CefMediaAccessCallback? ->
      callback?.Cancel()
      true
    },
  )

  client.addLoadHandler(
    object : CefLoadHandlerAdapter() {
      override fun onLoadEnd(browser: CefBrowser?, frame: CefFrame?, httpStatusCode: Int) {
        if (frame?.isMain == true) {
          loadSignals.onLoadEnd(browser?.url)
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
          loadSignals.onLoadError(failedUrl, errorCode)
        }
      }
    },
  )
}
