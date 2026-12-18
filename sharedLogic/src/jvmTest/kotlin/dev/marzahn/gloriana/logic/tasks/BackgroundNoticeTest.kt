package dev.marzahn.gloriana.logic.tasks

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class BackgroundNoticeTest {
  private val oren = Uuid.random()
  private val wren = Uuid.random()
  private val progress = TaskProgress(done = 1, of = 3)
  private val import = TaskNotice.Import(progress, needsAnswer = false)

  @Test
  fun `one reply names its chat`() {
    assertEquals(BackgroundNotice.OneReply(oren), BackgroundNotice.of(listOf(TaskNotice.Reply(oren))))
  }

  @Test
  fun `replies in several chats count the chats, not the replies`() {
    val running = listOf(TaskNotice.Reply(oren), TaskNotice.Reply(wren), TaskNotice.Reply(oren))
    assertEquals(BackgroundNotice.Replies(chats = 2), BackgroundNotice.of(running))
  }

  @Test
  fun `an import leads and counts the reply chats beside it`() {
    val running = listOf(TaskNotice.Reply(oren), import, TaskNotice.Reply(wren))
    assertEquals(BackgroundNotice.Import(progress, replyChats = 2), BackgroundNotice.of(running))
  }

  @Test
  fun `an import waiting for an answer says so over everything else`() {
    val running = listOf(TaskNotice.Reply(oren), import.copy(needsAnswer = true))
    assertEquals(BackgroundNotice.ImportNeedsAnswer(), BackgroundNotice.of(running))
  }

  @Test
  fun `nothing with a row of its own is the starting row`() {
    assertEquals(BackgroundNotice.Starting, BackgroundNotice.of(emptyList()))
  }

  @Test
  fun `one summary names its chat and several count the chats`() {
    assertEquals(BackgroundNotice.OneSummary(oren), BackgroundNotice.of(listOf(TaskNotice.Summary(oren))))
    val running = listOf(TaskNotice.Summary(oren), TaskNotice.Summary(wren), TaskNotice.Summary(oren))
    assertEquals(BackgroundNotice.Summaries(chats = 2), BackgroundNotice.of(running))
  }

  @Test
  fun `replies lead over summaries`() {
    val running = listOf(TaskNotice.Summary(oren), TaskNotice.Reply(wren))
    assertEquals(BackgroundNotice.OneReply(wren), BackgroundNotice.of(running))
  }

  @Test
  fun `one improve writing alone has its own notice and counts as a reply beside other tasks`() {
    assertEquals(
      BackgroundNotice.OneImproveWriting(oren),
      BackgroundNotice.of(listOf(TaskNotice.ImproveWriting(oren))),
    )
    assertEquals(
      BackgroundNotice.OneImproveWriting(oren),
      BackgroundNotice.of(listOf(TaskNotice.ImproveWriting(oren), TaskNotice.Summary(wren))),
    )
    assertEquals(
      BackgroundNotice.Replies(chats = 2),
      BackgroundNotice.of(listOf(TaskNotice.ImproveWriting(oren), TaskNotice.Reply(wren))),
    )
    assertEquals(
      BackgroundNotice.Replies(chats = 2),
      BackgroundNotice.of(listOf(TaskNotice.ImproveWriting(oren), TaskNotice.ImproveWriting(wren))),
    )
    assertEquals(
      BackgroundNotice.Import(progress, replyChats = 1),
      BackgroundNotice.of(listOf(TaskNotice.ImproveWriting(oren), import)),
    )
  }
}
