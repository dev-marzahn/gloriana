package dev.marzahn.gloriana.logic.lorebook.activation

import dev.marzahn.gloriana.logic.lorebook.AppliedLorebook
import dev.marzahn.gloriana.logic.lorebook.CharacterFilter
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.KeyLogic
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.LorebookScope
import dev.marzahn.gloriana.logic.lorebook.ScanSource
import dev.marzahn.gloriana.logic.template.ejs.RenderedText
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

private fun entry(content: String, fields: LorebookEntryFields = LorebookEntryFields()) =
  LorebookEntry(Uuid.random(), fields.copy(content = content))

private fun keyed(content: String, vararg keys: String) = entry(content, LorebookEntryFields(keys = keys.toList()))

private fun book(name: String, vararg entries: LorebookEntry, scope: LorebookScope = LorebookScope.Global) =
  AppliedLorebook(Lorebook(Uuid.random(), name, scope == LorebookScope.Global, entries.toList()), scope)

private fun scan(vararg newestFirst: String, sources: Map<ScanSource, String> = emptyMap()) =
  LoreScan(newestFirst.toList()) { sources[it].orEmpty() }

private fun fired(
  scan: LoreScan,
  vararg lorebooks: AppliedLorebook,
  budget: Int = Int.MAX_VALUE,
  generationType: GenerationType = GenerationType.Normal,
  expand: (String) -> String = { it },
): List<FiredEntry> = runBlocking {
  LorebookActivation.activate(
    scan,
    lorebooks.toList(),
    generationType,
    LoreBudget(budget) { it.length },
    expandKey = expand,
    render = { content, fits -> RenderedText(expand(content), emptyList()).takeIf { fits(it) } },
  ).fired
}

private fun firedContents(scan: LoreScan, vararg entries: LorebookEntry): List<String> =
  fired(scan, book("Book", *entries)).map { it.content }

class LorebookActivationTest {
  @Test
  fun aKeyMatchesWholeWordsIgnoringCaseByDefault() {
    val chat = scan("Sam: The CAT sat by the concatenated logs.")

    assertEquals(listOf("Cat"), firedContents(chat, keyed("Cat", "cat"), keyed("Log", "log")))
  }

  @Test
  fun aWholeWordMayBeBoundedByPunctuationOrTheEdgesOfTheScan() {
    assertEquals(listOf("Cat"), firedContents(scan("cat"), keyed("Cat", "cat")))
    assertEquals(listOf("Cat"), firedContents(scan("Sam: (cat)!"), keyed("Cat", "cat")))
    assertEquals(emptyList(), firedContents(scan("Sam: cat_s and cats"), keyed("Cat", "cat")))
  }

  @Test
  fun aKeyOfSeveralWordsMatchesAnywhereEvenInsideWords() {
    assertEquals(listOf("Black cat"), firedContents(scan("Sam: theblack cats"), keyed("Black cat", "black cat")))
  }

  @Test
  fun anEntryCanMatchInsideWordsOrOnlyInItsOwnCase() {
    val inside = entry("Inside", LorebookEntryFields(keys = listOf("log"), matchWholeWords = false))
    val cased = entry("Cased", LorebookEntryFields(keys = listOf("Cat"), caseSensitive = true))

    assertEquals(listOf("Inside"), firedContents(scan("Sam: the concatenated logs, a cat"), inside, cased))
  }

  @Test
  fun keysAreExpandedAndTrimmedAndAKeyThatExpandsToNothingNeverMatches() {
    val expand = { key: String -> key.replace("{{user}}", "Sam").replace("{{none}}", "") }
    val entries = book(
      "Book",
      keyed("Named", "  {{user}} "),
      keyed("Empty", "{{none}}"),
      keyed("Blank", "   "),
    )

    assertEquals(listOf("Named", "Blank"), fired(scan("Ada: Hello Sam"), entries, expand = expand).map { it.content })
  }

  @Test
  fun aRegexKeyNeverMatchesYetButASlashedWordWithAnInnerSlashIsPlainText() {
    val chat = scan("Sam: either/or and /a/b/ here")

    assertEquals(listOf("Plain"), firedContents(chat, keyed("Regex", "/either/i"), keyed("Plain", "/a/b/")))
  }

  @Test
  fun theScanReadsTheLatestTwoMessagesUnlessTheEntrySaysOtherwise() {
    val chat = scan("Sam: one", "Ada: two", "Sam: lighthouse")
    val deeper = entry("Deeper", LorebookEntryFields(keys = listOf("lighthouse"), scanDepth = 3))
    val none = entry("None", LorebookEntryFields(keys = listOf("one"), scanDepth = 0))

    assertEquals(listOf("Deeper"), firedContents(chat, keyed("Default", "lighthouse"), deeper, none))
  }

  @Test
  fun anEntryAlsoScansTheSourcesItAsksFor() {
    val chat = scan("Sam: hi", sources = mapOf(ScanSource.PersonaDescription to "Sam is a sailor."))
    val asks =
      entry("Asks", LorebookEntryFields(keys = listOf("sailor"), alsoScans = setOf(ScanSource.PersonaDescription)))

    assertEquals(listOf("Asks"), firedContents(chat, keyed("Ignores", "sailor"), asks))
  }

