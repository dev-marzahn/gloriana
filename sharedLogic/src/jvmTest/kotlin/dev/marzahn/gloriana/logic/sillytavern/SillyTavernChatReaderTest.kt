package dev.marzahn.gloriana.logic.sillytavern

import dev.marzahn.gloriana.logic.chat.ImportedSwipe
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SillyTavernChatReaderTest {
  @Test
  fun parsesMessagesSwipesReasoningAndHiddenFlag() {
    val jsonl = listOf(
      """{"chat_metadata":{},"user_name":"Rowan","character_name":"Alden"}""",
      """{"name":"Alden","is_user":false,"is_system":false,"mes":"Second",""" +
        """"extra":{"reasoning":"fallback"},"swipe_id":1,"swipes":["First","Second"],""" +
        """"swipe_info":[{"extra":{"reasoning":"r0"}},{"extra":{"reasoning":"r1"}}]}""",
      """{"name":"Rowan","is_user":true,"is_system":true,"mes":"Hidden user note","extra":{}}""",
    ).joinToString("\n")

    val parsed = assertIs<SillyTavernChatRead.Parsed>(SillyTavernChatReader.read(jsonl)).chat
    assertEquals("Rowan", parsed.userName)
    assertEquals("Alden", parsed.characterName)
    assertEquals(2, parsed.messages.size)

    val first = parsed.messages[0]
    assertFalse(first.isUser)
    assertFalse(first.hidden)
    assertEquals(1, first.shownSwipe)
    assertEquals(
      listOf(ImportedSwipe("First", "r0"), ImportedSwipe("Second", "r1")),
      first.swipes,
    )

    val second = parsed.messages[1]
    assertTrue(second.isUser)
    assertTrue(second.hidden)
    assertEquals(listOf(ImportedSwipe("Hidden user note", "")), second.swipes)
  }

  @Test
  fun identifiesGroupChatHeader() {
    val jsonl = """{"chat_metadata":{},"user_name":"Rowan","is_group":true}"""
    assertEquals(SillyTavernChatRead.GroupChat, SillyTavernChatReader.read(jsonl))
  }

  @Test
  fun rejectsEmptyOrMalformedJsonl() {
    assertEquals(SillyTavernChatRead.Damaged, SillyTavernChatReader.read("   "))
    assertEquals(SillyTavernChatRead.Damaged, SillyTavernChatReader.read("not json"))
    assertEquals(
      SillyTavernChatRead.Damaged,
      SillyTavernChatReader.read("""{"user_name":"Rowan","character_name":"Alden"}""" + "\n" + """{"name":"Alden"}"""),
    )
  }
}
