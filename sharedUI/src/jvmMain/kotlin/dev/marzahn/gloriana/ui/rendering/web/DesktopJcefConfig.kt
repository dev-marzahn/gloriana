package dev.marzahn.gloriana.ui.rendering.web

import dev.marzahn.gloriana.ui.rendering.links.MessageLinkUrl
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Base64
import kotlin.math.ceil

object DesktopJcefConfig {
  const val DESKTOP_POOL_CAPACITY: Int = 3
  const val ABOUT_BLANK: String = "about:blank"
  const val DEAD_LOCAL_PROXY: String = WebViewDefaults.DEAD_LOCAL_PROXY

  val SignInHelperChromiumArgs: List<String> = listOf(
    "--disable-background-networking",
    "--disable-component-update",
  )

  val ChromiumArgs: List<String> = listOf(
    "--proxy-server=http://$DEAD_LOCAL_PROXY",
    "--proxy-bypass-list=<-loopback>",
    "--force-webrtc-ip-handling-policy=disable_non_proxied_udp",
  ) + SignInHelperChromiumArgs

  fun isAllowedNavigation(url: String?, isUserGesture: Boolean): Boolean {
    if (isUserGesture || url.isNullOrEmpty()) return false
    return url == WebDocument.DOCUMENT_URL || url == ABOUT_BLANK
  }

  fun handleBeforeBrowse(
    url: String?,
    isMainFrame: Boolean,
    isUserGesture: Boolean,
    onLinkTap: ((String) -> Unit)?,
  ): Boolean {
    if (isAllowedNavigation(url, isUserGesture)) return false
    forwardLinkTap(url, isMainFrame, isUserGesture, onLinkTap)
    return true
  }

  fun handleOpenUrlFromTab(
    targetUrl: String?,
    isMainFrame: Boolean,
    isUserGesture: Boolean,
    onLinkTap: ((String) -> Unit)?,
  ): Boolean {
    forwardLinkTap(targetUrl, isMainFrame, isUserGesture, onLinkTap)
    return true
  }

  private fun forwardLinkTap(
    url: String?,
    isMainFrame: Boolean,
    isUserGesture: Boolean,
    onLinkTap: ((String) -> Unit)?,
  ) {
    if (isMainFrame && isUserGesture) {
      MessageLinkUrl.parse(url)?.let { onLinkTap?.invoke(it.raw) }
    }
  }

  fun parseLayoutMetricsHeightCss(rawJson: String?): Int {
    if (rawJson.isNullOrBlank()) return 0
    return try {
      val root = Json.parseToJsonElement(rawJson).jsonObject
      val height = root["cssContentSize"]?.jsonObject?.get("height")?.jsonPrimitive?.doubleOrNull
        ?: root["contentSize"]?.jsonObject?.get("height")?.jsonPrimitive?.doubleOrNull
      if (height != null && height.isFinite() && height > 0.0) ceil(height).toInt() else 0
    } catch (_: IllegalArgumentException) {
      0
    }
  }

  fun parseScreenshotPng(rawJson: String?): ByteArray? {
    if (rawJson.isNullOrBlank()) return null
    return try {
      val data = Json.parseToJsonElement(rawJson).jsonObject["data"]?.jsonPrimitive?.content
      if (data.isNullOrEmpty()) null else Base64.getDecoder().decode(data)
    } catch (_: IllegalArgumentException) {
      null
    }
  }
}
