package dev.marzahn.gloriana.ui.state

import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.connection.HeaderDraft
import dev.marzahn.gloriana.logic.connection.HeaderValueInput
import dev.marzahn.gloriana.logic.connection.KeyInput
import dev.marzahn.gloriana.logic.connection.SecretsState
import dev.marzahn.gloriana.logic.files.ByteSink
import dev.marzahn.gloriana.logic.files.ExportDestination
import dev.marzahn.gloriana.logic.files.ExportFailure
import dev.marzahn.gloriana.logic.files.ExportProblem
import dev.marzahn.gloriana.logic.files.ExportWrite
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.lorebook.LorebookSaveResult
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.testing.HANG_LIMIT
import dev.marzahn.gloriana.ui.characters.CharacterIntent
import dev.marzahn.gloriana.ui.characters.CharacterPageState
import dev.marzahn.gloriana.ui.characters.CharacterViewModel
import dev.marzahn.gloriana.ui.characters.EditedCharacter
import dev.marzahn.gloriana.ui.characters.GreetingList
import dev.marzahn.gloriana.ui.chats.PickerKind
import dev.marzahn.gloriana.ui.chats.StartChatState
import dev.marzahn.gloriana.ui.chats.StartChatViewModel
import dev.marzahn.gloriana.ui.chats.StartOutcome
import dev.marzahn.gloriana.ui.chats.UNREACHABLE
import dev.marzahn.gloriana.ui.components.parseTagsText
import dev.marzahn.gloriana.ui.connections.ConnectionPageState
import dev.marzahn.gloriana.ui.connections.ConnectionRoute
import dev.marzahn.gloriana.ui.connections.ConnectionViewModel
import dev.marzahn.gloriana.ui.connections.FormErrors
import dev.marzahn.gloriana.ui.connections.FormField
import dev.marzahn.gloriana.ui.connections.PageActivity
import dev.marzahn.gloriana.ui.connections.PageIntent
import dev.marzahn.gloriana.ui.connections.SecretText
import dev.marzahn.gloriana.ui.connections.TestOutcome
import dev.marzahn.gloriana.ui.connections.ValueEdit
import dev.marzahn.gloriana.ui.contextlog.ContextLogIntent
import dev.marzahn.gloriana.ui.contextlog.ContextLogPageState
import dev.marzahn.gloriana.ui.contextlog.ContextLogRoute
import dev.marzahn.gloriana.ui.contextlog.ContextLogViewModel
import dev.marzahn.gloriana.ui.contextlog.LogFailureWords
import dev.marzahn.gloriana.ui.contextlog.LogOpenedFrom
import dev.marzahn.gloriana.ui.contextlog.contextLog
import dev.marzahn.gloriana.ui.files.SaveTarget
import dev.marzahn.gloriana.ui.lorebooks.LorebookEdit
import dev.marzahn.gloriana.ui.lorebooks.LorebookExports
import dev.marzahn.gloriana.ui.lorebooks.LorebookIntent
import dev.marzahn.gloriana.ui.lorebooks.LorebookPageState
import dev.marzahn.gloriana.ui.lorebooks.LorebookRoute
import dev.marzahn.gloriana.ui.lorebooks.LorebookViewModel
import dev.marzahn.gloriana.ui.lorebooks.entry.ChipTyping
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.personas.PersonaIntent
import dev.marzahn.gloriana.ui.personas.PersonaPageState
import dev.marzahn.gloriana.ui.personas.PersonaRoute
import dev.marzahn.gloriana.ui.personas.PersonaViewModel
import dev.marzahn.gloriana.ui.presets.PresetExports
import dev.marzahn.gloriana.ui.presets.PresetIntent
import dev.marzahn.gloriana.ui.presets.PresetPageState
import dev.marzahn.gloriana.ui.presets.PresetRoute
import dev.marzahn.gloriana.ui.presets.PresetViewModel
import dev.marzahn.gloriana.ui.regexscripts.DepthBound
import dev.marzahn.gloriana.ui.regexscripts.RegexSetEdit
import dev.marzahn.gloriana.ui.regexscripts.RegexSetExports
import dev.marzahn.gloriana.ui.regexscripts.RegexSetIntent
import dev.marzahn.gloriana.ui.regexscripts.RegexSetPageState
import dev.marzahn.gloriana.ui.regexscripts.RegexSetRoute
import dev.marzahn.gloriana.ui.regexscripts.RegexSetSaveRefusal
import dev.marzahn.gloriana.ui.regexscripts.RegexSetViewModel
import dev.marzahn.gloriana.ui.regexscripts.blankRegexScript
import dev.marzahn.gloriana.ui.settings.shortcuts.ShortcutButtonRoute
import dev.marzahn.gloriana.ui.settings.shortcuts.ShortcutButtonViewModel
import dev.marzahn.gloriana.ui.settings.shortcuts.ShortcutIntent
import dev.marzahn.gloriana.ui.settings.shortcuts.ShortcutPageState
import dev.marzahn.gloriana.ui.settings.shortcuts.ShortcutSessions
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.NoKeychain
import dev.marzahn.gloriana.ui.testing.StubModelServer
import dev.marzahn.gloriana.ui.testing.beforeTheNextState
import dev.marzahn.gloriana.ui.testing.importedCharacter
import dev.marzahn.gloriana.ui.testing.inLibraryWithMainOnItsOwnThread
import dev.marzahn.gloriana.ui.testing.keepShowing
import dev.marzahn.gloriana.ui.testing.whenIt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid

