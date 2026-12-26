package dev.marzahn.gloriana.ui.regexscripts

import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.MessageReceiveTransform
import dev.marzahn.gloriana.logic.chat.ReplyText
import dev.marzahn.gloriana.logic.regexscripts.RegexPlacement
import dev.marzahn.gloriana.logic.regexscripts.RegexTiming
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetReads
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import dev.marzahn.gloriana.logic.storage.IdFactory
import dev.marzahn.gloriana.ui.chats.ChatPageSource
import dev.marzahn.gloriana.ui.chats.ChatPageState
import dev.marzahn.gloriana.ui.chats.startedChat
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.MessageSwipe
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.MemoryKeychain
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class RegexSetBehaviorIntegrationTest {
  @Test
  fun editedAndSwitchedReplacementRunsOnNextMessageAndOnlyInAttachedChat() = runBlocking {
    val library = LiveLibrary.start(MemoryKeychain(), firstSetupShown = true)
    try {
      val koin = library.koin
      val ids: IdFactory = koin.get()
      val repository: RegexSetRepository = koin.get()
      val reads: RegexSetReads = koin.get()
      val chatRepository: ChatRepository = koin.get()
      val pipeline: MessagePipeline = koin.get()
      val chatEdits: ChatRegexSetEdits = koin.get()
      val viewModel: RegexSetViewModel = library.viewModel()

      val chatAId = library.startedChat(connected = false)
      val chatBId = library.startedChat(connected = false)
      val chatA = chatRepository.chat(chatAId).first()!!
      val chatB = chatRepository.chat(chatBId).first()!!

      val opening = Opening.fresh(ids)
      viewModel.show(NewRegexSetRoute(opening))
      viewModel.state.filterIsInstance<RegexSetPageState.Shown>().first()

      viewModel.on(RegexSetIntent.Edit(RegexSetEdit.SetName("Status formatting")))
      val replacementRoute = viewModel.addReplacement()!!
      val script = blankRegexScript(replacementRoute.scriptId).copy(
        scriptName = "Highlight status",
        findRegex = """/\[HP:(\d+)\]/g""",
        replaceString = "HP=$1",
        placement = listOf(RegexPlacement.AiOutput.code),
      ).withTiming(RegexTiming.Display)
      viewModel.on(RegexSetIntent.Edit(RegexSetEdit.SetScript(script)))
      viewModel.on(RegexSetIntent.Save)

      val savedSet = reads.observe(opening.id).first { it != null }!!
      assertEquals("Status formatting", savedSet.name)

      chatEdits.attach(chatA.id, savedSet)
      repository.observeForChat(chatA.id).first { sets -> sets.any { it.id == savedSet.id } }

      val raw = "Hero [HP:42]"
      val swipe = MessageSwipe(messageId = ids.newId(), swipeIndex = 0, text = raw)

      val renderedInA = assertIs<RenderedMessage.Rendered>(pipeline.render(swipe, chatA))
      val renderedInB = assertIs<RenderedMessage.Rendered>(pipeline.render(swipe, chatB))
      assertTrue("HP=42" in renderedInA.html)
      assertFalse("HP=42" in renderedInB.html)
      assertTrue("[HP:42]" in renderedInB.html)

      viewModel.show(RegexSetRoute(savedSet.id))
      viewModel.state.filterIsInstance<RegexSetPageState.Shown>().first { it.stored?.id == savedSet.id }
      val editedScript = script.copy(replaceString = "Health:$1")
      viewModel.on(RegexSetIntent.Edit(RegexSetEdit.SetScript(editedScript)))
      viewModel.on(RegexSetIntent.Save)
      reads.observe(savedSet.id).first { it?.scripts?.singleOrNull()?.replaceString == "Health:$1" }

      val nextSwipe = MessageSwipe(messageId = ids.newId(), swipeIndex = 0, text = raw)
      val renderedAfterEdit = assertIs<RenderedMessage.Rendered>(pipeline.render(nextSwipe, chatA))
      assertTrue("Health:42" in renderedAfterEdit.html)

      viewModel.on(RegexSetIntent.Edit(RegexSetEdit.SetScriptOn(script.id, on = false)))
      viewModel.on(RegexSetIntent.Save)
      reads.observe(savedSet.id).first { it?.scripts?.singleOrNull()?.disabled == true }

      val thirdSwipe = MessageSwipe(messageId = ids.newId(), swipeIndex = 0, text = raw)
      val renderedAfterOff = assertIs<RenderedMessage.Rendered>(pipeline.render(thirdSwipe, chatA))
      assertFalse("Health:42" in renderedAfterOff.html)
      assertTrue("[HP:42]" in renderedAfterOff.html)
    } finally {
      library.close()
    }
  }

  @Test
  fun editedReceiveReplacementAppliesToNextReplyAndPageSourceUpdatesAttachedSets() = runBlocking {
    val library = LiveLibrary.start(MemoryKeychain(), firstSetupShown = true)
    try {
      val koin = library.koin
      val ids: IdFactory = koin.get()
      val repository: RegexSetRepository = koin.get()
      val reads: RegexSetReads = koin.get()
      val receiveTransform: MessageReceiveTransform = koin.get()
      val pageSource: ChatPageSource = koin.get()
      val chatEdits: ChatRegexSetEdits = koin.get()
      val viewModel: RegexSetViewModel = library.viewModel()

      val chatId = library.startedChat(connected = false)
      val opening = Opening.fresh(ids)
      viewModel.show(NewRegexSetRoute(opening))
      viewModel.state.filterIsInstance<RegexSetPageState.Shown>().first()

      viewModel.on(RegexSetIntent.Edit(RegexSetEdit.SetName("Clean replies")))
      val replacementRoute = viewModel.addReplacement()!!
      val initialScript = blankRegexScript(replacementRoute.scriptId).copy(
        scriptName = "Strip OOC",
        findRegex = "/\\(OOC:[^)]*\\)/g",
        replaceString = "",
        placement = listOf(RegexPlacement.AiOutput.code),
      ).withTiming(RegexTiming.Receive)
      viewModel.on(RegexSetIntent.Edit(RegexSetEdit.SetScript(initialScript)))
      viewModel.on(RegexSetIntent.Save)

      val savedSet = reads.observe(opening.id).first { it != null }!!
      chatEdits.attach(chatId, savedSet)
      repository.observeForChat(chatId).first { sets -> sets.any { it.id == savedSet.id } }

      val beforeEdit = receiveTransform.transformReply(
        chatId = chatId,
        prefix = ReplyText("", ""),
        added = ReplyText("Hello (OOC: note)", ""),
      )
      assertEquals("Hello ", beforeEdit.reply.text)

      viewModel.show(RegexSetRoute(savedSet.id))
      viewModel.state.filterIsInstance<RegexSetPageState.Shown>().first { it.stored?.id == savedSet.id }
      val editedScript = initialScript.copy(replaceString = "[trimmed]")
      viewModel.on(RegexSetIntent.Edit(RegexSetEdit.SetScript(editedScript)))
      viewModel.on(RegexSetIntent.Save)
      reads.observe(savedSet.id).first { it?.scripts?.singleOrNull()?.replaceString == "[trimmed]" }

      val afterEdit = receiveTransform.transformReply(
        chatId = chatId,
        prefix = ReplyText("", ""),
        added = ReplyText("Hello (OOC: note)", ""),
      )
      assertEquals("Hello [trimmed]", afterEdit.reply.text)

      val shownPage = pageSource.of(chatId)
        .filterIsInstance<ChatPageState.Shown>()
        .first { page ->
          page.page.display.attachedRegexSets
            .singleOrNull()?.scripts?.singleOrNull()?.replaceString == "[trimmed]"
        }
      assertEquals(savedSet.id, shownPage.page.display.attachedRegexSets.single().id)
    } finally {
      library.close()
    }
  }

  @Test
  fun addReplacementAppendsBlankScriptToCopyAndEditsUpdateItInPlace() = runBlocking {
    val library = LiveLibrary.start(MemoryKeychain(), firstSetupShown = true)
    try {
      val koin = library.koin
      val ids: IdFactory = koin.get()
      val reads: RegexSetReads = koin.get()
      val viewModel: RegexSetViewModel = library.viewModel()

      val opening = Opening.fresh(ids)
      viewModel.show(NewRegexSetRoute(opening))
      viewModel.state.filterIsInstance<RegexSetPageState.Shown>().first()

      viewModel.on(RegexSetIntent.Edit(RegexSetEdit.SetName("Clean set")))
      val added = viewModel.addReplacement()!!
      val afterAdd = viewModel.state
        .filterIsInstance<RegexSetPageState.Shown>()
        .first { it.draft.scripts.any { script -> script.id == added.scriptId } }
      assertEquals(listOf(added.scriptId), afterAdd.draft.scripts.map { it.id })

      viewModel.on(RegexSetIntent.Edit(RegexSetEdit.DeleteScript(added.scriptId)))
      viewModel.state.filterIsInstance<RegexSetPageState.Shown>().first { it.draft.scripts.isEmpty() }

      viewModel.on(RegexSetIntent.Save)
      val saved = reads.observe(opening.id).first { it != null }!!
      assertEquals("Clean set", saved.name)
      assertEquals(emptyList(), saved.scripts)

      viewModel.show(RegexSetRoute(saved.id))
      val loaded = viewModel.state.filterIsInstance<RegexSetPageState.Shown>().first { it.stored?.id == saved.id }
      assertFalse(loaded.hasChanges)

      val secondAdded = viewModel.addReplacement()!!
      val afterSecondAdd = viewModel.state
        .filterIsInstance<RegexSetPageState.Shown>()
        .first { it.draft.scripts.any { script -> script.id == secondAdded.scriptId } }
      assertEquals(listOf(secondAdded.scriptId), afterSecondAdd.draft.scripts.map { it.id })
      assertTrue(afterSecondAdd.hasChanges)

      val edited = blankRegexScript(secondAdded.scriptId).copy(scriptName = "First", findRegex = "/a/g")
      viewModel.on(RegexSetIntent.Edit(RegexSetEdit.SetScript(edited)))
      val afterEdit = viewModel.state
        .filterIsInstance<RegexSetPageState.Shown>()
        .first { it.draft.scripts.singleOrNull()?.scriptName == "First" }
      assertEquals(listOf("First"), afterEdit.draft.scripts.map { it.scriptName })

      viewModel.on(RegexSetIntent.Edit(RegexSetEdit.SetScript(edited.copy(scriptName = "Updated"))))
      val afterUpdate = viewModel.state
        .filterIsInstance<RegexSetPageState.Shown>()
        .first { it.draft.scripts.singleOrNull()?.scriptName == "Updated" }
      assertEquals(listOf("Updated"), afterUpdate.draft.scripts.map { it.scriptName })
    } finally {
      library.close()
    }
  }
}
