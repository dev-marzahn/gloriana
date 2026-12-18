package dev.marzahn.gloriana.ui.characters

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.room.execSQL
import androidx.room.useWriterConnection
import dev.marzahn.gloriana.logic.characters.CharacterDeletes
import dev.marzahn.gloriana.logic.characters.ChatsOfDeletedCharacter
import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.lorebook.CharacterLorebooks
import dev.marzahn.gloriana.logic.files.OpenedFile
import dev.marzahn.gloriana.logic.files.PickedFile
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.avatar_cant_open
import dev.marzahn.gloriana.ui.resources.avatar_not_image
import dev.marzahn.gloriana.ui.resources.character_no_name
import dev.marzahn.gloriana.ui.resources.depth_invalid
import dev.marzahn.gloriana.ui.resources.field_alternate_greeting
import dev.marzahn.gloriana.ui.resources.field_tags_unreadable
import dev.marzahn.gloriana.ui.resources.not_saved_gone
import dev.marzahn.gloriana.ui.resources.remove_avatar
import dev.marzahn.gloriana.ui.resources.reorder_move_row
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.importedCharacter
import dev.marzahn.gloriana.ui.testing.joinChildren
import dev.marzahn.gloriana.ui.testing.withIsolatedScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.jetbrains.compose.resources.getString
import java.awt.image.BufferedImage
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val SHOWN_DEPTH = "4"

@OptIn(ExperimentalTestApi::class)
class CharacterPageRefusalsTest {
  private val folder = Files.createTempDirectory("picked")

