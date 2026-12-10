package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.logic.images.AllowedWebImages
import dev.marzahn.gloriana.logic.images.ImageFetchResult
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.callback.CefCallback
import org.cef.handler.CefCookieAccessFilter
import org.cef.handler.CefResourceHandler
import org.cef.handler.CefResourceHandlerAdapter
import org.cef.handler.CefResourceRequestHandlerAdapter
import org.cef.misc.IntRef
import org.cef.misc.StringRef
import org.cef.network.CefCookie
import org.cef.network.CefRequest
import org.cef.network.CefResponse
import java.io.IOException

private const val REFUSED_MIME_TYPE = "text/plain"

internal class DesktopRequestState {
  @Volatile var activePage: WebPage? = null
  @Volatile var allowJavaScript: Boolean = false
  @Volatile var onLinkTap: ((String) -> Unit)? = null
}

private object DenyAllCookiesFilter : CefCookieAccessFilter {
  override fun canSendCookie(
    browser: CefBrowser?,
    frame: CefFrame?,
    request: CefRequest?,
    cookie: CefCookie?,
  ): Boolean = false

  override fun canSaveCookie(
    browser: CefBrowser?,
    frame: CefFrame?,
    request: CefRequest?,
    response: CefResponse?,
    cookie: CefCookie?,
  ): Boolean = false
}

internal class DesktopResourceRequestHandler(
  private val state: DesktopRequestState,
  private val fetchScope: CoroutineScope,
  private val fetchImage: suspend (String, AllowedWebImages) -> ImageFetchResult,
) : CefResourceRequestHandlerAdapter() {
  override fun getCookieAccessFilter(
    browser: CefBrowser?,
    frame: CefFrame?,
    request: CefRequest?,
  ): CefCookieAccessFilter = DenyAllCookiesFilter

  override fun getResourceHandler(
    browser: CefBrowser?,
    frame: CefFrame?,
    request: CefRequest?,
  ): CefResourceHandler? {
    val url = request?.url.orEmpty()
    if (url == DesktopJcefConfig.ABOUT_BLANK) return null
    return DesktopAsyncAssetResourceHandler(
      url = url,
      method = request?.method.orEmpty(),
      page = state.activePage,
      allowJavaScript = state.allowJavaScript,
      fetchScope = fetchScope,
      fetchImage = fetchImage,
    )
  }
}

internal class DesktopAsyncAssetResourceHandler(
  private val url: String,
  private val method: String,
  private val page: WebPage?,
  private val allowJavaScript: Boolean,
  private val fetchScope: CoroutineScope,
  private val fetchImage: suspend (String, AllowedWebImages) -> ImageFetchResult,
) : CefResourceHandlerAdapter() {
  @Volatile private var resolvedResponse: WebAssetResponse = WebAssetResponse.Refused
  @Volatile private var body: ByteArray = ByteArray(0)
  @Volatile private var fetchJob: Job? = null
  private var offset: Int = 0

  override fun processRequest(request: CefRequest?, callback: CefCallback?): Boolean {
    if (callback == null) return false
    fetchJob = fetchScope.launch {
      var continued = false
      try {
        val raw = try {
          WebAssetResponder.respond(
            url = url,
            method = method,
            page = page,
            fetchImage = fetchImage,
          )
        } catch (_: IOException) {
          WebAssetResponse.Refused
        }
        val finalResponse = adaptDesktopResponse(raw)
        resolvedResponse = finalResponse
        body = when (finalResponse) {
          is WebAssetResponse.Served -> finalResponse.body
          WebAssetResponse.Refused -> ByteArray(0)
        }
        continued = true
        callback.Continue()
      } finally {
        if (!continued) {
          callback.cancel()
        }
      }
    }
    return true
  }

  override fun getResponseHeaders(
    cefResponse: CefResponse?,
    responseLength: IntRef?,
    redirectUrl: StringRef?,
  ) {
    if (cefResponse == null) return
    when (val current = resolvedResponse) {
      is WebAssetResponse.Served -> {
        cefResponse.status = WebAssetResponder.STATUS_OK
        cefResponse.statusText = WebAssetResponder.REASON_OK
        cefResponse.mimeType = current.mimeType
        current.headers.forEach { (name, value) ->
          cefResponse.setHeaderByName(name, value, true)
        }
      }
      WebAssetResponse.Refused -> {
        cefResponse.status = WebAssetResponder.STATUS_FORBIDDEN
        cefResponse.statusText = WebAssetResponder.REASON_FORBIDDEN
        cefResponse.mimeType = REFUSED_MIME_TYPE
        WebAssetResponder.StandardHeaders.forEach { (name, value) ->
          cefResponse.setHeaderByName(name, value, true)
        }
      }
    }
    responseLength?.set(body.size)
  }

  override fun readResponse(
    dataOut: ByteArray?,
    bytesToRead: Int,
    bytesRead: IntRef?,
    callback: CefCallback?,
  ): Boolean {
    if (dataOut == null || bytesRead == null || offset >= body.size) {
      bytesRead?.set(0)
      return false
    }
    val count = minOf(bytesToRead, body.size - offset)
    body.copyInto(dataOut, destinationOffset = 0, startIndex = offset, endIndex = offset + count)
    offset += count
    bytesRead.set(count)
    return true
  }

  override fun cancel() {
    fetchJob?.cancel()
  }

  private fun adaptDesktopResponse(response: WebAssetResponse): WebAssetResponse {
    if (response !is WebAssetResponse.Served || url != WebDocument.DOCUMENT_URL) {
      return response
    }
    val html = response.body.decodeToString()
    val prepared = DesktopDocumentPolicy.prepareDocumentHtml(html, allowJavaScript)
    return WebAssetResponse.Served(
      mimeType = response.mimeType,
      encoding = response.encoding,
      headers = DesktopDocumentPolicy.documentHeaders(allowJavaScript),
      body = prepared.encodeToByteArray(),
    )
  }
}
