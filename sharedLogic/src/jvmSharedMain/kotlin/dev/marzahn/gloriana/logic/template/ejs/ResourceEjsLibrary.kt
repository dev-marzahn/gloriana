package dev.marzahn.gloriana.logic.template.ejs

import org.koin.core.module.Module
import org.koin.dsl.module

internal object ResourceEjsLibrary : EjsLibrary {
  private val source by lazy { LIBRARY_FILES.joinToString(";\n") { file -> resource(file) } }

  override fun source(): String = source

  private fun resource(file: String): String =
    checkNotNull(ResourceEjsLibrary::class.java.getResourceAsStream(file)) { "Missing EJS library file $file" }
      .use { it.readBytes().decodeToString() }
}

private val LIBRARY_FILES = listOf("ejs.js", "ejs-bindings.js")

internal actual val ejsLibraryModule: Module = module {
  single<EjsLibrary> { ResourceEjsLibrary }
}
