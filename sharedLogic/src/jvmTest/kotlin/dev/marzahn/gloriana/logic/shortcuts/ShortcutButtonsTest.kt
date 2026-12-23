package dev.marzahn.gloriana.logic.shortcuts

import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.settings.storage.LibrarySettingEntity
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.MoveResult
import dev.marzahn.gloriana.logic.storage.Place
import dev.marzahn.gloriana.logic.storage.TestClock
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.testing.guardedGlorianaDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

private val sceneBreak = ShortcutFields("Scene break", listOf("", "* * *", "").joinToString("\n\n"))
private val ooc = ShortcutFields("OOC", "(OOC: ")
private val slower = ShortcutFields("Slower", "Take it slower. ")

private class ShortcutLibrary(directory: Path) : AutoCloseable {
  val database: GlorianaDatabase = guardedGlorianaDatabase(directory)
  val buttons = ShortcutButtons(LibrarySettings(database, UpdatedAtClock(TestClock(epochMillis = 1_000))))

  suspend fun created(vararg fields: ShortcutFields): List<Uuid> = fields.map { field ->
    val id = UuidV7IdFactory.newId()
    assertEquals(ShortcutSaveResult.Saved(id), buttons.create(id, field))
    id
  }

  suspend fun labels(): List<String> = buttons.buttons.first().map { it.fields.label }

  override fun close() = database.close()
}

class ShortcutButtonsTest {
  @TempDir
  lateinit var directory: Path

  private fun library() = ShortcutLibrary(directory)

  @Test
  fun noButtonsShip() = runTest {
    library().use { assertEquals(emptyList(), it.buttons.buttons.first()) }
  }

  @Test
  fun createdButtonsKeepTheirTextAsWrittenAndJoinTheEnd() = runTest {
    library().use { library ->
      val (first) = library.created(sceneBreak, ooc)

      assertEquals(listOf("Scene break", "OOC"), library.labels())
      assertEquals(sceneBreak, library.buttons.button(first).first()?.fields)
    }
  }

  @Test
  fun buttonsEditsMovesAndDeletesSurviveARestart() = runTest {
    val (kept, edited) = library().use { library ->
      val (first, second, third) = library.created(sceneBreak, ooc, slower)
      library.buttons.update(second, ooc.copy(label = "Out of character"))
      assertEquals(MoveResult.Moved, library.buttons.move(third, Place.Before(first)))
      assertEquals(ShortcutDeleteResult.Deleted, library.buttons.delete(first))
      third to second
    }

    library().use { reopened ->
      assertEquals(listOf("Slower", "Out of character"), reopened.labels())
      assertEquals(listOf(kept, edited), reopened.buttons.idsInListOrder())
    }
  }

  @Test
  fun aMoveToTheEndPutsTheButtonLast() = runTest {
    library().use { library ->
      val (first) = library.created(sceneBreak, ooc, slower)

      assertEquals(MoveResult.Moved, library.buttons.move(first, Place.Last))

      assertEquals(listOf("OOC", "Slower", "Scene break"), library.labels())
    }
  }

  @Test
  fun aSaveIsRefusedForAnEmptyLabelALongLabelOrEmptyText() = runTest {
    library().use { library ->
      val id = UuidV7IdFactory.newId()
      val longLabel = "x".repeat(SHORTCUT_LABEL_MAX_CHARACTERS + 1)

      assertEquals(
        ShortcutSaveResult.Refused(setOf(ShortcutRefusal.EmptyLabel, ShortcutRefusal.EmptyText)),
        library.buttons.create(id, ShortcutFields("   ", "")),
      )
      assertEquals(
        ShortcutSaveResult.Refused(setOf(ShortcutRefusal.LongLabel)),
        library.buttons.create(id, ShortcutFields(longLabel, "text")),
      )
      assertEquals(emptyList(), library.labels())
    }
  }

  @Test
  fun aLabelIsTrimmedAndCountedInCharactersNotCodeUnits() = runTest {
    library().use { library ->
      val (id) = library.created(ShortcutFields("  ${"🌙".repeat(SHORTCUT_LABEL_MAX_CHARACTERS)}  ", "moon"))

      assertEquals("🌙".repeat(SHORTCUT_LABEL_MAX_CHARACTERS), library.buttons.button(id).first()?.fields?.label)
    }
  }

