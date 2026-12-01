package dev.marzahn.gloriana.ui.chats

import android.content.ClipData
import android.os.Build
import androidx.compose.ui.platform.ClipEntry

internal actual fun plainTextClip(text: String): ClipEntry = ClipEntry(ClipData.newPlainText(null, text))

internal actual val copyShowsItsOwnConfirmation: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

internal actual val commandKeyIsMeta: Boolean = false

internal actual val keyboardAndPointerFirst: Boolean = false
