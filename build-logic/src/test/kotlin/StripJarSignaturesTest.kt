import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StripJarSignaturesTest {
  @Test
  fun stripsTopLevelSignatureFilesAndKeepsOtherEntries() {
    val dir = Files.createTempDirectory("strip-jar-test").toFile()
    try {
      val jar = File(dir, "signed.jar")
      val classBytes = byteArrayOf(0xCA.toByte(), 0xFE.toByte(), 0xBA.toByte(), 0xBE.toByte())
      writeJar(
        jar,
        mapOf(
          "META-INF/MANIFEST.MF" to "Manifest-Version: 1.0\n".toByteArray(),
          "META-INF/BCRSA204.SF" to "sig".toByteArray(),
          "META-INF/BCRSA204.RSA" to "rsa".toByteArray(),
          "META-INF/CERT.DSA" to "dsa".toByteArray(),
          "META-INF/cert.ec" to "ec".toByteArray(),
          "META-INF/LICENSE.md" to "MIT".toByteArray(),
          "META-INF/services/java.security.Provider" to "impl".toByteArray(),
          "META-INF/nested/keep.SF" to "nested".toByteArray(),
          "org/example/App.class" to classBytes,
        ),
      )

      assertTrue(stripJarSignatures(jar))

      val remaining = readJar(jar)
      assertEquals(
        setOf(
          "META-INF/MANIFEST.MF",
          "META-INF/LICENSE.md",
          "META-INF/services/java.security.Provider",
          "META-INF/nested/keep.SF",
          "org/example/App.class",
        ),
        remaining.keys,
      )
      assertContentEquals(classBytes, remaining.getValue("org/example/App.class"))
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun leavesUnsignedJarUntouched() {
    val dir = Files.createTempDirectory("strip-jar-unsigned").toFile()
    try {
      val jar = File(dir, "unsigned.jar")
      writeJar(
        jar,
        mapOf(
          "META-INF/MANIFEST.MF" to "Manifest-Version: 1.0\n".toByteArray(),
          "org/example/App.class" to "bytes".toByteArray(),
        ),
      )
      val before = jar.readBytes()

      assertFalse(stripJarSignatures(jar))
      assertContentEquals(before, jar.readBytes())
    } finally {
      dir.deleteRecursively()
    }
  }

  private fun writeJar(jar: File, entries: Map<String, ByteArray>) {
    ZipOutputStream(jar.outputStream().buffered()).use { zip ->
      entries.forEach { (name, bytes) ->
        zip.putNextEntry(ZipEntry(name))
        zip.write(bytes)
        zip.closeEntry()
      }
    }
  }

  private fun readJar(jar: File): Map<String, ByteArray> =
    ZipFile(jar).use { zip ->
      zip.entries().asSequence().associate { entry ->
        entry.name to zip.getInputStream(entry).readBytes()
      }
    }
}
