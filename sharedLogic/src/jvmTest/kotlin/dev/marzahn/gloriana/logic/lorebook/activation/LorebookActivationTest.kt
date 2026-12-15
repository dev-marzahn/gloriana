package dev.marzahn.gloriana.logic.lorebook.activation

import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.Swipe
import dev.marzahn.gloriana.logic.chat.SwipeEnd
import dev.marzahn.gloriana.logic.lorebook.AppliedLorebook
import dev.marzahn.gloriana.logic.lorebook.CharacterFilter
import dev.marzahn.gloriana.logic.lorebook.ChatCast
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.KeyLogic
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.LorebookScope
import dev.marzahn.gloriana.logic.lorebook.LorebookTimedState
import dev.marzahn.gloriana.logic.lorebook.ScanSource
import dev.marzahn.gloriana.logic.lorebook.TimedEffect
import dev.marzahn.gloriana.logic.prompt.TimedStateWrite
import dev.marzahn.gloriana.logic.template.ejs.EjsRenderer
import dev.marzahn.gloriana.logic.template.ejs.RenderedText
import dev.marzahn.gloriana.logic.template.engine.QuickJsScriptEngine
import dev.marzahn.gloriana.logic.template.engine.ScriptResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.uuid.Uuid

private fun entry(content: String, fields: LorebookEntryFields = LorebookEntryFields()) =
  LorebookEntry(Uuid.random(), fields.copy(content = content))

private fun keyed(content: String, vararg keys: String) = entry(content, LorebookEntryFields(keys = keys.toList()))

private fun book(name: String, vararg entries: LorebookEntry, scope: LorebookScope = LorebookScope.Global) =
  AppliedLorebook(Lorebook(Uuid.random(), name, scope == LorebookScope.Global, entries.toList()), scope)

private fun scan(vararg newestFirst: String, sources: Map<ScanSource, String> = emptyMap()) =
  LoreScan(newestFirst.toList()) { sources[it].orEmpty() }

private fun message(role: MessageRole, hidden: Boolean = false) = ChatMessage(
  Uuid.random(),
  0,
  role,
  null,
  hidden,
  Swipe(Uuid.random(), 0, "", "", SwipeEnd.Complete),
  1,
  failedNewSwipe = null,
)

private val scripts = QuickJsScriptEngine(Dispatchers.Default)

private class Lore(
  val budget: Int = Int.MAX_VALUE,
  val expand: (String) -> String = { it },
  val seed: Long = 0,
  val timedState: List<LorebookTimedState> = emptyList(),
  val regex: KeyRegex? = null,
  val chatLength: Int = 1,
  val generationType: GenerationType = GenerationType.Normal,
  val cast: ChatCast = ChatCast.Empty,
) {
  val turn: LoreTurn
    get() = LoreTurn(generationType, chatLength, seed, timedState, cast)
}

private fun activation(scan: LoreScan, vararg lorebooks: AppliedLorebook, lore: Lore = Lore()): Activation =
  runBlocking {
    scripts.open(EjsRenderer.limits).use { session ->
      val regex = lore.regex ?: KeyRegex { pattern, flags, text, limit -> session.regex(pattern, flags, text, limit) }
      val render = EntryRendering { content, fits ->
        RenderedText(lore.expand(content), emptyList(), placesSummary = false).takeIf { fits(it) }
      }
      LorebookActivation(lore.expand, regex, render)
        .activate(scan, lorebooks.toList(), LoreBudget(lore.budget) { it.length }, lore.turn)
    }
  }

private fun fired(
  scan: LoreScan,
  vararg lorebooks: AppliedLorebook,
  budget: Int = Int.MAX_VALUE,
  expand: (String) -> String = { it },
): List<FiredEntry> = activation(scan, *lorebooks, lore = Lore(budget, expand)).fired

private fun Activation.statesAfter(stored: List<LorebookTimedState>): List<LorebookTimedState> =
  when (val writes = timedWrites) {
    TimedStateWrite.Unchanged -> stored
    is TimedStateWrite.Replaced -> writes.states
  }

