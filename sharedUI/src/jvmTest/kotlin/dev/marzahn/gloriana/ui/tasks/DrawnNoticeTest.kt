package dev.marzahn.gloriana.ui.tasks

import dev.marzahn.gloriana.logic.tasks.BackgroundNotice
import dev.marzahn.gloriana.logic.tasks.ImportSource
import dev.marzahn.gloriana.logic.tasks.TaskProgress
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class DrawnNoticeTest {
  private val oren = Uuid.random()
  private val progress = TaskProgress(done = 2, of = 5)

  private fun importing(replyChats: Int) = BackgroundNotice.Import(progress, replyChats)

  @Test
  fun `the starting row says the app is working and opens it as it was`() = runTest {
    assertEquals(
      DrawnNotice("Working in the background", text = null, progress = null, NoticeTap.App),
      BackgroundNotice.Starting.drawn(),
    )
  }

  @Test
  fun `one reply says a reply is being written and opens its chat`() = runTest {
    assertEquals(
      DrawnNotice("Writing a reply", text = null, progress = null, NoticeTap.Chat(oren)),
      BackgroundNotice.OneReply(oren).drawn(),
    )
  }

  @Test
  fun `one improve writing says Improving your writing and opens its chat`() = runTest {
    assertEquals(
      DrawnNotice("Improving your writing", text = null, progress = null, NoticeTap.Chat(oren)),
      BackgroundNotice.OneImproveWriting(oren).drawn(),
    )
  }

  @Test
  fun `replies in several chats count the chats and open Chats`() = runTest {
    assertEquals(
      DrawnNotice("Writing replies in 3 chats", text = null, progress = null, NoticeTap.Chats),
      BackgroundNotice.Replies(chats = 3).drawn(),
    )
  }

  @Test
  fun `an import says which file of how many, with the bar, and opens Characters`() = runTest {
    assertEquals(
      DrawnNotice("Importing Character Cards", "3 of 5", progress, NoticeTap.Characters),
      importing(replyChats = 0).drawn(),
    )
  }

  @Test
  fun `an import whose last file is done still names that file, not one past it`() = runTest {
    val allDone = BackgroundNotice.Import(TaskProgress(done = 5, of = 5), replyChats = 0)
    assertEquals("5 of 5", allDone.drawn().text)
  }

  @Test
  fun `an import beside one reply adds that a reply is being written`() = runTest {
    assertEquals("3 of 5, and a reply is being written", importing(replyChats = 1).drawn().text)
  }

  @Test
  fun `an import beside replies in several chats counts the chats`() = runTest {
    assertEquals("3 of 5, and replies in 2 chats", importing(replyChats = 2).drawn().text)
  }

  @Test
  fun `an import waiting for an answer asks for it and opens the question`() = runTest {
    assertEquals(
      DrawnNotice("An import needs your answer", text = null, progress = null, NoticeTap.ImportQuestion),
      BackgroundNotice.ImportNeedsAnswer().drawn(),
    )
  }

  @Test
  fun `one summary says a Summary is updating and opens its chat`() = runTest {
    assertEquals(
      DrawnNotice("Updating a Summary", text = null, progress = null, NoticeTap.Chat(oren)),
      BackgroundNotice.OneSummary(oren).drawn(),
    )
  }

  @Test
  fun `summaries in several chats count the chats and open Chats`() = runTest {
    assertEquals(
      DrawnNotice("Updating Summaries in 3 chats", text = null, progress = null, NoticeTap.Chats),
      BackgroundNotice.Summaries(chats = 3).drawn(),
    )
  }

  @Test
  fun `a Tavo backup import shows its title, progress and opens the Tavo import page`() = runTest {
    assertEquals(
      DrawnNotice("Importing a Tavo backup", "2 of 5", progress, NoticeTap.TavoImport),
      BackgroundNotice.Import(progress, replyChats = 0, source = ImportSource.TavoBackup).drawn(),
    )
  }

  @Test
  fun `a Tavo backup reading before counts are known says Reading the backup with no bar`() = runTest {
    assertEquals(
      DrawnNotice("Importing a Tavo backup", "Reading the backup…", progress = null, NoticeTap.TavoImport),
      BackgroundNotice.Import(TaskProgress(done = 0, of = 0), replyChats = 0, source = ImportSource.TavoBackup).drawn(),
    )
  }

  @Test
  fun `a Tavo backup waiting for an answer asks for it and opens the Tavo import page`() = runTest {
    assertEquals(
      DrawnNotice("An import needs your answer", text = null, progress = null, NoticeTap.TavoImport),
      BackgroundNotice.ImportNeedsAnswer(ImportSource.TavoBackup).drawn(),
    )
  }

  @Test
  fun `a bulk import shows its source name, file progress and opens the bulk import page`() = runTest {
    assertEquals(
      DrawnNotice("Importing Cards", "2 of 5 files", progress, NoticeTap.BulkImport),
      BackgroundNotice.Import(progress, replyChats = 0, source = ImportSource.Bulk("Cards")).drawn(),
    )
  }

  @Test
  fun `a bulk import reading before counts are known says Reading name with no bar`() = runTest {
    assertEquals(
      DrawnNotice("Importing Cards", "Reading Cards…", progress = null, NoticeTap.BulkImport),
      BackgroundNotice.Import(
        TaskProgress(done = 0, of = 0),
        replyChats = 0,
        source = ImportSource.Bulk("Cards"),
      ).drawn(),
    )
  }

  @Test
  fun `a bulk import beside replies counts files and chats`() = runTest {
    assertEquals(
      "2 of 5 files, and replies in 2 chats",
      BackgroundNotice.Import(progress, replyChats = 2, source = ImportSource.Bulk("Cards")).drawn().text,
    )
  }

  @Test
  fun `a bulk import waiting for an answer opens the bulk import page`() = runTest {
    assertEquals(
      DrawnNotice("An import needs your answer", text = null, progress = null, NoticeTap.BulkImport),
      BackgroundNotice.ImportNeedsAnswer(ImportSource.Bulk("Cards")).drawn(),
    )
  }
}
