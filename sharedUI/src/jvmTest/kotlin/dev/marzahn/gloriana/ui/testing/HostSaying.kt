package dev.marzahn.gloriana.ui.testing

import dev.marzahn.gloriana.logic.connection.api.HostErrorBody

val hostSayingNothing = HostErrorBody(text = "", message = null)

fun hostSaying(message: String) = HostErrorBody(text = message, message = message)
