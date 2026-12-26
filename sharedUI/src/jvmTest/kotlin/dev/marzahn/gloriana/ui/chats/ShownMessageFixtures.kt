package dev.marzahn.gloriana.ui.chats

import kotlin.uuid.Uuid

internal fun shownMessage(
  id: Uuid,
  byUser: Boolean,
  text: String,
  look: MessageLook,
) = ShownMessage(
  id,
  byUser,
  text,
  look,
  hidden = false,
  swipe = ShownSwipe(index = 0, count = 1),
  swipeControl = null,
  sideFailure = null,
  position = null,
  reasoning = "",
)
