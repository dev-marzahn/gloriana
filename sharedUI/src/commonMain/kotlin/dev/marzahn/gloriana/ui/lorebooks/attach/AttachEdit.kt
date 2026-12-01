package dev.marzahn.gloriana.ui.lorebooks.attach

import kotlin.uuid.Uuid

sealed interface AttachEdit {
  fun applied(to: Set<Uuid>): Set<Uuid>

  data class Attach(val lorebookId: Uuid) : AttachEdit {
    override fun applied(to: Set<Uuid>) = to + lorebookId
  }

  data class Detach(val lorebookId: Uuid) : AttachEdit {
    override fun applied(to: Set<Uuid>) = to - lorebookId
  }
}
