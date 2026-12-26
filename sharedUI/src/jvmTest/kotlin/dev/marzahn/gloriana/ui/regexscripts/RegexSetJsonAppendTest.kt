package dev.marzahn.gloriana.ui.regexscripts

import dev.marzahn.gloriana.logic.app.ApplicationScope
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
import dev.marzahn.gloriana.ui.testing.textsQueuedOnceDone
import dev.marzahn.gloriana.ui.testing.whenIt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import java.util.concurrent.CountDownLatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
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

  private val newSet = NewRegexSetRoute(Opening(Uuid.random()))

  private val savedSet = RegexSetRoute(newSet.opening.id)

  private fun wavesFile() = file("waves.json", RegexScriptJson.toJson(script("Waves")))

  private suspend fun harborSaved() = getString(Res.string.snack_saved, "Harbor")

  private suspend fun wavesNotAdded() = getString(Res.string.regex_json_not_added_during_save, "waves.json")

  private suspend fun CoroutineScope.shownStatusSet(library: LiveLibrary): RegexSetViewModel {
    library.koin.get<RegexSetRepository>().save(statusSet)
    val page = library.viewModel<RegexSetViewModel>()
    keepShowing(page.state)
    page.show(RegexSetRoute(statusSet.id))
    page.state.whenIt<RegexSetPageState.Shown>()
    return page
  }

  private fun onNewSetPage(test: suspend (LiveLibrary, RegexSetPagesOnStack, RegexSetViewModel) -> Unit) =
    LiveLibrary.use { library ->
      library.withRegexSetPages { pages -> test(library, pages, pages.open(newSet)) }
    }

  private suspend fun RegexSetPagesOnStack.savedWhileReading(
    page: RegexSetViewModel,
    file: PickedFile,
  ): RegexSetViewModel {
    page.on(RegexSetIntent.Edit(RegexSetEdit.SetName("Harbor")))
    page.on(RegexSetIntent.AddFromJson(file))
    return replacedBy(savedSet) { page.on(RegexSetIntent.Save) }
  }

  private suspend fun LiveLibrary.nextMessage(): String =
    withTimeout(HANG_LIMIT) { koin.get<AppMessages>().messages.first().text }

  private suspend fun LiveLibrary.textsOnceDone(): List<String> =
    koin.get<AppMessages>().textsQueuedOnceDone(koin.get<ApplicationScope>())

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
  fun aFileReadAfterANewSetWasFirstSavedIsSaidNotToBeAddedOnTheSavedPage() = onNewSetPage { library, pages, page ->
    val slow = SlowFile(wavesFile())

    val savedPage = pages.savedWhileReading(page, slow)
    slow.arrive()

    val messages = library.textsOnceDone()
    val shown = savedPage.state.whenIt<RegexSetPageState.Shown>()
    assertEquals(listOf(harborSaved(), wavesNotAdded()), messages)
    assertEquals(emptyList(), shown.scriptNames)
    assertFalse(shown.hasChanges)
  }

  @Test
  fun aFileThatIsNoRegexScriptReadAfterANewSetWasFirstSavedIsNamedOnTheSavedPage() =
    onNewSetPage { library, pages, page ->
      val slow = SlowFile(file("notes.json", "[1]"))

      val savedPage = pages.savedWhileReading(page, slow)
      slow.arrive()

      library.textsOnceDone()
      savedPage.state.whenIt<RegexSetPageState.Shown> { it.session.rejectedJsonFile == "notes.json" }
    }

  @Test
  fun aFileReadWhileANewSetIsBeingSavedIsSaidNotToBeAdded() = onNewSetPage { library, pages, page ->
    page.on(RegexSetIntent.Edit(RegexSetEdit.SetName("Harbor")))
    library.writes.hold()
    try {
      page.on(RegexSetIntent.Save)
      library.writes.awaitCaught()
      page.on(RegexSetIntent.AddFromJson(wavesFile()))
      assertEquals(wavesNotAdded(), library.nextMessage())
    } finally {
      library.writes.release()
    }
    library.textsOnceDone()

    assertEquals(emptyList(), library.koin.get<RegexSetRepository>().find(newSet.opening.id)?.scripts)
  }

  @Test
  fun leavingANewSetsPageForGoodDropsTheFileBeingRead() = onNewSetPage { library, pages, page ->
    val slow = SlowFile(wavesFile())
    page.on(RegexSetIntent.AddFromJson(slow))

    pages.goBack()
    slow.arrive()

    assertEquals(emptyList(), library.textsOnceDone())
  }

  @Test
  fun leavingForGoodAfterAFirstSaveFromAReplacementsPageDropsTheFileBeingRead() =
    onNewSetPage { library, pages, page ->
      val slow = SlowFile(wavesFile())
      page.on(RegexSetIntent.Edit(RegexSetEdit.SetName("Harbor")))
      val stars = script("Stars")
      page.on(RegexSetIntent.Edit(RegexSetEdit.AppendScripts(listOf(stars))))
      page.on(RegexSetIntent.AddFromJson(slow))
      val replacementPage = pages.open(newSet.replacementRoute(stars.id))
      pages.replacedBy(savedSet.replacementRoute(stars.id)) { replacementPage.on(RegexSetIntent.Save) }

      pages.returnToRoot()
      slow.arrive()

      assertEquals(listOf(harborSaved()), library.textsOnceDone())
    }

  @Test
  fun closingTheSavedSetsPageInChatsStillReportsTheFileOnItsPageInTheLibrary() =
    onNewSetPage { library, pages, page ->
      val slow = SlowFile(wavesFile())
      pages.savedWhileReading(page, slow)
      pages.open(RegexSetRoute(savedSet.id, RegexSetPageFrom.Chat))

      pages.goBack()
      slow.arrive()

      assertEquals(listOf(harborSaved(), wavesNotAdded()), library.textsOnceDone())
    }

  @Test
  fun leavingTheSavedPageForGoodDropsTheFileBeingRead() = onNewSetPage { library, pages, page ->
    val slow = SlowFile(file("notes.json", "[1]"))
    pages.savedWhileReading(page, slow)

    pages.goBack()
    slow.arrive()
    library.textsOnceDone()

    val session = library.koin.get<RegexSetSessions>().current(savedSet.edited)
    assertNull(session.rejectedJsonFile)
  }

  @Test
  fun aFileReadWhileAStoredSetWasSavedJoinsTheSavedEdits() = inLibraryWithMainOnItsOwnThread { library ->
    val page = shownStatusSet(library)
    val slow = SlowFile(wavesFile())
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
