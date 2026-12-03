package dev.marzahn.gloriana.logic.files

private val UnsafeFileNameCharacters = Regex("""[/\\:*?"<>|\p{Cntrl}]""")

fun fileNameBase(name: String): String = UnsafeFileNameCharacters.replace(name, "_").trim().ifEmpty { "_" }
