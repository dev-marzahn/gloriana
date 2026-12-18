package dev.marzahn.gloriana.ui.chats

import kotlin.uuid.Uuid

internal fun shownMessage(
  id: Uuid,
  byUser: Boolean,
  text: String,
  look: MessageLook,
  hidden: Boolean = false,
  swipe: ShownSwipe = ShownSwipe(index = 0, count = 1),
  swipeControl: SwipeControlMode? = null,
  sideFailure: SideFailure? = null,
  position: Long? = null,
  reasoning: String = "",
) = ShownMessage(
  id,
  byUser,
  text,
  look,
  hidden,
  swipe,
  swipeControl,
  sideFailure,
  position,
  reasoning,
)
