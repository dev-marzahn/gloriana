package dev.marzahn.gloriana.ui.chats

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry
import java.awt.datatransfer.StringSelection

@OptIn(ExperimentalComposeUiApi::class)
internal actual fun plainTextClip(text: String): ClipEntry = ClipEntry(StringSelection(text))

internal actual val copyShowsItsOwnConfirmation: Boolean = false

internal actual val commandKeyIsMeta: Boolean = System.getProperty("os.name").orEmpty().startsWith("Mac")

internal actual val keyboardAndPointerFirst: Boolean = true