private fun timedTurns(
  lorebook: AppliedLorebook,
  turns: List<Pair<Int, String>>,
): List<Pair<List<String>, List<LorebookTimedState>>> {
  var states = emptyList<LorebookTimedState>()
  return turns.map { (length, latest) ->
    val activation = activation(scan(latest), lorebook, lore = Lore(timedState = states, chatLength = length))
    states = activation.statesAfter(states)
    activation.fired.map { it.content } to states
  }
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
  fun aRegexKeyMatchesAsJavaScriptWouldAndASlashedWordWithAnInnerSlashIsPlainText() {
    val chat = scan("Sam: EITHER/or and /a/b/ here")
    val entries = arrayOf(
      keyed("Regex", "/eith(er|ar)/i"),
      keyed("Cased", "/either/"),
      keyed("Plain", "/a/b/"),
      keyed("Escaped", "/or and \\/a/"),
    )

    assertEquals(listOf("Regex", "Plain", "Escaped"), firedContents(chat, *entries))
  }

  @Test
  fun aKeyThatIsNoValidRegexIsMatchedAsPlainText() {
    assertEquals(listOf("Broken"), firedContents(scan("Sam: a /[a/ here"), keyed("Broken", "/[a/")))
  }

  @Test
  fun aRegexKeyOverItsTimeLimitDoesNotFireAndIsReported() {
    val chat = scan("Sam: " + "a".repeat(22) + "!")
    val slow = entry("Slow", LorebookEntryFields(keys = listOf("/(a+)+\$/"), comment = "Slow one"))

    val activation = activation(chat, book("Book", slow, keyed("Fast", "/a{3}/")))

    assertEquals(listOf("Fast"), activation.fired.map { it.content })
    assertEquals(listOf(FailedKey("Slow one", "Book", "/(a+)+\$/", KeyFailure.OutOfTime)), activation.failedKeys)
  }

  @Test
  fun aRegexKeyThatThrowsIsReportedOncePerScan() {
    val throwing = KeyRegex { _, _, _, _ -> ScriptResult.Failed("InternalError: stack overflow\n    at <eval>") }
    val entries = book("Book", keyed("Thrown", "/x/", "/y/"))

    val activation = activation(scan("Sam: x"), entries, lore = Lore(regex = throwing))

    assertEquals(emptyList(), activation.fired)
    assertEquals(
      listOf("/x/", "/y/").map { FailedKey("/x/, /y/", "Book", it, KeyFailure.Threw("InternalError: stack overflow")) },
      activation.failedKeys,
    )
  }

  @Test
  fun firedContentIsScannedAgainUntilNothingNewFires() {
    val entries = arrayOf(
      keyed("The lighthouse", "harbor"),
      keyed("A keeper", "lighthouse"),
      keyed("Asleep", "keeper"),
      keyed("Unseen", "dragon"),
    )

    assertEquals(listOf("The lighthouse", "A keeper", "Asleep"), firedContents(scan("Sam: the harbor"), *entries))
  }

  @Test
  fun recursionSkipsExcludedEntriesAndTheContentOfPreventingOnes() {
    val excluded = entry("Excluded", LorebookEntryFields(keys = listOf("lighthouse"), excludeRecursion = true))
    val preventing = entry("A keeper", LorebookEntryFields(keys = listOf("harbor"), preventRecursion = true))

    assertEquals(
      listOf("The lighthouse", "A keeper"),
      firedContents(
        scan("Sam: the harbor"),
        keyed("The lighthouse", "harbor"),
        excluded,
        preventing,
        keyed("No", "keeper"),
      ),
    )
  }

  @Test
  fun aDelayedEntryWaitsForItsRecursionLevel() {
    fun delayed(name: String, level: Int) =
      entry(name, LorebookEntryFields(keys = listOf("harbor"), delayUntilRecursion = level, order = level))

    assertEquals(
      listOf("Now", "Later", "Last"),
      firedContents(scan("Sam: harbor"), delayed("Last", 2), delayed("Later", 1), keyed("Now", "harbor")),
    )
  }

  @Test
  fun anOverridingEntryWinsItsGroupByOrder() {
    fun member(name: String, order: Int, override: Boolean) =
      entry(name, LorebookEntryFields(keys = listOf("harbor"), group = "Sea", groupOverride = override, order = order))

    assertEquals(
      listOf("High", "Other"),
      firedContents(
        scan("Sam: harbor"),
        member("Plain", 300, override = false),
        member("High", 200, override = true),
        member("Low", 100, override = true),
        keyed("Other", "harbor"),
      ),
    )
  }

  @Test
  fun groupScoringKeepsOnlyTheMembersThatMatchedMostKeys() {
    fun member(name: String, vararg keys: String) =
      entry(name, LorebookEntryFields(keys = keys.toList(), group = "Sea", useGroupScoring = true))

    assertEquals(
      listOf("Both"),
      firedContents(scan("Sam: harbor at night"), member("One", "harbor"), member("Both", "harbor", "night")),
    )
  }

  @Test
  fun aGroupDrawIsWeightedAndFollowsTheSeed() {
    fun member(name: String, weight: Int) =
      entry(name, LorebookEntryFields(keys = listOf("harbor"), group = "Sea", groupWeight = weight))
    val even = book("Book", member("Left", 50), member("Right", 50))
    val heavy = book("Book", member("Never", 0), member("Always", 100))
    fun winners(lorebook: AppliedLorebook) =
      (0L..40L).map { activation(scan("Sam: harbor"), lorebook, lore = Lore(seed = it)).fired.single().content }

    assertEquals(winners(even), winners(even))
    assertEquals(setOf("Left", "Right"), winners(even).toSet())
    assertEquals(setOf("Always"), winners(heavy).toSet())
  }

  @Test
  fun aGroupThatAlreadyFiredKeepsItsLaterMembersOut() {
    val first = entry("The lighthouse", LorebookEntryFields(keys = listOf("harbor"), group = "Sea"))
    val later = entry("Later", LorebookEntryFields(keys = listOf("lighthouse"), group = "Sea"))

    assertEquals(listOf("The lighthouse"), firedContents(scan("Sam: harbor"), first, later))
  }

  @Test
  fun probabilityIsDrawnFromTheSeed() {
    fun chance(name: String, percent: Int) =
      entry(name, LorebookEntryFields(keys = listOf("harbor"), probability = percent))
    val lorebook = book("Book", chance("Never", 0), chance("Always", 100), chance("Half", 50))
    fun firedWith(seed: Long) =
      activation(scan("Sam: harbor"), lorebook, lore = Lore(seed = seed)).fired.map { it.content }
    val draws = (0L..40L).map(::firedWith)

    assertEquals(draws, (0L..40L).map(::firedWith))
    assertEquals(setOf(listOf("Always"), listOf("Always", "Half")), draws.toSet())
  }

  @Test
  fun anEntryThatIgnoresProbabilityAlwaysFires() {
    val ignored = entry("Sure", LorebookEntryFields(keys = listOf("harbor"), probability = 0, useProbability = false))

    assertEquals(listOf("Sure"), firedContents(scan("Sam: harbor"), ignored))
  }

  @Test
  fun aStickyEntryStaysForItsTurnsThenCoolsDown() {
    val sticky = entry("Sticky", LorebookEntryFields(keys = listOf("harbor"), sticky = 2, cooldown = 1))
    val lorebook = book("Book", sticky)
    fun state(effect: TimedEffect, start: Int, end: Int, protected: Boolean = false) =
      LorebookTimedState(sticky.id, effect, start, end, protected)

    val messages = listOf("Sam: harbor", "Sam: nothing", "Sam: harbor", "Sam: harbor")
    val turns = timedTurns(lorebook, (3..6).zip(messages))

    assertEquals(
      listOf(listOf("Sticky"), listOf("Sticky"), emptyList(), listOf("Sticky")),
      turns.map { it.first },
    )
    assertEquals(
      listOf(
        listOf(state(TimedEffect.Sticky, 3, 5), state(TimedEffect.Cooldown, 3, 4)),
        listOf(state(TimedEffect.Sticky, 3, 5), state(TimedEffect.Cooldown, 4, 5)),
        listOf(state(TimedEffect.Cooldown, 5, 6, protected = true)),
        listOf(state(TimedEffect.Sticky, 6, 8), state(TimedEffect.Cooldown, 6, 7)),
      ),
      turns.map { it.second },
    )
  }

  @Test
  fun anEntryOnCooldownWaitsOutItsTurns() {
    val cooled = entry("Cooled", LorebookEntryFields(keys = listOf("harbor"), cooldown = 2))
    fun cooldown(start: Int) = LorebookTimedState(cooled.id, TimedEffect.Cooldown, start, start + 2, protected = false)

    val turns = timedTurns(book("Book", cooled), listOf(3, 4, 5).map { it to "Sam: harbor" })

    assertEquals(
      listOf(
        listOf("Cooled") to listOf(cooldown(3)),
        emptyList<String>() to listOf(cooldown(3)),
        listOf("Cooled") to listOf(cooldown(5)),
      ),
      turns,
    )
  }

  @Test
  fun aStateFromAMessageThatIsGoneAgainIsDropped() {
    val sticky = entry("Sticky", LorebookEntryFields(keys = listOf("harbor"), sticky = 2))
    val stored = listOf(LorebookTimedState(sticky.id, TimedEffect.Sticky, 3, 5, protected = false))

    val rewound =
      activation(scan("Sam: nothing"), book("Book", sticky), lore = Lore(timedState = stored, chatLength = 3))

    assertEquals(emptyList(), rewound.fired)
    assertEquals(TimedStateWrite.Replaced(emptyList()), rewound.timedWrites)
  }

  @Test
  fun theChatLengthCountsTheVisibleHistoryTheTurnIsWrittenAfter() {
    val history =
      listOf(message(MessageRole.User), message(MessageRole.Character, hidden = true), message(MessageRole.User))

    fun lengthOn(type: GenerationType) = LoreTurn.of(history, type, 0, emptyList(), ChatCast.Empty).chatLength

    assertEquals(2, lengthOn(GenerationType.Normal))
    assertEquals(2, lengthOn(GenerationType.Swipe))
  }

  @Test
  fun swipingTheReplyThatStartedATimedEffectEndsIt() {
    val timed = entry("Timed", LorebookEntryFields(keys = listOf("harbor"), sticky = 3, cooldown = 3))
    val stored = TimedEffect.entries.map { LorebookTimedState(timed.id, it, 1, 4, protected = false) }
    val asked = listOf(message(MessageRole.User))
    fun turnAfter(history: List<ChatMessage>, type: GenerationType): Activation {
      val lore = Lore(
        timedState = stored,
        chatLength = LoreTurn.of(history, type, 0, stored, ChatCast.Empty).chatLength,
        generationType = type,
      )
      return activation(scan("Sam: nothing"), book("Book", timed), lore = lore)
    }

    val swiped = turnAfter(asked, GenerationType.Swipe)
    val answered = turnAfter(asked + message(MessageRole.Character), GenerationType.Normal)

    assertEquals(emptyList(), swiped.fired)
    assertEquals(TimedStateWrite.Replaced(emptyList()), swiped.timedWrites)
    assertEquals(listOf("Timed"), answered.fired.map { it.content })
    assertEquals(TimedStateWrite.Unchanged, answered.timedWrites)
  }

  @Test
  fun aDelayedEntryWaitsUntilTheChatIsLongEnough() {
    val delayed = book("Book", entry("Delayed", LorebookEntryFields(keys = listOf("harbor"), delay = 3)))
    fun firedAt(length: Int) = activation(scan("Sam: harbor"), delayed, lore = Lore(chatLength = length)).fired

    assertEquals(emptyList(), firedAt(2))
    assertEquals(listOf("Delayed"), firedAt(3).map { it.content })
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
  fun disabledEntriesNeverFire() {
    fun constant(name: String, fields: LorebookEntryFields) = entry(name, fields.copy(constant = true))
    val entries = arrayOf(
      constant("Disabled", LorebookEntryFields(disabled = true)),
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

    fun firedOn(type: GenerationType) =
      activation(scan("Sam: hi"), onSwipes, lore = Lore(generationType = type)).fired.map { it.content }

    assertEquals(emptyList(), firedOn(GenerationType.Normal))
    assertEquals(listOf("Lamp"), firedOn(GenerationType.Swipe))
  }

  @Test
  fun anIncludeFilterFiresOnlyInChatsWithOneOfItsCharacters() {
    val lorebook = book("Book", filtered("Only Ada", CharacterFilter(listOf(ada))))

    assertEquals(listOf("Only Ada"), firedWith(lorebook, ada, mira))
    assertEquals(emptyList(), firedWith(lorebook, mira))
    assertEquals(emptyList(), firedWith(lorebook, otherAda))
  }

  @Test
  fun anExcludeFilterFiresInEveryChatButTheirs() {
    val lorebook = book("Book", filtered("Not Ada", CharacterFilter(listOf(ada, mira), exclude = true)))

    assertEquals(emptyList(), firedWith(lorebook, ada))
    assertEquals(emptyList(), firedWith(lorebook, mira, otherAda))
    assertEquals(listOf("Not Ada"), firedWith(lorebook, otherAda))
  }

  @Test
  fun aTagsOnlyIncludeFilterMatchesCharactersCarryingOneOfItsTagsInAnyCase() {
    val lorebook = book("Book", filtered("Sailors", CharacterFilter(tags = listOf("Sailor"))))

    assertEquals(listOf("Sailors"), firedWith(lorebook, setOf(ada), setOf("sailor")))
    assertEquals(listOf("Sailors"), firedWith(lorebook, setOf(ada), setOf("SAILOR", "merchant")))
    assertEquals(emptyList(), firedWith(lorebook, setOf(mira), setOf("merchant")))
    assertEquals(emptyList(), firedWith(lorebook, setOf(mira), emptySet()))
  }

  @Test
  fun aTagsOnlyExcludeFilterFiresOnlyInChatsWhoseCharacterCarriesNoneOfItsTags() {
    val lorebook = book("Book", filtered("Landlubbers", CharacterFilter(tags = listOf("Sailor"), exclude = true)))

    assertEquals(emptyList(), firedWith(lorebook, setOf(ada), setOf("sailor")))
    assertEquals(emptyList(), firedWith(lorebook, setOf(ada), setOf("SAILOR")))
    assertEquals(listOf("Landlubbers"), firedWith(lorebook, setOf(mira), setOf("merchant")))
    assertEquals(listOf("Landlubbers"), firedWith(lorebook, setOf(mira), emptySet()))
  }

  @Test
  fun anIncludeFilterWithOnlyUnknownTagsNeverFiresUntilEdited() {
    val unknownOnly = CharacterFilter(tags = listOf("no-such-tag"))
    val beforeEdit = book("Book", filtered("Unknown", unknownOnly))

    assertEquals(emptyList(), firedWith(beforeEdit, setOf(ada), setOf("sailor")))
    assertEquals(emptyList(), firedWith(beforeEdit, setOf(mira), emptySet()))

    val cleared = book("Book", filtered("Unknown", unknownOnly.withTags(emptyList())))
    assertEquals(listOf("Unknown"), firedWith(cleared, setOf(mira), emptySet()))

    val matched = book("Book", filtered("Unknown", unknownOnly.withTags(listOf("sailor"))))
    assertEquals(listOf("Unknown"), firedWith(matched, setOf(ada), setOf("Sailor")))
  }

  @Test
  fun anIncludeFilterWhoseCharactersWereAllDeletedNeverFiresUntilEdited() {
    val afterDelete = CharacterFilter(listOf(ada)).without(ada)
    val beforeEdit = book("Book", filtered("Only Ada", afterDelete))

    assertEquals(emptyList(), firedWith(beforeEdit, setOf(mira), setOf("sailor")))
    assertEquals(emptyList(), firedWith(beforeEdit, emptySet(), emptySet()))

    val pickedOther = book("Book", filtered("Only Ada", afterDelete.withCharacters(listOf(mira))))
    assertEquals(listOf("Only Ada"), firedWith(pickedOther, setOf(mira)))

    val toggledExclude = book("Book", filtered("Only Ada", afterDelete.withExclude(true)))
    assertEquals(listOf("Only Ada"), firedWith(toggledExclude, setOf(mira)))
  }

  @Test
  fun anIncludeFilterWithCharactersAndTagsMatchesEither() {
    val lorebook = book("Book", filtered("Ada or Sailors", CharacterFilter(listOf(ada), tags = listOf("sailor"))))

    assertEquals(listOf("Ada or Sailors"), firedWith(lorebook, setOf(ada), emptySet()))
    assertEquals(listOf("Ada or Sailors"), firedWith(lorebook, setOf(mira), setOf("SAILOR")))
    assertEquals(emptyList(), firedWith(lorebook, setOf(otherAda), setOf("merchant")))
  }

  @Test
  fun aFilteredOutEntryIsNotPlacedAndLeavesTheBudgetToOthers() {
    val lorebook = book(
      "Book",
      filtered("Mira's long story", CharacterFilter(listOf(mira)), order = 200),
      filtered("Ada", CharacterFilter(listOf(ada)), order = 100),
    )

    val activation = activation(
      scan("Sam: hi"),
      lorebook,
      lore = Lore(budget = 8, cast = ChatCast.of(setOf(ada), emptySet())),
    )

    assertEquals(listOf("Ada"), activation.fired.map { it.content })
  }

  @Test
  fun theBudgetIsAQuarterOfThePromptBudgetRoundedAndNeverBelowOne() {
    assertEquals(listOf(1, 1, 25, 26), listOf(0, 2, 100, 102).map { LoreBudget.shareOf(it) { 0 }.tokens })
  }

  @Test
  fun deserialisingAnInconsistentStoredCharacterFilterNormalisesEmptiedInsteadOfThrowing() {
    val withId = Json.decodeFromString<CharacterFilter>("""{"characterIds":["$ada"],"emptied":true}""")
    val withTag = Json.decodeFromString<CharacterFilter>("""{"tags":["sailor"],"emptied":true}""")
    val withExclude = Json.decodeFromString<CharacterFilter>("""{"exclude":true,"emptied":true}""")
    val validEmptied = Json.decodeFromString<CharacterFilter>(Json.encodeToString(CharacterFilter(emptied = true)))

    assertEquals(CharacterFilter(characterIds = listOf(ada)), withId)
    assertEquals(CharacterFilter(tags = listOf("sailor")), withTag)
    assertEquals(CharacterFilter(exclude = true), withExclude)
    assertEquals(CharacterFilter(emptied = true), validEmptied)

    val failure = assertFailsWith<IllegalArgumentException> { CharacterFilter(tags = listOf("sailor"), emptied = true) }
    assertNotNull(failure.message)
  }
}

private val ada = Uuid.random()
private val mira = Uuid.random()
private val otherAda = Uuid.random()

private fun filtered(content: String, filter: CharacterFilter, order: Int = 100) =
  entry(content, LorebookEntryFields(constant = true, order = order, characterFilter = filter))

private fun firedWith(lorebook: AppliedLorebook, vararg chatCharacters: Uuid): List<String> =
  firedWith(lorebook, chatCharacters.toSet(), emptySet())

private fun firedWith(
  lorebook: AppliedLorebook,
  chatCharacters: Set<Uuid>,
  chatTags: Set<String> = emptySet(),
): List<String> = activation(
  scan("Sam: hi"),
  lorebook,
  lore = Lore(cast = ChatCast.of(chatCharacters, chatTags)),
).fired.map { it.content }
