package dev.marzahn.gloriana.ui.chats

import kotlin.uuid.Uuid

internal fun shownMessage(
  id: Uuid,
  byUser: Boolean,
  text: String,
  look: MessageLook,
  hidden: Boolean = false,
  swipes: SwipePlace? = null,
  sideFailure: SideFailure? = null,
  position: Long? = null,
  reasoning: String = "",
) = ShownMessage(id, byUser, text, look, hidden, swipes, sideFailure, position, reasoning)
