package dev.marzahn.gloriana.logic.files

private val UnsafeFileNameCharacters = Regex("""[/\\:*?"<>|\p{Cntrl}]""")

fun fileNameBase(name: String): String = UnsafeFileNameCharacters.replace(name, "_").trim().ifEmpty { "_" }

internal fun stripFileExtension(fileName: String): String {
  val dot = fileName.lastIndexOf('.')
  return if (dot > 0) fileName.substring(0, dot) else fileName
}