  private fun image(name: String): PickedFile = DesktopPickedFile(
    folder.resolve(name).also { ImageIO.write(BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", it.toFile()) },
  )

  private fun text(name: String): PickedFile = DesktopPickedFile(folder.resolve(name).also { it.writeText("Hello.") })

  private fun unopenable(name: String) = object : PickedFile {
    override val name = name

    override fun open(): OpenedFile = OpenedFile.Unavailable
  }

  private suspend fun LiveLibrary.pickAvatar(id: Uuid, file: PickedFile) =
    koin.get<CharacterEditing>()
      .pickAvatar(EditedCharacter.Stored(id), copyOf(stored(id), CharacterLorebooks.None), file)

  private suspend fun LiveLibrary.makeTagsUnreadable(id: Uuid) =
    koin.get<GlorianaDatabase>().useWriterConnection {
      it.execSQL("UPDATE characters SET keptFields = 'not json' WHERE id = X'${id.toHexString()}'")
    }

  @HeavyUi
  @Test
  fun saveWithNoNameSaysSoFocusesTheNameWritesNothingAndTypingClearsIt() = runComposeUiTest {
    LiveLibrary.use { library ->
      val ada = library.importedCharacter("Ada")
      openCharacter(library, "Ada")
      type(nameField("Ada"), " ")
      tapOnPage(saveButton() and isEnabled())

      val noName = hasText(getString(Res.string.character_no_name))
      waitFor(noName)
      waitFor(isFocused() and nameField(" "))
      waitUntil { onNode(noName).isDisplayed() && onNode(nameField(" ")).isDisplayed() }
      assertEquals("Ada", library.stored(ada).fields.name)

      type(nameField(" "), "Ada")
      waitForNo(noName)
    }
  }

  @HeavyUi
  @Test
  fun saveWithABadDepthSaysSoFocusesTheDepthWritesNothingAndTypingClearsIt() = runComposeUiTest {
    LiveLibrary.use { library ->
      val ada = library.importedCharacter("Ada")
      val note = library.stored(ada).fields.characterNote
      openCharacter(library, "Ada")
      type(nameField(SHOWN_DEPTH), "-1")
      tapOnPage(saveButton() and isEnabled())

      val badDepth = hasText(getString(Res.string.depth_invalid))
      waitFor(badDepth)
      waitFor(isFocused() and nameField("-1"))
      waitUntil { onNode(badDepth).isDisplayed() && onNode(nameField("-1")).isDisplayed() }
      assertEquals(note, library.stored(ada).fields.characterNote)

      type(nameField("-1"), "2")
      waitForNo(badDepth)
    }
  }

  @HeavyUi
  @Test
  fun aPickThatFailsSaysWhyAGoodPickClearsItAndRemoveKeepsIt() = runComposeUiTest {
    LiveLibrary.use { library ->
      val ada = library.importedCharacter("Ada")
      openCharacter(library, "Ada")
      val remove = hasContentDescription(getString(Res.string.remove_avatar)) and hasClickAction()

      library.pickAvatar(ada, unopenable("gone.png"))
      val cantOpen = hasText(getString(Res.string.avatar_cant_open, "gone.png"))
      waitFor(cantOpen)
      library.pickAvatar(ada, image("ada.png"))
      waitFor(remove)
      waitForNo(cantOpen)

      library.pickAvatar(ada, text("notes.txt"))
      val notAnImage = hasText(getString(Res.string.avatar_not_image, "notes.txt"))
      waitFor(notAnImage)
      tapOnPage(remove)
      waitForNo(remove)
      waitFor(notAnImage)
    }
  }

  @HeavyUi
  @Test
  fun aPartialPageSaysTheTagsCantBeReadKeepsSaveOffAndRetryKeepsWhatWasTyped() = runComposeUiTest {
    LiveLibrary.use { library ->
      val ada = library.importedCharacter("Ada")
      library.makeTagsUnreadable(ada)
      openCharacter(library, "Ada")
      waitFor(hasText(getString(Res.string.field_tags_unreadable), substring = true))

      type(nameField("Ada"), "Ada Lovelace")
      waitFor(saveButton() and isNotEnabled())
      tapOnPage(hasText(getString(Res.string.retry)) and hasClickAction())

      waitFor(nameField("Ada Lovelace"))
      waitFor(saveButton() and isNotEnabled())
    }
  }

  @HeavyUi
  @Test
  fun savingACharacterDeletedElsewhereSaysItIsGoneAndKeepsWhatWasTyped() = runComposeUiTest {
    LiveLibrary.use { library ->
      val ada = library.importedCharacter("Ada")
      openCharacter(library, "Ada")
      type(nameField("Ada"), "Ada Lovelace")
      library.koin.get<CharacterDeletes>().delete(ada, ChatsOfDeletedCharacter.Keep)
      tapOnPage(saveButton() and isEnabled())

      waitFor(hasText(getString(Res.string.not_saved_gone, "Ada Lovelace"), substring = true))
      waitFor(nameField("Ada Lovelace"))
    }
  }

  @HeavyUi
  @Test
  fun aGreetingLiftsStepsUpAndDropsFromTheKeyboard() = runComposeUiTest {
    LiveLibrary.use { library ->
      val ada = library.importedCharacter("Ada", alternateGreetings = listOf("Ahoy", "Hello"))
      openCharacter(library, "Ada")
      val second = getString(Res.string.field_alternate_greeting, 2)
      val handle = onNode(hasContentDescription(getString(Res.string.reorder_move_row, second)))
      handle.performScrollTo().requestFocus()
      handle.performKeyInput {
        pressKey(Key.Spacebar)
        pressKey(Key.DirectionUp)
        pressKey(Key.Spacebar)
      }
      tapOnPage(saveButton() and isEnabled())

      waitFor(saveButton() and isNotEnabled())
      assertEquals(listOf("Hello", "Ahoy"), library.stored(ada).fields.alternateGreetings)
    }
  }

  @Test
  fun aLateAvatarPickAfterClosingDoesNotRecreateASession() = LiveLibrary.use { library ->
    val real = image("late.png")
    val opened = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    val finished = CompletableDeferred<Unit>()
    val slow = object : PickedFile {
      override val name = real.name

      override fun open(): OpenedFile {
        opened.complete(Unit)
        runBlocking { release.await() }
        return real.open().also { finished.complete(Unit) }
      }
    }
    val sessions = library.koin.get<CharacterSessions>()
    val edited = withIsolatedScope { pickScope ->
      val ada = library.importedCharacter("Ada")
      val key = EditedCharacter.Stored(ada)
      val editing = CharacterEditing(library.koin.get(), sessions, pickScope, library.koin.get())
      editing.pickAvatar(key, copyOf(library.stored(ada), CharacterLorebooks.None), slow)
      withTimeout(10_000L) { opened.await() }
      sessions.closed(key)
      release.complete(Unit)
      withTimeout(10_000L) { finished.await() }
      pickScope.joinChildren()
      key
    }

    assertTrue(sessions.current(edited).holdsNothing)
    assertNull(sessions.current(edited).unsaved)
  }
}
