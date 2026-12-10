package dev.marzahn.gloriana.logic.regexscripts.export

import dev.marzahn.gloriana.logic.files.ByteSink
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal actual val regexSetExportModule: Module = module {
  single { JvmRegexZipWriter() } bind RegexZipWriter::class
}

internal class JvmRegexZipWriter : RegexZipWriter {
  override fun write(entries: List<Pair<String, String>>, sink: ByteSink) {
    ZipOutputStream(ByteSinkOutputStream(sink), StandardCharsets.UTF_8).use { zip ->
      for ((name, content) in entries) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.encodeToByteArray())
        zip.closeEntry()
      }
    }
  }
}

private class ByteSinkOutputStream(private val sink: ByteSink) : OutputStream() {
  private val singleByte = ByteArray(1)

  override fun write(b: Int) {
    singleByte[0] = b.toByte()
    sink.write(singleByte, 0, 1)
  }

  override fun write(b: ByteArray, off: Int, len: Int) {
    sink.write(b, off, len)
  }
}
