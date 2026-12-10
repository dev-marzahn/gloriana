package dev.marzahn.gloriana.ui.rendering.links

import android.content.ActivityNotFoundException
import androidx.compose.ui.platform.UriHandler

internal actual fun openExternalUri(uriHandler: UriHandler, url: String): Boolean = try {
  uriHandler.openUri(url)
  true
} catch (_: ActivityNotFoundException) {
  false
} catch (_: IllegalArgumentException) {
  false
}
