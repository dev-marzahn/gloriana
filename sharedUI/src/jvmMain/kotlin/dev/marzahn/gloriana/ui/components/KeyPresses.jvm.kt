package dev.marzahn.gloriana.ui.components

private val osName = System.getProperty("os.name").orEmpty()

internal actual val commandKeyIsMeta: Boolean = osName.startsWith("Mac")

internal actual val altBackspaceUndoes: Boolean = osName.startsWith("Windows")