private val twoTags = listOf("Fantasy", "Sea")

private object FullDisk : ExportDestination {
  override fun write(content: (ByteSink) -> Unit): ExportWrite =
    ExportWrite.Failed(ExportProblem(ExportFailure.StorageFull, incompleteFileLeft = false))
}

class ActingRightAfterAnEditTest {
  private val target = SaveTarget(FullDisk, "export.json")

  private suspend fun CoroutineScope.connectionPage(library: LiveLibrary, id: Uuid): ConnectionViewModel {
    val page = library.viewModel<ConnectionViewModel>()
    keepShowing(page.state)
    page.show(ConnectionRoute.Saved(id))
    page.state.whenIt<ConnectionPageState.Shown>()
    return page
  }

  private suspend fun CoroutineScope.regexSetPage(library: LiveLibrary, set: RegexSet): RegexSetViewModel {
    library.koin.get<RegexSetRepository>().save(set)
    val page = library.viewModel<RegexSetViewModel>()
    keepShowing(page.state)
    page.show(RegexSetRoute(set.id))
    page.state.whenIt<RegexSetPageState.Shown>()
    return page
  }

  private suspend fun CoroutineScope.lorebookPage(library: LiveLibrary, lorebook: Lorebook): LorebookViewModel {
    assertIs<LorebookSaveResult.Saved>(library.koin.get<LorebookRepository>().create(lorebook, folderId = null))
    val page = library.viewModel<LorebookViewModel>()
    keepShowing(page.state)
    page.show(LorebookRoute(lorebook.id))
    page.state.whenIt<LorebookPageState.Shown>()
    return page
  }

  private suspend fun CoroutineScope.presetPage(library: LiveLibrary, id: Uuid): PresetViewModel {
    val page = library.viewModel<PresetViewModel>()
    keepShowing(page.state)
    page.show(PresetRoute(id))
    page.state.whenIt<PresetPageState.Shown>()
    return page
  }

  private suspend fun CoroutineScope.characterPage(library: LiveLibrary): CharacterViewModel {
    val page = library.viewModel<CharacterViewModel>()
    keepShowing(page.state)
    page.show(EditedCharacter.Stored(library.importedCharacter("Ada")))
    page.state.whenIt<CharacterPageState.Shown>()
    return page
  }

  private fun starsSet(): RegexSet {
    val script = blankRegexScript(UuidV7IdFactory.newId()).copy(scriptName = "Stars", findRegex = "/a/g")
    return RegexSet(UuidV7IdFactory.newId(), "Status", scripts = listOf(script))
  }