  @Test
  fun aCreateRetriedWithTheSameIdKeepsOneButton() = runTest {
    library().use { library ->
      val (id) = library.created(sceneBreak)

      library.buttons.create(id, ooc)

      assertEquals(listOf("OOC"), library.labels())
    }
  }

  @Test
  fun editingMovingOrDeletingAGoneButtonChangesNothing() = runTest {
    library().use { library ->
      library.created(sceneBreak)
      val gone = UuidV7IdFactory.newId()

      assertEquals(ShortcutSaveResult.Gone, library.buttons.update(gone, ooc))
      assertEquals(MoveResult.Gone, library.buttons.move(gone, Place.Last))
      assertEquals(ShortcutDeleteResult.Gone, library.buttons.delete(gone))
      assertEquals(listOf("Scene break"), library.labels())
      assertNull(library.buttons.button(gone).first())
    }
  }

  @Test
  fun anUnreadableStoredListIsKeptAndRefusesEveryWrite() = runTest {
    library().use { library ->
      val dao = library.database.librarySettingDao()
      val unreadable = LibrarySettingEntity(ShortcutButtonsSetting.key, "[{\"label\":", updatedAt = 1)
      dao.upsert(unreadable)
      val id = UuidV7IdFactory.newId()

      assertEquals(ShortcutSaveResult.Failed, library.buttons.create(id, sceneBreak))
      assertEquals(ShortcutSaveResult.Failed, library.buttons.update(id, sceneBreak))
      assertEquals(MoveResult.Failed, library.buttons.move(id, Place.Last))
      assertEquals(ShortcutDeleteResult.Failed, library.buttons.delete(id))
      assertEquals(unreadable, dao.find(ShortcutButtonsSetting.key))
    }
  }

  @Test
  fun aCaretOffsetSurvivesARestartAndAnEndOffsetIsOmittedFromJson() = runTest {
    val (mid, atEnd) = library().use { library ->
      val (midId, endId) = library.created(
        ShortcutFields("OOC", "(OOC: )", caretOffset = 6),
        ShortcutFields("End", "hello", caretOffset = 5),
      )
      val raw = library.database.librarySettingDao().find(ShortcutButtonsSetting.key)?.value.orEmpty()
      assertEquals(true, "\"caretOffset\":6" in raw)
      assertEquals(false, "\"caretOffset\":5" in raw)
      assertEquals(false, "\"caretOffset\":null" in raw)
      midId to endId
    }

    library().use { reopened ->
      assertEquals(6, reopened.buttons.button(mid).first()?.fields?.caretOffset)
      assertNull(reopened.buttons.button(atEnd).first()?.fields?.caretOffset)
    }
  }

  @Test
  fun anOldRowWithoutCaretOffsetLoadsUnchanged() = runTest {
    library().use { library ->
      val id = UuidV7IdFactory.newId()
      val oldJson = """[{"id":"$id","label":"Scene break","text":"\n* * *\n"}]"""
      library.database.librarySettingDao().upsert(LibrarySettingEntity(ShortcutButtonsSetting.key, oldJson, 1))

      val loaded = library.buttons.buttons.first()

      assertEquals(listOf(ShortcutButton(id, ShortcutFields("Scene break", "\n* * *\n", null))), loaded)
    }
  }

  @Test
  fun caretOffsetsCountSurrogatePairsAsOneCharacter() {
    val text = "🌙🌟!"
    assertEquals(0, text.characterOffsetAt(0))
    assertEquals(1, text.characterOffsetAt(2))
    assertEquals(2, text.characterOffsetAt(4))
    assertEquals(3, text.characterOffsetAt(5))
    assertEquals(0, text.storedCaretOffset(0))
    assertEquals(2, text.storedCaretOffset(2))
    assertNull(text.storedCaretOffset(3))
    assertNull(text.storedCaretOffset(-1))
    assertEquals(0, text.codeUnitIndexAt(0))
    assertEquals(2, text.codeUnitIndexAt(1))
    assertEquals(4, text.codeUnitIndexAt(2))
    assertEquals(5, text.codeUnitIndexAt(3))
    assertEquals(5, text.codeUnitIndexAt(99))
    assertEquals(2, ShortcutFields("Stars", text, caretOffset = 1).caretIndex)
    assertEquals(5, ShortcutFields("Stars", text, caretOffset = -1).caretIndex)
    assertEquals(5, ShortcutFields("Stars", text, caretOffset = 99).caretIndex)
  }
}
