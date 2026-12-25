package dev.marzahn.gloriana.logic.di

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.assets.CacheDirectory
import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.characters.AvatarTranscoder
import dev.marzahn.gloriana.logic.characters.charactersModule
import dev.marzahn.gloriana.logic.chat.chatsModule
import dev.marzahn.gloriana.logic.contextlog.ContextLogDatabase
import dev.marzahn.gloriana.logic.debug.DebuggableBuild
import dev.marzahn.gloriana.logic.generation.LosableKeepAlive
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.tasks.KeepAlive
import dev.marzahn.gloriana.logic.testing.guardedContextLogDatabase
import dev.marzahn.gloriana.logic.testing.guardedGlorianaDatabase
import dev.marzahn.gloriana.logic.testing.stopBeforeItsDatabaseCloses
import org.junit.jupiter.api.io.TempDir
import org.koin.core.Koin
import org.koin.core.annotation.KoinInternalApi
import org.koin.core.module.Module
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.nio.file.Path
import kotlin.reflect.KClass
import kotlin.test.Test
import kotlin.test.assertTrue

class CharactersAndChatsGraphTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun everyCharactersDefinitionIsBuilt() = withAppGraph { koin -> koin.buildsAllOf(charactersModule) }

  @Test
  fun everyChatsDefinitionIsBuilt() = withAppGraph { koin -> koin.buildsAllOf(chatsModule) }

  private fun Koin.buildsAllOf(module: Module) {
    val types = module.definedTypes()
    assertTrue(types.isNotEmpty())
    types.forEach { type -> get<Any>(type) }
  }

  @OptIn(KoinInternalApi::class)
  private fun Module.definedTypes(): Set<KClass<*>> =
    mappings.values.mapTo(LinkedHashSet()) { it.beanDefinition.primaryType }

  private fun withAppGraph(block: (Koin) -> Unit) {
    val platform = module {
      single { LibraryDirectory { directory } }
      single { CacheDirectory { directory.resolve("cache") } }
      single { guardedGlorianaDatabase(directory) }
      single { guardedContextLogDatabase(directory) }
      single { DebuggableBuild { false } }
      single { AvatarTranscoder { _, _ -> null } }
      single<KeepAlive> { LosableKeepAlive() }
    }
    val app = koinApplication(createEagerInstances = false) { modules(logicModule, platform) }
    try {
      block(app.koin)
    } finally {
      app.koin.get<ApplicationScope>().stopBeforeItsDatabaseCloses()
      app.koin.get<GlorianaDatabase>().close()
      app.koin.get<ContextLogDatabase>().close()
      app.close()
    }
  }
}
