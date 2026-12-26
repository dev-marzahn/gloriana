package dev.marzahn.gloriana.ui.chats

import kotlin.test.Test
import kotlin.test.assertEquals

class GreetingCaseTest {
  @Test
  fun aFirstGreetingAloneOpensTheChat() =
    assertEquals(GreetingCase.FirstOnly, greetingCaseOf(listOf("Hello.")))

  @Test
  fun aFirstGreetingOfOnlyWhiteSpaceIsNoGreeting() =
    assertEquals(GreetingCase.NoGreeting, greetingCaseOf(listOf(" \n\t")))

  @Test
  fun alternatesLetTheUserPickEvenWithAnEmptyFirstGreeting() =
    assertEquals(GreetingCase.PickOne, greetingCaseOf(listOf("", "Back again?")))
}
