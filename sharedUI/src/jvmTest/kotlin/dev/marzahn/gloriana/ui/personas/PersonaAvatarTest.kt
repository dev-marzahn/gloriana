package dev.marzahn.gloriana.ui.personas

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.assets.AssetHash
import dev.marzahn.gloriana.logic.assets.AvatarPick
import dev.marzahn.gloriana.logic.assets.StorageFullException
import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.personas.PersonaFields
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.components.HasAvatarImage
import dev.marzahn.gloriana.ui.files.FilePicker
import dev.marzahn.gloriana.ui.files.FilePickerFactory
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.avatar_cant_open
import dev.marzahn.gloriana.ui.resources.avatar_full_screen
import dev.marzahn.gloriana.ui.resources.avatar_not_image
import dev.marzahn.gloriana.ui.resources.avatar_storage
import dev.marzahn.gloriana.ui.resources.choose_image
import dev.marzahn.gloriana.ui.resources.close
import dev.marzahn.gloriana.ui.resources.create_persona
import dev.marzahn.gloriana.ui.resources.destination_library
import dev.marzahn.gloriana.ui.resources.discard_persona_title
import dev.marzahn.gloriana.ui.resources.library_kind_personas
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.resources.not_saved_yet
import dev.marzahn.gloriana.ui.resources.persona_avatar_hint
import dev.marzahn.gloriana.ui.resources.remove_avatar
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.resources.snack_saved
import dev.marzahn.gloriana.ui.testing.BackInput
import dev.marzahn.gloriana.ui.testing.InstallBackInput
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.inDetailHeader
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import java.awt.Color
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val WAIT_MILLIS = 10_000L
private val EXPANDED_WIDTH = 1200.dp
private val COMPACT_WIDTH = 400.dp
private val WINDOW_HEIGHT = 900.dp

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class PersonaAvatarTest {
  private val backInput = BackInput()
  private val files = TempAvatarFiles()

  @AfterTest
  fun cleanUp() = files.close()

  private fun png(name: String, color: Color): PickedFile = files.png(name, color)

  private fun textFile(name: String): PickedFile =
    DesktopPickedFile(files.folder.resolve(name).also { it.writeText("Not an image.") })

  private fun unopenable(name: String) = object : PickedFile {
    override val name = name

    override fun open(): OpenedFile = OpenedFile.Unavailable
  }

  private fun storageFull(name: String) = object : PickedFile {
    override val name = name

    override fun open(): OpenedFile = throw StorageFullException(RuntimeException("No space left on device"))
  }

  private suspend fun ComposeUiTest.openPersonas(library: LiveLibrary, width: Dp = EXPANDED_WIDTH) {
    setContent {
      InstallBackInput(backInput)
      library.Show { Box(Modifier.size(width, WINDOW_HEIGHT)) { App() } }
    }
    val destination = getString(Res.string.destination_library)
    tap((hasText(destination) or hasContentDescription(destination)) and hasClickAction())
    tap(hasText(getString(Res.string.library_kind_personas)) and hasClickAction())
    waitFor(hasText(library.defaultPersona().fields.name))
    waitForIdle()
  }

  private suspend fun ComposeUiTest.openPersona(library: LiveLibrary, name: String, width: Dp = EXPANDED_WIDTH) {
    openPersonas(library, width)
    tap(hasText(name) and hasClickAction())
    waitFor(hasContentDescription(getString(Res.string.more_for, name)).inDetailHeader())
  }

  private suspend fun ComposeUiTest.tap(text: StringResource) = tap(hasText(getString(text)) and hasClickAction())

  private fun ComposeUiTest.tap(matcher: SemanticsMatcher) {
    waitFor(matcher)
    onAllNodes(matcher).onFirst().performClick()
  }

  private suspend fun ComposeUiTest.tapOnPage(text: StringResource) =
    tapOnPage(hasText(getString(text)) and hasClickAction())

  private fun ComposeUiTest.tapOnPage(matcher: SemanticsMatcher) {
    waitFor(matcher)
    onAllNodes(matcher).onFirst().performScrollTo().performClick()
  }

  private fun ComposeUiTest.tapInHeader(pageName: String, matcher: SemanticsMatcher) {
    onAllNodes(hasText(pageName).inDetailHeader()).onFirst().performScrollTo()
    onNode(matcher).performClick()
  }

  private fun hasClickLabel(label: String) = SemanticsMatcher("onClickLabel == $label") { node ->
    node.config.getOrNull(SemanticsActions.OnClick)?.label == label
  }

  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.waitForNone(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }
  }

  @Test
  fun pickingReplacingRemovingAndSavingAvatarOnThePersonaPage() = runComposeUiTest {
    LiveLibrary.use { library ->
      val firstImage = png("first.png", Color.RED)
      val secondImage = png("second.png", Color.BLUE)
      var nextFile: PickedFile = firstImage
      library.koin.declare<FilePickerFactory>(
        FilePickerFactory { _, onPick -> FilePicker { onPick(listOf(nextFile)) } },
      )
      val wren = library.createdPersona("Wren")
      openPersona(library, "Wren")

      val remove = hasContentDescription(getString(Res.string.remove_avatar)) and hasClickAction()
      val fullScreen = hasClickLabel(getString(Res.string.avatar_full_screen, "Wren"))
      val headerInitial = hasText("W").inDetailHeader()
      waitFor(hasText(getString(Res.string.persona_avatar_hint)))
      waitFor(headerInitial)
      assertTrue(onAllNodes(remove).fetchSemanticsNodes().isEmpty())
      assertTrue(onAllNodes(fullScreen).fetchSemanticsNodes().isEmpty())
      onAllNodes(hasText(getString(Res.string.save)) and hasClickAction()).onFirst().assertIsNotEnabled()

      tapOnPage(Res.string.choose_image)
      waitFor(remove)
      waitFor(fullScreen)
      waitForNone(headerInitial)
      onAllNodes(hasText(getString(Res.string.save)) and hasClickAction()).onFirst().assertIsEnabled()

      val firstDraftHash = assertNotNull(
        library.koin.get<PersonaSessions>().current(EditedPersona.Stored(wren.id)).unsaved?.draft?.fields?.avatar,
      )

      nextFile = secondImage
      tapOnPage(Res.string.choose_image)
      waitUntil(timeoutMillis = WAIT_MILLIS) {
        val current = library.koin.get<PersonaSessions>()
          .current(EditedPersona.Stored(wren.id)).unsaved?.draft?.fields?.avatar
        current != null && current != firstDraftHash
      }
      val secondDraftHash = assertNotNull(
        library.koin.get<PersonaSessions>().current(EditedPersona.Stored(wren.id)).unsaved?.draft?.fields?.avatar,
      )
      assertNotEquals(firstDraftHash, secondDraftHash)

      tap(Res.string.save)
      waitFor(hasText(getString(Res.string.snack_saved, "Wren")))
      waitFor(hasText(getString(Res.string.save)) and hasClickAction() and isNotEnabled())
      assertEquals(secondDraftHash, library.personas().single { it.id == wren.id }.fields.avatar)

      tapInHeader("Wren", fullScreen)
      val closeViewer = hasContentDescription(getString(Res.string.close)) and hasClickAction()
      waitFor(closeViewer)
      onNode(closeViewer).performClick()
      waitForNone(closeViewer)
      waitForNone(hasText(getString(Res.string.snack_saved, "Wren")))

      tapOnPage(remove)
      waitForNone(remove)
      waitForNone(fullScreen)
      waitFor(headerInitial)
      onAllNodes(hasText(getString(Res.string.save)) and hasClickAction()).onFirst().assertIsEnabled()

      tap(Res.string.save)
      waitFor(hasText(getString(Res.string.snack_saved, "Wren")))
      waitFor(hasText(getString(Res.string.save)) and hasClickAction() and isNotEnabled())
      assertNull(library.personas().single { it.id == wren.id }.fields.avatar)
    }
  }

  @Test
  fun thePersonaListRowShowsTheAvatarWhenSetAndThePlaceholderWhenNone() = runComposeUiTest {
    LiveLibrary.use { library ->
      val picked = assertIs<AvatarPick.Picked>(
        runBlocking { library.personaRepository.pickAvatar(png("wren.png", Color.GREEN)) },
      ).avatar
      runBlocking {
        library.personaRepository.create(
          UuidV7IdFactory.newId(),
          PersonaFields(name = "Wren", avatar = picked),
          folderId = null,
        )
        library.personaRepository.create(UuidV7IdFactory.newId(), PersonaFields(name = "Alba"), folderId = null)
        library.personaRepository.create(
          UuidV7IdFactory.newId(),
          PersonaFields(name = "Zara", avatar = AssetHash("0".repeat(64))),
          folderId = null,
        )
      }
      openPersonas(library)

      waitFor(hasText("Wren"))
      waitFor(hasText("Alba"))
      waitFor(hasText("Zara"))
      waitFor(SemanticsMatcher.keyIsDefined(HasAvatarImage))
      waitFor(hasText("A"))
      waitFor(hasText("Z"))
      waitForNone(hasText("W"))
    }
  }

  @Test
  fun unreadableImageCantBeOpenedAndStorageFullShowTheSpecsCopy() = runComposeUiTest {
    LiveLibrary.use { library ->
      var nextFile: PickedFile = textFile("notes.txt")
      library.koin.declare<FilePickerFactory>(
        FilePickerFactory { _, onPick -> FilePicker { onPick(listOf(nextFile)) } },
      )
      library.createdPersona("Wren")
      openPersona(library, "Wren")
      val remove = hasContentDescription(getString(Res.string.remove_avatar)) and hasClickAction()

      tapOnPage(Res.string.choose_image)
      val notAnImage = hasText(getString(Res.string.avatar_not_image, "notes.txt"))
      waitFor(notAnImage)
      assertTrue(onAllNodes(remove).fetchSemanticsNodes().isEmpty())

      nextFile = unopenable("gone.png")
      tapOnPage(Res.string.choose_image)
      val cantOpen = hasText(getString(Res.string.avatar_cant_open, "gone.png"))
      waitFor(cantOpen)
      waitForNone(notAnImage)

      nextFile = storageFull("huge.png")
      tapOnPage(Res.string.choose_image)
      val storage = hasText(getString(Res.string.avatar_storage, "huge.png"))
      waitFor(storage)
      waitForNone(cantOpen)

      nextFile = png("wren.png", Color.RED)
      tapOnPage(Res.string.choose_image)
      waitFor(remove)
      waitForNone(storage)

      nextFile = textFile("notes.txt")
      tapOnPage(Res.string.choose_image)
      waitFor(notAnImage)
      tapOnPage(remove)
      waitForNone(remove)
      waitFor(notAnImage)
    }
  }

  @Test
  fun pickThenRemoveOnANewPersonaLeavesWithoutAsking() = runComposeUiTest {
    LiveLibrary.use { library ->
      val image = png("new.png", Color.BLUE)
      library.koin.declare<FilePickerFactory>(
        FilePickerFactory { _, onPick -> FilePicker { onPick(listOf(image)) } },
      )
      openPersonas(library, COMPACT_WIDTH)
      tap(Res.string.create_persona)
      waitFor(hasText(getString(Res.string.not_saved_yet)))

      val remove = hasContentDescription(getString(Res.string.remove_avatar)) and hasClickAction()
      tapOnPage(Res.string.choose_image)
      waitFor(remove)
      tapOnPage(remove)
      waitForNone(remove)

      runOnIdle { backInput.back() }
      waitForNone(hasText(getString(Res.string.not_saved_yet)))
      assertTrue(onAllNodes(hasText(getString(Res.string.discard_persona_title))).fetchSemanticsNodes().isEmpty())
    }
  }

  @Test
  fun chooseAnImageAndRemoveStayOnOneRowAtCompactWidth() = runComposeUiTest {
    LiveLibrary.use { library ->
      val image = png("compact.png", Color.RED)
      library.koin.declare<FilePickerFactory>(
        FilePickerFactory { _, onPick -> FilePicker { onPick(listOf(image)) } },
      )
      library.createdPersona("Wren")
      openPersona(library, "Wren", width = 360.dp)

      val choose = hasText(getString(Res.string.choose_image)) and hasClickAction()
      val remove = hasContentDescription(getString(Res.string.remove_avatar)) and hasClickAction()
      tapOnPage(choose)
      waitFor(remove)

      val chooseBounds = onAllNodes(choose).onFirst().getBoundsInRoot()
      val removeBounds = onAllNodes(remove).onFirst().getBoundsInRoot()
      assertTrue(chooseBounds.top < removeBounds.bottom && removeBounds.top < chooseBounds.bottom)
      assertTrue(removeBounds.left >= chooseBounds.right)
    }
  }
}
