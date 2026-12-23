package dev.marzahn.gloriana.logic.architecture

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.container.KoScope
import kotlin.test.Test
import kotlin.test.assertEquals

private const val ENGINE_HOME = "dev.marzahn.gloriana.logic.network"
private val engineImports = listOf("io.ktor.client.engine.okhttp", "okhttp3.OkHttpClient")

private fun KoScope.enginesBuiltElsewhere(): List<String> = files
  .filterNot { it.packagee?.name == ENGINE_HOME }
  .flatMap { file ->
    file.imports.filter { import -> engineImports.any(import.name::startsWith) }
      .map { "${file.nameWithExtension}: ${it.name}" }
  }

class SharedHttpEngineTest {
  @Test
  fun everyHttpClientIsBuiltOnTheSharedEngine() {
    assertEquals(emptyList(), Konsist.scopeFromProduction().enginesBuiltElsewhere())
  }

  @Test
  fun aClientWithAnEngineOfItsOwnIsCaught() {
    assertEquals(
      listOf(
        "BuildsItsOwnEngine.kt: io.ktor.client.engine.okhttp.OkHttp",
        "BuildsItsOwnEngine.kt: okhttp3.OkHttpClient",
      ),
      Konsist.scopeFromDirectory("sharedLogic/src/jvmTest/resources/httpEngines").enginesBuiltElsewhere(),
    )
  }
}
