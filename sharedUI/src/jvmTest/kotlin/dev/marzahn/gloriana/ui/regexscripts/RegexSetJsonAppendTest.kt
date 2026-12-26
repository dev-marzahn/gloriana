package dev.marzahn.gloriana.ui.regexscripts

import dev.marzahn.gloriana.logic.files.InMemoryPickedFile
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.regexscripts.RegexScriptJson
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import dev.marzahn.gloriana.logic.testing.HANG_LIMIT
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.regex_added_from_json
import dev.marzahn.gloriana.ui.resources.regex_json_not_added_during_save
import dev.marzahn.gloriana.ui.resources.snack_saved
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.inLibraryWithMainOnItsOwnThread
import dev.marzahn.gloriana.ui.testing.keepShowing
import dev.marzahn.gloriana.ui.testing.whenIt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import java.util.concurrent.CountDownLatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class RegexSetJsonAppendTest {
  private class SlowFile(private val file: PickedFile) : PickedFile {
    private val arrived = CountDownLatch(1)

    override val name = file.name

    override fun open(): OpenedFile {
      arrived.await()
      return file.open()
    }

    fun arrive() = arrived.countDown()
  }

  private fun file(name: String, text: String) = InMemoryPickedFile(name, text.encodeToByteArray())

  private fun script(name: String) =
    blankRegexScript(Uuid.random()).copy(scriptName = name, findRegex = "/a/g")

  private val statusSet = RegexSet(Uuid.random(), "Status", scripts = listOf(script("Stars")))

  private val RegexSetPageState.Shown.scriptNames get() = draft.scripts.map(RegexScript::scriptName)

  private suspend fun CoroutineScope.shownPage(library: LiveLibrary, route: RegexSetPageRoute): RegexSetViewModel {
    val page = library.viewModel<RegexSetViewModel>()
    keepShowing(page.state)
    page.show(route)
    page.state.whenIt<RegexSetPageState.Shown>()
    return page
  }

  private suspend fun CoroutineScope.shownStatusSet(library: LiveLibrary): RegexSetViewModel {
    library.koin.get<RegexSetRepository>().save(statusSet)
    return shownPage(library, RegexSetRoute(statusSet.id))
  }

  private suspend fun LiveLibrary.nextMessage(): String =
    withTimeout(HANG_LIMIT) { koin.get<AppMessages>().messages.first().text }

  @Test
  fun scriptsFromAFileJoinTheUnsavedEditsAndAnyOtherFileIsNamedAsRejected() =
    inLibraryWithMainOnItsOwnThread { library ->
      val page = shownStatusSet(library)
      page.on(RegexSetIntent.Edit(RegexSetEdit.SetName("Harbor")))
      val twoScripts = listOf("Waves", "Tides").joinToString(prefix = "[", postfix = "]") {
        RegexScriptJson.toJson(script(it))
      }

      page.on(RegexSetIntent.AddFromJson(file("waves.json", twoScripts)))
      val added = page.state.whenIt<RegexSetPageState.Shown> { it.draft.scripts.size == 3 }
      val message = library.nextMessage()
      page.on(RegexSetIntent.AddFromJson(file("notes.json", "[1]")))
      val rejected = page.state.whenIt<RegexSetPageState.Shown> { it.session.rejectedJsonFile != null }

      assertEquals("Harbor", added.draft.name)
      assertEquals(listOf("Stars", "Waves", "Tides"), added.scriptNames)
      assertEquals(getPluralString(Res.plurals.regex_added_from_json, 2, 2), message)
      assertEquals("notes.json", rejected.session.rejectedJsonFile)
      assertEquals(added.draft, rejected.draft)
    }

  @Test
  fun aFileReadWhileANewSetWasSavedIsSaidNotToBeAdded() = inLibraryWithMainOnItsOwnThread { library ->
    val page = shownPage(library, NewRegexSetRoute(Opening(Uuid.random())))
    val slow = SlowFile(file("waves.json", RegexScriptJson.toJson(script("Waves"))))
    page.on(RegexSetIntent.Edit(RegexSetEdit.SetName("Harbor")))

    page.on(RegexSetIntent.AddFromJson(slow))
    page.on(RegexSetIntent.Save)
    val saved = library.nextMessage()
    slow.arrive()

    assertEquals(getString(Res.string.snack_saved, "Harbor"), saved)
    assertEquals(getString(Res.string.regex_json_not_added_during_save, "waves.json"), library.nextMessage())
  }

  @Test
  fun aFileReadWhileAStoredSetWasSavedJoinsTheSavedEdits() = inLibraryWithMainOnItsOwnThread { library ->
    val page = shownStatusSet(library)
    val slow = SlowFile(file("waves.json", RegexScriptJson.toJson(script("Waves"))))
    page.on(RegexSetIntent.Edit(RegexSetEdit.SetName("Harbor")))

    page.on(RegexSetIntent.AddFromJson(slow))
    page.on(RegexSetIntent.Save)
    page.state.whenIt<RegexSetPageState.Shown> { it.savedName == "Harbor" && it.session.unsaved == null }
    slow.arrive()
    val added = page.state.whenIt<RegexSetPageState.Shown> { it.hasChanges }

    assertEquals("Harbor", added.draft.name)
    assertEquals(listOf("Stars", "Waves"), added.scriptNames)
  }
}