  @Test
  fun onlyTheSourcesAnEntryAsksForAreRead() {
    val read = mutableSetOf<ScanSource>()
    val sources = mapOf(ScanSource.PersonaDescription to "Sam is a sailor.", ScanSource.Scenario to "A harbor.")
    val scan = LoreScan(listOf("Sam: hi")) { source -> sources.getValue(source).also { read += source } }
    val asks = { name: String ->
      entry(name, LorebookEntryFields(keys = listOf("sailor"), alsoScans = setOf(ScanSource.PersonaDescription)))
    }

    assertEquals(listOf("One", "Two"), fired(scan, book("Book", asks("One"), asks("Two"))).map { it.content })
    assertEquals(setOf(ScanSource.PersonaDescription), read)
  }

  @Test
  fun constantEntriesFireWithoutKeysAndEntriesWithoutKeysNever() {
    val constant = entry("Constant", LorebookEntryFields(constant = true, scanDepth = 0))

    assertEquals(listOf("Constant"), firedContents(scan("Sam: hi"), constant, entry("Keyless")))
  }

  @Test
  fun secondaryKeysFollowTheEntrysLogic() {
    val chat = scan("Sam: the harbor at night")
    fun logic(name: String, logic: KeyLogic, vararg secondary: String) = entry(
      name,
      LorebookEntryFields(keys = listOf("harbor"), secondaryKeys = secondary.toList(), keyLogic = logic),
    )
    val entries = arrayOf(
      logic("AndAny", KeyLogic.AndAny, "day", "night"),
      logic("AndAnyNone", KeyLogic.AndAny, "day"),
      logic("NotAll", KeyLogic.NotAll, "night", "day"),
      logic("NotAllAll", KeyLogic.NotAll, "night", "harbor"),
      logic("NotAny", KeyLogic.NotAny, "day", "noon"),
      logic("NotAnySome", KeyLogic.NotAny, "day", "night"),
      logic("AndAll", KeyLogic.AndAll, "night", "harbor"),
      logic("AndAllSome", KeyLogic.AndAll, "night", "day"),
    )

    assertEquals(listOf("AndAny", "NotAll", "NotAny", "AndAll"), firedContents(chat, *entries))
  }

  @Test
  fun secondaryKeysCountOnlyForSelectiveEntries() {
    val loose = entry(
      "Loose",
      LorebookEntryFields(keys = listOf("harbor"), secondaryKeys = listOf("day"), selective = false),
    )

    assertEquals(listOf("Loose"), firedContents(scan("Sam: harbor"), loose))
  }

  @Test
  fun aFiredEntryNamesThePrimaryKeyThatMatchedAndTheSecondaryKeysThatDid() {
    val chat = scan("Sam: the Docks at night, by the harbor")
    val any = entry(
      "Any",
      LorebookEntryFields(keys = listOf("ship", "docks", "harbor"), secondaryKeys = listOf("day", "night")),
    )
    val all = entry(
      "All",
      LorebookEntryFields(
        keys = listOf("harbor"),
        secondaryKeys = listOf("night", "docks"),
        keyLogic = KeyLogic.AndAll,
      ),
    )
    val notAny = entry(
      "NotAny",
      LorebookEntryFields(keys = listOf("harbor"), secondaryKeys = listOf("day"), keyLogic = KeyLogic.NotAny),
    )
    val constant = entry("Constant", LorebookEntryFields(constant = true))

    assertEquals(
      listOf(listOf("docks", "night"), listOf("harbor", "night", "docks"), listOf("harbor"), emptyList()),
      fired(chat, book("Book", any, all, notAny, constant)).map { it.keys },
    )
  }

  @Test
  fun disabledAndDelayedEntriesNeverFire() {
    fun constant(name: String, fields: LorebookEntryFields) = entry(name, fields.copy(constant = true))
    val entries = arrayOf(
      constant("Disabled", LorebookEntryFields(disabled = true)),
      constant("Delayed", LorebookEntryFields(delayUntilRecursion = 1)),
      constant("Sent", LorebookEntryFields(position = EntryPosition.AtDepth)),
    )

    assertEquals(listOf("Sent"), firedContents(scan("Sam: hi"), *entries))
  }

  @Test
  fun authorsNoteAndOutletEntriesFireAndTakeTheirShareOfTheBudget() {
    fun constant(content: String, position: EntryPosition, order: Int) =
      entry(content, LorebookEntryFields(constant = true, position = position, order = order, outletName = "out"))
    val entries = book(
      "Book",
      constant("aaa", EntryPosition.AuthorsNoteTop, 50),
      constant("bbb", EntryPosition.AuthorsNoteBottom, 40),
      constant("ccc", EntryPosition.Outlet, 30),
      constant("ddd", EntryPosition.BeforeCharacter, 20),
    )

    assertEquals(listOf("aaa", "bbb", "ccc"), fired(scan("Sam: hi"), entries, budget = 13).map { it.content })
  }

