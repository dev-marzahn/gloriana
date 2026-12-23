package dev.marzahn.gloriana.ui.regexscripts

import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.template.engine.ScriptEngine
import dev.marzahn.gloriana.logic.template.engine.ScriptLimits
import dev.marzahn.gloriana.logic.template.engine.scriptEngineModule
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalCoroutinesApi::class)
class RegexSetFindChecksTest {
  @BeforeTest
  fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest
  fun reset() = Dispatchers.resetMain()

  private class FailsToOpenOnce : ScriptEngine {
    private val working = koinApplication { modules(scriptEngineModule) }.koin.get<ScriptEngine>()
    val failed = CompletableDeferred<Unit>()

    override fun open(limits: ScriptLimits) =
      if (failed.complete(Unit)) throw IOException("no engine") else working.open(limits)
  }

  @Test
  fun aFindEditedAfterACheckFailedIsCheckedAgain() {
    val engine = FailsToOpenOnce()
    LiveLibrary.use(extraModule = module { single<ScriptEngine> { engine } }) { library ->
      runBlocking {
        val script = blankRegexScript(UuidV7IdFactory.newId()).copy(scriptName = "Stars", findRegex = "/a/g")
        val set = RegexSet(UuidV7IdFactory.newId(), "Status", scripts = listOf(script))
        library.koin.get<RegexSetRepository>().save(set)
        val page = library.viewModel<RegexSetViewModel>()
        page.show(RegexSetRoute(set.id))
        val showing = launch { page.state.collect {} }
        withTimeout(WAIT_MILLIS) {
          engine.failed.await()
          page.state.first { it is RegexSetPageState.Shown }

          page.on(RegexSetIntent.Edit(RegexSetEdit.SetScript(script.copy(findRegex = "/(/g"))))

          page.state.first { it is RegexSetPageState.Shown && it.invalidScriptIds == setOf(script.id) }
        }
        showing.cancel()
      }
    }
  }
}
