package dev.marzahn.gloriana.logic.characters.files

import dev.marzahn.gloriana.logic.files.JSON_FILE_LIMIT_BYTES

internal object CardLimits {
  const val CARD_JSON_BASE64_CHARACTERS = (JSON_FILE_LIMIT_BYTES + 2) / 3 * 4
  const val AVATAR_PIXELS = 16L * 1024 * 1024
}
