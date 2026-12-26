package dev.marzahn.gloriana.logic.files

import dev.marzahn.gloriana.logic.app.fallingBackTo
import java.nio.file.Files
import java.nio.file.Path

internal fun deleteQuietly(file: Path) {
  fallingBackTo(false) { Files.deleteIfExists(file) }
}
