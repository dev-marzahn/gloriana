import org.gradle.api.Action
import org.gradle.api.Task
import org.gradle.api.file.DirectoryProperty
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

private val signatureExtensions = listOf(".SF", ".DSA", ".RSA", ".EC")

private fun isJarSignatureEntry(name: String): Boolean {
  if (!name.startsWith("META-INF/")) return false
  val leaf = name.removePrefix("META-INF/")
  return '/' !in leaf && signatureExtensions.any { leaf.endsWith(it, ignoreCase = true) }
}

internal fun stripJarSignatures(jar: File): Boolean {
  val rewritten = File(jar.parentFile, "${jar.name}.unsigned")
  ZipFile(jar).use { input ->
    val entries = input.entries().toList()
    if (entries.none { isJarSignatureEntry(it.name) }) return false
    ZipOutputStream(rewritten.outputStream().buffered()).use { output ->
      for (entry in entries) {
        if (isJarSignatureEntry(entry.name)) continue
        output.putNextEntry(ZipEntry(entry.name).apply { time = entry.time })
        if (!entry.isDirectory) input.getInputStream(entry).use { it.copyTo(output) }
        output.closeEntry()
      }
    }
  }
  Files.move(rewritten.toPath(), jar.toPath(), StandardCopyOption.REPLACE_EXISTING)
  return true
}

class StripJarSignaturesAction(private val outputDir: DirectoryProperty) : Action<Task> {
  override fun execute(task: Task) {
    outputDir.get().asFile.walkTopDown()
      .filter { it.isFile && it.extension == "jar" }
      .forEach(::stripJarSignatures)
  }
}
