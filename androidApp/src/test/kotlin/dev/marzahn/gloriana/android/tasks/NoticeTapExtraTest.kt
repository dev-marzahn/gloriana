package dev.marzahn.gloriana.android.tasks

import dev.marzahn.gloriana.ui.tasks.NoticeTap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

class NoticeTapExtraTest {
  private val chat = NoticeTap.Chat(Uuid.random())
  private val taps = listOf(NoticeTap.App, chat, NoticeTap.Chats, NoticeTap.Characters, NoticeTap.ImportQuestion)

  @Test
  fun `every tap survives its extra`() {
    assertEquals(taps, taps.map { NoticeTapExtra.decoded(NoticeTapExtra.encoded(it)) })
  }

  @Test
  fun `an intent with no tap or a tap it can't read opens nothing`() {
    assertNull(NoticeTapExtra.decoded(null))
    assertNull(NoticeTapExtra.decoded("chat/not-a-chat"))
  }

  @Test
  fun `a fresh launch from the notification delivers its tap`() {
    assertEquals(chat, NoticeTapExtra.atLaunch(NoticeTapExtra.encoded(chat), restored = false, fromHistory = false))
  }

  @Test
  fun `a launch restored after a configuration change or process death delivers nothing`() {
    assertNull(NoticeTapExtra.atLaunch(NoticeTapExtra.encoded(chat), restored = true, fromHistory = false))
  }

  @Test
  fun `a launch from recents, which replays the notification's intent, delivers nothing`() {
    assertNull(NoticeTapExtra.atLaunch(NoticeTapExtra.encoded(chat), restored = false, fromHistory = true))
  }
}
