package dev.marzahn.gloriana.ui.text

import java.util.Locale

actual fun grouped(value: Int): String = String.format(Locale.getDefault(), "%,d", value)

actual fun grouped(value: Long): String = String.format(Locale.getDefault(), "%,d", value)
