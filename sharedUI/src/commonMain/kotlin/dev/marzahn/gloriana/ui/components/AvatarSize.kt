package dev.marzahn.gloriana.ui.components

import androidx.compose.ui.unit.Dp
import dev.marzahn.elizabeth.ElizabethTokens

enum class AvatarSize(val side: Dp) {
  List(ElizabethTokens.avatarTouch),
  ListPane(ElizabethTokens.avatarDense),
  Header(ElizabethTokens.imageTile),
}
