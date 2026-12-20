package dev.marzahn.gloriana.ui.rendering.web.live

internal fun interface SectionRead {
  fun readThen(onRead: () -> Unit)
}

internal class HeldKeys<E>(private val deliver: (E) -> Unit) {
  private val held = ArrayDeque<E>()

  fun hold(event: E, readFirst: SectionRead?): Boolean {
    val read = readFirst?.takeIf { held.isEmpty() }
    if (held.isEmpty() && read == null) return false
    held.addLast(event)
    read?.readThen(::release)
    return true
  }

  private fun release() {
    while (held.isNotEmpty()) deliver(held.removeFirst())
  }
}