  @Test
  fun contentIsExpandedOnceWhenItFires() {
    var expansions = 0
    val expand = { text: String -> text.replace("{{roll}}", "${++expansions}") }
    val rolled = entry("Rolled {{roll}}", LorebookEntryFields(constant = true))

    assertEquals(listOf("Rolled 1"), fired(scan("Sam: hi"), book("Book", rolled), expand = expand).map { it.content })
  }

  @Test
  fun entriesFireChatLoreFirstThenPersonaCharacterAndGlobalEachByDescendingOrder() {
    fun constant(name: String, order: Int) = entry(name, LorebookEntryFields(constant = true, order = order))

    val order = fired(
      scan("Sam: hi"),
      book("Chat", constant("Chat low", 1), constant("Chat high", 5), scope = LorebookScope.Chat),
      book("Chat too", constant("Chat mid", 3), scope = LorebookScope.Chat),
      book("Persona", constant("Persona", 1), scope = LorebookScope.Persona),
      book("Character", constant("Character", 50), scope = LorebookScope.Character),
      book("World", constant("Global", 100)),
    )

    assertEquals(
      listOf("Chat high", "Chat mid", "Chat low", "Persona", "Character", "Global") to
        listOf("Chat", "Chat too", "Chat", "Persona", "Character", "World"),
      order.map { it.content } to order.map { it.lorebookName },
    )
  }

  @Test
  fun theBudgetStopsEntriesOnceTheirTextReachesItLettingOnlyBudgetIgnoringEntriesThrough() {
    fun constant(content: String, order: Int, ignoreBudget: Boolean = false) =
      entry(content, LorebookEntryFields(constant = true, order = order, ignoreBudget = ignoreBudget))
    val entries = book(
      "Book",
      constant("aaaa", 50),
      constant("bbbb", 40),
      constant("cccccccc", 30),
      constant("dddddddddddddddd", 20, ignoreBudget = true),
      constant("e", 10),
    )

    assertEquals(
      listOf("aaaa", "bbbb", "dddddddddddddddd"),
      fired(scan("Sam: hi"), entries, budget = 11).map { it.content },
    )
  }

  @Test
  fun anEntryThatWouldReachTheBudgetExactlyIsCut() {
    val entries = book("Book", entry("abcd", LorebookEntryFields(constant = true)))

    assertEquals(emptyList(), fired(scan("Sam: hi"), entries, budget = 5))
    assertEquals(listOf("abcd"), fired(scan("Sam: hi"), entries, budget = 6).map { it.content })
  }

  @Test
  fun anActivateDecoratorFiresWithoutKeysAndIsLeftOutOfTheContent() {
    assertEquals(listOf("Lamp"), firedContents(scan("Sam: hi"), entry("@@activate\nLamp")))
  }

  @Test
  fun aDontActivateDecoratorKeepsEvenAConstantEntryOut() {
    val blocked = entry("@@dont_activate\nLamp", LorebookEntryFields(constant = true, keys = listOf("hi")))

    assertEquals(emptyList(), firedContents(scan("Sam: hi"), blocked))
  }

  @Test
  fun anEscapedDecoratorCountsOnlyAfterAnUnknownOne() {
    assertEquals(emptyList(), firedContents(scan("Sam: hi"), entry("@@@activate\nLamp")))
    assertEquals(listOf("Lamp"), firedContents(scan("Sam: hi"), entry("@@future\n@@@activate\nLamp")))
  }

  @Test
  fun contentMadeOnlyOfDecoratorLinesIsSentWhole() {
    assertEquals(listOf("@@activate"), firedContents(scan("Sam: hi"), entry("@@activate")))
  }

  @Test
  fun anEntryWithTriggersFiresOnlyForThoseGenerations() {
    val swipeOnly = LorebookEntryFields(constant = true, triggers = listOf("swipe"))
    val onSwipes = book("Book", entry("Lamp", swipeOnly))

    fun firedOn(type: GenerationType) = fired(scan("Sam: hi"), onSwipes, generationType = type).map { it.content }

    assertEquals(emptyList(), firedOn(GenerationType.Normal))
    assertEquals(listOf("Lamp"), firedOn(GenerationType.Swipe))
  }

  @Test
  fun aCharacterFilterIsKeptButNeitherLetsInNorKeepsOutAnyEntry() {
    fun filtered(content: String, exclude: Boolean) = entry(
      content,
      LorebookEntryFields(constant = true, characterFilter = CharacterFilter(names = listOf("Ada"), exclude = exclude)),
    )

    assertEquals(
      listOf("Only Ada", "Not Ada"),
      firedContents(scan("Sam: hi"), filtered("Only Ada", exclude = false), filtered("Not Ada", exclude = true)),
    )
  }

  @Test
  fun theBudgetIsAQuarterOfThePromptBudgetRoundedAndNeverBelowOne() {
    assertEquals(listOf(1, 1, 25, 26), listOf(0, 2, 100, 102).map { LoreBudget.shareOf(it) { 0 }.tokens })
  }
}
