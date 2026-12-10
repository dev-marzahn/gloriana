package dev.marzahn.gloriana.ui.rendering.links

import androidx.compose.ui.platform.UriHandler
import java.io.IOException

internal actual fun openExternalUri(uriHandler: UriHandler, url: String): Boolean = try {
  uriHandler.openUri(url)
  true
} catch (_: IllegalArgumentException) {
  false
} catch (_: UnsupportedOperationException) {
  false
} catch (_: IOException) {
  false
}
