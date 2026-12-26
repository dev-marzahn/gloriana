import java.io.File
import java.nio.file.Files

private const val JPACKAGE_STATE_LEFT_OUT_OF_THE_MSI = "app/.jpackage.xml"
private const val PACKAGE_NAME_ADDED_TO_THE_MSI = "app/.package"
private const val NO_MISMATCH = -1L

internal fun checkMsiUnpacksToApp(packedApp: File, unpackedApp: File) {
  val packed = packedApp.relativeFilePaths() - JPACKAGE_STATE_LEFT_OUT_OF_THE_MSI
  val unpacked = unpackedApp.relativeFilePaths() - PACKAGE_NAME_ADDED_TO_THE_MSI
  val changed = packed.intersect(unpacked).filter { path ->
    Files.mismatch(File(packedApp, path).toPath(), File(unpackedApp, path).toPath()) != NO_MISMATCH
  }
  val differences = changed.map { "changed: $it" } +
    (packed - unpacked).map { "only in the app: $it" } +
    (unpacked - packed).map { "only in the .msi: $it" }
  check(differences.isEmpty()) {
    "The .msi doesn't unpack to the app that was packed:\n${differences.joinToString("\n")}"
  }
}

private fun File.relativeFilePaths(): Set<String> =
  walkTopDown().filter { it.isFile }.map { it.relativeTo(this).invariantSeparatorsPath }.toSortedSet()