  @Test
  fun twoGreetingsAddedInARowGetDifferentKeys() = inLibraryWithMainOnItsOwnThread { library ->
    val page = characterPage(library)

    val keys = beforeTheNextState { List(2) { assertNotNull(page.addGreeting(GreetingList.Alternate)) } }

    assertNotEquals(keys.first(), keys.last())
    val shown = page.state.whenIt<CharacterPageState.Shown> { it.copy.alternate.isNotEmpty() }
    assertEquals(keys, shown.copy.alternate.map { it.key })
  }

  @Test
  fun startRightAfterAPickStartsWithThatPick() = inLibraryWithMainOnItsOwnThread { library ->
    val character = library.importedCharacter("Ada")
    val wren = library.createdPersona("Wren")
    val sheet = library.viewModel<StartChatViewModel>()
    keepShowing(sheet.state)
    sheet.open(character)
    sheet.state.whenIt<StartChatState.Ready> { it.canStart }
    val outcome = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(HANG_LIMIT) { sheet.outcome.first() } }

    beforeTheNextState {
      sheet.pick(PickerKind.Persona, wren.id)
      sheet.start()
    }

    val started = assertIs<StartOutcome.Started>(outcome.await())
    assertEquals(wren.id, library.koin.get<ChatRepository>().chat(started.chatId).first()?.personaId)
  }

  @Test
  fun testRightAfterAnEditTestsTheFormAsLastEntered() = StubModelServer.start().use { server ->
    inLibraryWithMainOnItsOwnThread { library ->
      val saved = library.created("Work", key = KeyInput.Entered("sk-test"), baseUrl = UNREACHABLE)
      val page = connectionPage(library, saved.id)

      beforeTheNextState {
        page.on(PageIntent.Edit(FormField.BaseUrl) { it.copy(baseUrl = server.baseUrl) })
        page.on(PageIntent.Test)
      }

      assertIs<TestOutcome.Passed>(page.state.whenIt<ConnectionPageState.Shown> { it.test != null }.test)
    }
  }

  @Test
  fun theModelListRightAfterAnEditChecksTheFormAsLastEntered() = inLibraryWithMainOnItsOwnThread { library ->
    val page = connectionPage(library, library.created("Work", baseUrl = UNREACHABLE).id)

    beforeTheNextState {
      page.on(PageIntent.Edit(FormField.BaseUrl) { it.copy(baseUrl = "") })
      page.on(PageIntent.OpenModelList)
    }

    val answered = page.state.whenIt<ConnectionPageState.Shown> {
      it.errors != FormErrors.None || it.activity != PageActivity.Idle
    }
    assertNotEquals(FormErrors.None, answered.errors)
    assertEquals(PageActivity.Idle, answered.activity)
  }

  @Test
  fun anEditRightAfterAnotherIsJudgedAgainstTheLatestForm() = inLibraryWithMainOnItsOwnThread(NoKeychain) { library ->
    library.protectWithPassphrase("correct horse")
    val header = HeaderDraft("X-Token", HeaderValueInput.Entered("token"))
    val saved = library.created("Work", KeyInput.Entered("sk-made-up"), listOf(header))
    library.restart()
    library.needKeys()
    val page = connectionPage(library, saved.id)
    val locked = page.state.whenIt<ConnectionPageState.Shown> { it.secrets is SecretsState.Locked }
    val added = locked.form.newHeader()

    beforeTheNextState {
      page.on(PageIntent.Toggle { added.addedTo(it) })
      page.on(
        PageIntent.Edit(FormField.HeaderValue(added.id)) { form ->
          form.withHeaderChanged(added.id) { it.copy(value = ValueEdit.typing(SecretText("v"))) }
        },
      )
    }

    val shown = page.state.whenIt<ConnectionPageState.Shown> { it.form.headers.size == 2 }
    assertIs<PageActivity.Unlocking>(shown.activity)
  }

  @Test
  fun savingARegexSetRightAfterABadDepthRefusesIt() = inLibraryWithMainOnItsOwnThread { library ->
    val set = starsSet()
    val page = regexSetPage(library, set)
    val script = set.scripts.single()
    beforeTheNextState { page.on(RegexSetIntent.Edit(RegexSetEdit.SetName("Renamed"))) }
    page.state.whenIt<RegexSetPageState.Shown> { it.canSave }

    beforeTheNextState {
      page.on(RegexSetIntent.SetDepthValidity(script.id, DepthBound.Min, valid = false))
      page.on(RegexSetIntent.Save)
    }

    val answered = page.state.whenIt<RegexSetPageState.Shown> {
      it.session.invalidReplacement || it.stored?.name != set.name
    }
    assertEquals(set.name, answered.stored?.name)
    val refusal = withTimeout(HANG_LIMIT) { page.saveRefused.first() }
    assertEquals(RegexSetSaveRefusal.InvalidReplacement(script.id), refusal)
  }

  @Test
  fun twoQuickFoldsBothHold() = inLibraryWithMainOnItsOwnThread { library ->
    val log = contextLog()
    val page = library.kept(ContextLogViewModel({ flowOf(log) }, { flowOf(LogFailureWords.AfterRestart()) }))
    keepShowing(page.state)
    page.show(ContextLogRoute(Uuid.random(), Uuid.random(), LogOpenedFrom.ContextLogs))
    page.state.whenIt<ContextLogPageState.Shown>()

    beforeTheNextState {
      page.on(ContextLogIntent.Fold(0))
      page.on(ContextLogIntent.Fold(1))
    }

    assertEquals(setOf(0, 1), page.state.whenIt<ContextLogPageState.Shown> { it.folded.isNotEmpty() }.folded)
  }

  @Test
  fun aSecondChangeToAReplacementKeepsTheFirst() = inLibraryWithMainOnItsOwnThread { library ->
    val set = starsSet()
    val page = regexSetPage(library, set)
    val id = set.scripts.single().id

    beforeTheNextState {
      page.on(RegexSetIntent.ChangeScript(id) { it.copy(scriptName = "Moons") })
      page.on(RegexSetIntent.ChangeScript(id) { it.copy(findRegex = "/b/g") })
      assertEquals("Moons", page.scriptNow(id)?.scriptName)
    }

    val script = page.state.whenIt<RegexSetPageState.Shown> { it.hasChanges }.draft.scripts.single()
    assertEquals("Moons" to "/b/g", script.scriptName to script.findRegex)
  }

  @Test
  fun aSecondChangeToALorebookEntryKeepsTheFirst() = inLibraryWithMainOnItsOwnThread { library ->
    val entry = LorebookEntry(Uuid.random(), LorebookEntryFields())
    val page = lorebookPage(library, Lorebook(Uuid.random(), "Old Harbor", global = false, entries = listOf(entry)))

    beforeTheNextState {
      page.on(LorebookIntent.ChangeEntry(entry.id) { copy(comment = "Lighthouse") })
      page.on(LorebookIntent.ChangeEntry(entry.id) { copy(content = "Ada keeps it.") })
    }

    val fields = page.state.whenIt<LorebookPageState.Shown> { it.hasChanges }.draft.entries.single().fields
    assertEquals("Lighthouse" to "Ada keeps it.", fields.comment to fields.content)
  }

  @Test
  fun twoKeysTypedInARowBothHold() = inLibraryWithMainOnItsOwnThread { library ->
    val entry = LorebookEntry(Uuid.random(), LorebookEntryFields())
    val page = lorebookPage(library, Lorebook(Uuid.random(), "Old Harbor", global = false, entries = listOf(entry)))
    val typing = ChipTyping()
    val changeKeys = { change: ListChange<String> ->
      page.on(LorebookIntent.ChangeEntry(entry.id) { copy(keys = change(keys)) })
    }

    beforeTheNextState {
      typing.type("lamp,", changeKeys)
      typing.type("fog,", changeKeys)
    }

    val fields = page.state.whenIt<LorebookPageState.Shown> { it.hasChanges }.draft.entries.single().fields
    assertEquals(listOf("lamp", "fog"), fields.keys)
  }

  @Test
  fun twoTagsAddedToALorebookInARowBothHold() = inLibraryWithMainOnItsOwnThread { library ->
    val page = lorebookPage(library, Lorebook(Uuid.random(), "Old Harbor", global = false, entries = emptyList()))

    beforeTheNextState { twoTags.forEach { tag -> page.on(LorebookIntent.ChangeTags { it + tag }) } }

    assertEquals(twoTags, page.state.whenIt<LorebookPageState.Shown> { it.hasChanges }.tags)
  }

  @Test
  fun twoTagsAddedToAPersonaInARowBothHold() = inLibraryWithMainOnItsOwnThread { library ->
    val page = library.viewModel<PersonaViewModel>()
    keepShowing(page.state)
    page.show(PersonaRoute.Saved(library.createdPersona("Wren").id))
    page.state.whenIt<PersonaPageState.Shown>()

    beforeTheNextState { twoTags.forEach { tag -> page.on(PersonaIntent.ChangeTags { it + tag }) } }

    assertEquals(twoTags, page.state.whenIt<PersonaPageState.Shown> { it.session.hasChanges }.copy.tags)
  }

  @Test
  fun twoTagsAddedToAPresetInARowBothHold() = inLibraryWithMainOnItsOwnThread { library ->
    val page = presetPage(library, library.createdPreset("Vivid").id)

    beforeTheNextState { twoTags.forEach { tag -> page.on(PresetIntent.ChangeTags { it + tag }) } }

    assertEquals(twoTags, page.state.whenIt<PresetPageState.Shown> { it.session.hasChanges }.unsaved.draft.tags)
  }

  @Test
  fun twoTagsAddedToACharacterInARowBothHold() = inLibraryWithMainOnItsOwnThread { library ->
    val page = characterPage(library)

    beforeTheNextState { twoTags.forEach { tag -> page.on(CharacterIntent.ChangeTags { it + tag }) } }

    val shown = page.state.whenIt<CharacterPageState.Shown> { it.hasChanges }
    assertEquals(twoTags, parseTagsText(shown.copy.tagsText))
  }

  @Test
  fun aLetterTypedAndDeletedInARowLeavesTheShortcutAsItWas() = inLibraryWithMainOnItsOwnThread { library ->
    val page = library.viewModel<ShortcutButtonViewModel>()
    val sessions = library.koin.get<ShortcutSessions>()
    val route = ShortcutButtonRoute.New(Opening.fresh(UuidV7IdFactory))
    keepShowing(page.state)
    page.show(route)
    page.state.whenIt<ShortcutPageState.Shown>()

    beforeTheNextState {
      page.on(ShortcutIntent.TypeText("(", caretOffset = null))
      page.on(ShortcutIntent.TypeText("", caretOffset = null))
    }

    assertEquals("", sessions.current(route).currentFields(stored = null).text)
    assertFalse(sessions.current(route).hasChanges)
  }

  @Test
  fun aRegexSetIsNotExportedRightAfterAnEdit() = inLibraryWithMainOnItsOwnThread { library ->
    val set = starsSet()
    val page = regexSetPage(library, set)

    beforeTheNextState {
      page.on(RegexSetIntent.Edit(RegexSetEdit.SetName("Renamed")))
      page.on(RegexSetIntent.ExportSet(target))
    }

    assertNull(library.koin.get<RegexSetExports>().runs.all.value[set.id])
  }

  @Test
  fun aLorebookIsNotExportedRightAfterAnEdit() = inLibraryWithMainOnItsOwnThread { library ->
    val lorebook = Lorebook(Uuid.random(), "Old Harbor", global = false, entries = emptyList())
    val page = lorebookPage(library, lorebook)

    beforeTheNextState {
      page.on(LorebookIntent.Edit(LorebookEdit.SetName("Renamed")))
      page.on(LorebookIntent.Export(target))
    }

    assertNull(library.koin.get<LorebookExports>().runs.all.value[lorebook.id])
  }

  @Test
  fun aPresetIsNotExportedRightAfterAnEdit() = inLibraryWithMainOnItsOwnThread { library ->
    val preset = library.createdPreset("Vivid")
    val page = presetPage(library, preset.id)

    beforeTheNextState {
      page.on(PresetIntent.SetName("Renamed"))
      page.on(PresetIntent.Export(target))
    }

    assertNull(library.koin.get<PresetExports>().runs.all.value[preset.id])
  }
}
