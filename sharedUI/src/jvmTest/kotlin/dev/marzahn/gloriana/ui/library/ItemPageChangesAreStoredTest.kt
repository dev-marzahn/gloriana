package dev.marzahn.gloriana.ui.library

import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.favourites.FavouriteKind
import dev.marzahn.gloriana.logic.favourites.FavouriteRepository
import dev.marzahn.gloriana.logic.folders.FolderCreateResult
import dev.marzahn.gloriana.logic.folders.FolderRepository
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.lorebook.LorebookSaveResult
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.logic.testing.HANG_LIMIT
import dev.marzahn.gloriana.ui.characters.CharacterEdit
import dev.marzahn.gloriana.ui.characters.CharacterIntent
import dev.marzahn.gloriana.ui.characters.CharacterPageState
import dev.marzahn.gloriana.ui.characters.CharacterText
import dev.marzahn.gloriana.ui.characters.CharacterViewModel
import dev.marzahn.gloriana.ui.characters.EditedCharacter
import dev.marzahn.gloriana.ui.folders.ItemFolderMover
import dev.marzahn.gloriana.ui.lorebooks.LorebookEdit
import dev.marzahn.gloriana.ui.lorebooks.LorebookIntent
import dev.marzahn.gloriana.ui.lorebooks.LorebookPageState
import dev.marzahn.gloriana.ui.lorebooks.LorebookRoute
import dev.marzahn.gloriana.ui.lorebooks.LorebookViewModel
import dev.marzahn.gloriana.ui.navigation.LibraryPageFrom
import dev.marzahn.gloriana.ui.personas.PersonaIntent
import dev.marzahn.gloriana.ui.personas.PersonaPageState
import dev.marzahn.gloriana.ui.personas.PersonaRoute
import dev.marzahn.gloriana.ui.personas.PersonaViewModel
import dev.marzahn.gloriana.ui.presets.PresetIntent
import dev.marzahn.gloriana.ui.presets.PresetPageState
import dev.marzahn.gloriana.ui.presets.PresetRoute
import dev.marzahn.gloriana.ui.presets.PresetViewModel
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.beforeTheNextState
import dev.marzahn.gloriana.ui.testing.importedCharacter
import dev.marzahn.gloriana.ui.testing.inLibraryWithMainOnItsOwnThread
import dev.marzahn.gloriana.ui.testing.keepShowing
import dev.marzahn.gloriana.ui.testing.whenIt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.uuid.Uuid

private const val NEW_NAME = "Wren"
private const val TAG = "Sea"

class ItemPageChangesAreStoredTest {
  @Test
  fun aCharactersChangesAreStored() = inLibraryWithMainOnItsOwnThread { library ->
    val id = library.importedCharacter("Ada")
    val page = library.viewModel<CharacterViewModel>()
    keepShowing(page.state)
    page.show(EditedCharacter.Stored(id))
    page.state.whenIt<CharacterPageState.Shown>()

    beforeTheNextState {
      page.on(CharacterEdit.SetText(CharacterText.Name, NEW_NAME))
      page.on(CharacterIntent.ChangeTags { it + TAG })
      page.on(CharacterIntent.Save(LibraryPageFrom.Library))
      page.on(CharacterIntent.ToggleFavourite)
    }

    library.koin.get<CharacterRepository>().storedCharacter(id)
      .map { (it as? StoredCharacter.Readable)?.character?.fields?.name }.becomes(NEW_NAME)
    library.findsTagAndNewFolder(LibraryItemKind.Character, id, page.folders)
    library.findsFavourite(FavouriteKind.Character, id)
  }

  @Test
  fun aLorebooksChangesAreStored() = inLibraryWithMainOnItsOwnThread { library ->
    val repository = library.koin.get<LorebookRepository>()
    val lorebook = Lorebook(Uuid.random(), "Old Harbor", global = false, entries = emptyList())
    assertIs<LorebookSaveResult.Saved>(repository.create(lorebook, folderId = null))
    val page = library.viewModel<LorebookViewModel>()
    keepShowing(page.state)
    page.show(LorebookRoute(lorebook.id))
    page.state.whenIt<LorebookPageState.Shown>()

    beforeTheNextState {
      page.on(LorebookIntent.Edit(LorebookEdit.SetName(NEW_NAME)))
      page.on(LorebookIntent.ChangeTags { it + TAG })
      page.on(LorebookIntent.Save)
      page.on(LorebookIntent.ToggleFavourite)
    }

    repository.lorebook(lorebook.id).map { it?.name }.becomes(NEW_NAME)
    library.findsTagAndNewFolder(LibraryItemKind.Lorebook, lorebook.id, page.folders)
    library.findsFavourite(FavouriteKind.Lorebook, lorebook.id)
  }

  @Test
  fun aPersonasChangesAreStored() = inLibraryWithMainOnItsOwnThread { library ->
    val id = library.createdPersona("Bea").id
    val page = library.viewModel<PersonaViewModel>()
    keepShowing(page.state)
    page.show(PersonaRoute.Saved(id))
    page.state.whenIt<PersonaPageState.Shown>()

    beforeTheNextState {
      page.on(PersonaIntent.SetName(NEW_NAME))
      page.on(PersonaIntent.ChangeTags { it + TAG })
      page.on(PersonaIntent.Save)
      page.on(PersonaIntent.ToggleFavourite)
    }

    library.personaRepository.persona(id).map { it?.fields?.name }.becomes(NEW_NAME)
    library.findsTagAndNewFolder(LibraryItemKind.Persona, id, page.folders)
    library.findsFavourite(FavouriteKind.Persona, id)
  }

  @Test
  fun aPresetsChangesAreStored() = inLibraryWithMainOnItsOwnThread { library ->
    val id = library.createdPreset("Vivid").id
    val page = library.viewModel<PresetViewModel>()
    keepShowing(page.state)
    page.show(PresetRoute(id))
    page.state.whenIt<PresetPageState.Shown>()

    beforeTheNextState {
      page.on(PresetIntent.SetName(NEW_NAME))
      page.on(PresetIntent.ChangeTags { it + TAG })
      page.on(PresetIntent.Save)
    }

    library.koin.get<PresetRepository>().presets()
      .map { presets -> presets.single { it.id == id }.name }.becomes(NEW_NAME)
    library.findsTagAndNewFolder(LibraryItemKind.Preset, id, page.folders)
  }

  private suspend fun LiveLibrary.findsTagAndNewFolder(kind: LibraryItemKind, id: Uuid, mover: ItemFolderMover) {
    koin.get<TagRepository>().tagsOf(kind, id).map { tags -> tags.map { it.name } }.becomes(listOf(TAG))
    val folders = koin.get<FolderRepository>()
    val tides = assertIs<FolderCreateResult.Created>(folders.create(kind, "Tides")).folder
    beforeTheNextState { mover.moveItem(id, NEW_NAME, tides) }
    folders.folderOf(kind, id).becomes(tides.id)
  }

  private suspend fun LiveLibrary.findsFavourite(kind: FavouriteKind, id: Uuid) =
    koin.get<FavouriteRepository>().isFavourite(kind, id).becomes(true)

  private suspend fun <T> Flow<T>.becomes(expected: T) {
    withTimeout(HANG_LIMIT) { first { it == expected } }
  }
}
