package dev.marzahn.gloriana.stubhost

import java.net.URL
import java.net.URLClassLoader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FormatReaderOrderTest {
  @Test
  fun `formatReaders holds every format with no null regardless of which reader initialises first`() {
    val expectedFormats = ApiFormat.all.toSet()
    assertEquals(expectedFormats.size, formatReaders.size)
    val testClasses = FormatReader::class.java.protectionDomain.codeSource.location
    val parent = FormatReader::class.java.classLoader

    formatReaders.map { it.javaClass.name }.forEach { readerClassName ->
      FreshFixtureClassLoader(testClasses, parent).use { loader ->
        Class.forName(readerClassName, true, loader)
        val loadedReaders = loadFormatReaders(loader)
        val getFormat = Class.forName(FormatReader::class.java.name, true, loader).getMethod("getFormat")

        assertTrue(loadedReaders.none { it == null }, "no reader is null when $readerClassName initialises first")
        assertEquals(expectedFormats.size, loadedReaders.size, readerClassName)
        assertEquals(expectedFormats, loadedReaders.map { getFormat.invoke(it) }.toSet(), readerClassName)
      }
    }
  }

  private fun loadFormatReaders(loader: ClassLoader): List<*> {
    val holder = Class.forName("dev.marzahn.gloriana.stubhost.FormatReaderKt", true, loader)
    return holder.getDeclaredMethod("getFormatReaders").invoke(null) as List<*>
  }

  private class FreshFixtureClassLoader(
    testClasses: URL,
    parent: ClassLoader,
  ) : URLClassLoader(arrayOf(testClasses), parent) {
    override fun loadClass(name: String, resolve: Boolean): Class<*> {
      val loaded = findLoadedClass(name)
        ?: if (findResource("${name.replace('.', '/')}.class") != null) findClass(name) else null
      return loaded?.also { if (resolve) resolveClass(it) } ?: super.loadClass(name, resolve)
    }
  }
}
