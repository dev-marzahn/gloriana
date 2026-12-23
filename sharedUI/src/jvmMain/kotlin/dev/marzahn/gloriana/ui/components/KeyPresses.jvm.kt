package dev.marzahn.gloriana.ui.components

internal actual val commandKeyIsMeta: Boolean = System.getProperty("os.name").orEmpty().startsWith("Mac")
