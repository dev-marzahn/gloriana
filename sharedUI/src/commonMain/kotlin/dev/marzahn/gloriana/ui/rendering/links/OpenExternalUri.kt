package dev.marzahn.gloriana.ui.rendering.links

import androidx.compose.ui.platform.UriHandler

internal expect fun openExternalUri(uriHandler: UriHandler, url: String): Boolean
