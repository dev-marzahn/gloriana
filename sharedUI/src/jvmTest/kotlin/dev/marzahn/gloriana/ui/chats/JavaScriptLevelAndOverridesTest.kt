package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryChoice
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.characters.FileImportResult
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.chat.NewChat
import dev.marzahn.gloriana.logic.chat.StartChatResult
import dev.marzahn.gloriana.logic.generation.ReplyStartResult
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.logic.rendering.storage.ChatScriptsAllowed
import dev.marzahn.gloriana.logic.rendering.storage.RenderingTier
import dev.marzahn.gloriana.logic.rendering.storage.TierOverrideRepository
import dev.marzahn.gloriana.logic.settings.JavaScriptLevel
import dev.marzahn.gloriana.logic.settings.JavaScriptLevels
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.rendering.web.BlockedJavaScriptGate
import dev.marzahn.gloriana.ui.rendering.web.JavaScriptGate
import dev.marzahn.gloriana.ui.rendering.web.JavaScriptGateDecision
import dev.marzahn.gloriana.ui.rendering.web.JavaScriptGateStatus
import dev.marzahn.gloriana.ui.rendering.web.isAllowedOrFalse
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebCoordinator
import dev.marzahn.gloriana.ui.rendering.web.snapshots.JavaScriptPolicy
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotBitmap
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import dev.marzahn.gloriana.ui.rendering.web.snapshots.WebScriptStatus
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.chat_override_not_saved
import dev.marzahn.gloriana.ui.resources.chat_scripts_not_saved
import dev.marzahn.gloriana.ui.resources.chat_settings
import dev.marzahn.gloriana.ui.resources.chat_settings_display
import dev.marzahn.gloriana.ui.resources.draw_as_native_for_message
import dev.marzahn.gloriana.ui.resources.draw_as_web_same_as_chat
import dev.marzahn.gloriana.ui.resources.draw_message_same_as_chat
import dev.marzahn.gloriana.ui.resources.draw_messages
import dev.marzahn.gloriana.ui.resources.draw_tier_native
import dev.marzahn.gloriana.ui.resources.draw_tier_web
import dev.marzahn.gloriana.ui.resources.message_draw_as
import dev.marzahn.gloriana.ui.resources.message_more
import dev.marzahn.gloriana.ui.resources.run_scripts_in_chat
import dev.marzahn.gloriana.ui.resources.scripts_in_this_chat
import dev.marzahn.gloriana.ui.resources.scripts_in_this_chat_ask
import dev.marzahn.gloriana.ui.resources.scripts_in_this_chat_running
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.allRenderedTexts
import dev.marzahn.gloriana.ui.testing.tap
import dev.marzahn.gloriana.ui.testing.text
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L

private const val JS_FIXTURE =
  "<div id=\"js-panel\"><h3>Signal Counter</h3><p>Bells rung: <span id=\"bell-count\">0</span></p></div>" +
    "<script>document.getElementById('bell-count').textContent='1';</script>"

private const val NATIVE_FIXTURE = "The lantern glows steady."

private fun jsonString(text: String): String =
  "\"${text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")}\""

private enum class ScriptsLine { Hidden, Asks, Running }

private class RecordingSnapshotRenderer : SnapshotRenderer {
  val requests = mutableListOf<SnapshotRequest>()

  override suspend fun render(request: SnapshotRequest): SnapshotResult {
    requests += request
    val width = request.environment.widthPx
    val height = if (request.javaScriptRequested) 168 else 96
    return SnapshotResult.Ready(SnapshotBitmap(ImageBitmap(width, height), width, height, height))
  }
}

@OptIn(ExperimentalTestApi::class)
class JavaScriptLevelAndOverridesTest {
  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    try {
      waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    } catch (timeout: ComposeTimeoutException) {
      throw AssertionError("never appeared: ${matcher.description}; shown: ${allRenderedTexts()}", timeout)
    }
  }

  private fun ComposeUiTest.drawsAsText(fragment: String): Boolean = allRenderedTexts().any { fragment in it }

  private fun ComposeUiTest.shows(text: String): Boolean = onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

  private fun ComposeUiTest.scriptsLine(): ScriptsLine = when {
    shows(text(Res.string.scripts_in_this_chat_running)) -> ScriptsLine.Running
    shows(text(Res.string.scripts_in_this_chat_ask)) -> ScriptsLine.Asks
    else -> ScriptsLine.Hidden
  }

  private fun ComposeUiTest.awaitScriptsLine(expected: ScriptsLine) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { scriptsLine() == expected }
  }

  private fun ComposeUiTest.closePanel() {
    onRoot().performTouchInput { click(Offset(width * 0.5f, centerY)) }
    waitForIdle()
  }

  private fun ComposeUiTest.closeMenu() {
    onAllNodes(isRoot()).onLast().performTouchInput { click(Offset(2f, 2f)) }
    waitUntil(timeoutMillis = WAIT_MILLIS) { !shows(text(Res.string.message_draw_as)) }
  }

  private fun ComposeUiTest.openSettings() {
    tap(hasContentDescription(text(Res.string.chat_settings)))
    waitFor(hasText(text(Res.string.draw_messages)))
  }

  private fun ComposeUiTest.runOffered(): Boolean {
    tap(hasContentDescription(text(Res.string.message_more)))
    waitFor(hasText(text(Res.string.message_draw_as)))
    val offered = shows(text(Res.string.run_scripts_in_chat))
    closeMenu()
    return offered
  }

  private fun ComposeUiTest.awaitSnapshot(running: Boolean) {
    val message = hasContentDescription("Signal Counter", substring = true)
    val height = if (running) 168 else 96
    waitForIdle()
    waitUntil(timeoutMillis = WAIT_MILLIS) {
      onAllNodes(message, useUnmergedTree = true).fetchSemanticsNodes().any { it.size.height == height }
    }
  }

  private fun ComposeUiTest.assertDisplayed(line: ScriptsLine, runOffered: Boolean) {
    openSettings()
    awaitScriptsLine(line)
    closePanel()
    assertEquals(runOffered, runOffered())
  }

  private fun radio(label: String) =
    hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)

  private fun LiveLibrary.createChatWithGreeting(name: String, greeting: String): Pair<Uuid, Uuid> = runBlocking {
    val characters = koin.get<CharacterRepository>()
    val chats = koin.get<ChatRepository>()
    val connection = connections().firstOrNull() ?: created("Local", baseUrl = UNREACHABLE)
    val cardJson = """{"spec": "chara_card_v2", "spec_version": "2.0", "data": {"name": ${jsonString(name)}, """ +
      """"first_mes": ${jsonString(greeting)}}}"""
    val file = DesktopPickedFile(Files.createTempFile("card", ".json").apply { writeText(cardJson) })
    val keepBoth = AlreadyInLibraryQuestion { AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Copy) }
    val characterId = assertIs<FileImportResult.Imported>(characters.import(listOf(file), keepBoth).single()).id
    val chatId = assertIs<StartChatResult.Started>(
      chats.start(
        NewChat(
          characterId = characterId,
          personaId = defaultPersona().id,
          presetId = defaultPreset().id,
          connectionId = connection.id,
        ),
      ),
    ).chatId
    val greetingId = chats.messages(chatId).first().single().id
    chatId to greetingId
  }

  private fun ComposeUiTest.openChat(library: LiveLibrary, title: String) {
    setContent { library.Show { App() } }
    waitFor(hasText(title))
    tap(hasText(title))
  }

  @Test
  fun webTierDisplayPolicyCapsEveryLevelBehindThePlatformGate() {
    assertEquals(
      WebScriptStatus.ScriptsOff,
      JavaScriptPolicy(JavaScriptLevel.Off, chatScriptsAllowed = true, gateAllowed = true).scriptStatus(true),
    )
    assertFalse(
      JavaScriptPolicy(JavaScriptLevel.Off, chatScriptsAllowed = true, gateAllowed = true).requestsJavaScript(true),
    )

    val gateBlockedEverywhere =
      JavaScriptPolicy(JavaScriptLevel.Everywhere, chatScriptsAllowed = true, gateAllowed = false)
    assertEquals(WebScriptStatus.GateBlocked, gateBlockedEverywhere.scriptStatus(true))
    assertFalse(gateBlockedEverywhere.requestsJavaScript(true))

    val gateBlockedMiddle =
      JavaScriptPolicy(JavaScriptLevel.ChatAfterFirstScript, chatScriptsAllowed = false, gateAllowed = false)
    assertEquals(WebScriptStatus.GateBlocked, gateBlockedMiddle.scriptStatus(true))
    assertFalse(gateBlockedMiddle.requestsJavaScript(true))

    val askFirst =
      JavaScriptPolicy(JavaScriptLevel.ChatAfterFirstScript, chatScriptsAllowed = false, gateAllowed = true)
    assertEquals(WebScriptStatus.AskToRun, askFirst.scriptStatus(true))
    assertFalse(askFirst.requestsJavaScript(true))

    val allowedInChat =
      JavaScriptPolicy(JavaScriptLevel.ChatAfterFirstScript, chatScriptsAllowed = true, gateAllowed = true)
    assertEquals(WebScriptStatus.AllowedOrNone, allowedInChat.scriptStatus(true))
    assertTrue(allowedInChat.requestsJavaScript(true))

    val everywhere =
      JavaScriptPolicy(JavaScriptLevel.Everywhere, chatScriptsAllowed = false, gateAllowed = true)
    assertEquals(WebScriptStatus.AllowedOrNone, everywhere.scriptStatus(true))
    assertTrue(everywhere.requestsJavaScript(true))

    assertEquals(WebScriptStatus.AllowedOrNone, gateBlockedEverywhere.scriptStatus(false))
    assertFalse(gateBlockedEverywhere.requestsJavaScript(false))

    assertEquals(JavaScriptGateStatus.UnsupportedFeatures, runBlocking { BlockedJavaScriptGate.evaluate().status })
    assertFalse(runBlocking { BlockedJavaScriptGate.isAllowedOrFalse() })
    val throwingGate = object : JavaScriptGate {
      override suspend fun evaluate(): JavaScriptGateDecision = error("gate probe crashed")
    }
    assertFalse(runBlocking { throwingGate.isAllowedOrFalse() })
  }

  @HeavyUi
  @Test
  fun eachJavaScriptLevelBehavesAsWrittenOnAJavaScriptFixture() = LiveLibrary.use { library ->
    val renderer = RecordingSnapshotRenderer()
    library.snapshotRenderer = renderer
    val (chatId, _) = library.createChatWithGreeting("Signal Keeper", JS_FIXTURE)
    val levels = library.koin.get<JavaScriptLevels>()
    val scriptsAllowed = library.koin.get<ChatScriptsAllowed>()

    runComposeUiTest {
      openChat(library, "Signal Keeper")

      awaitSnapshot(running = false)
      assertDisplayed(ScriptsLine.Hidden, runOffered = false)

      runBlocking { levels.choose(JavaScriptLevel.ChatAfterFirstScript) }
      assertDisplayed(ScriptsLine.Asks, runOffered = true)
      awaitSnapshot(running = false)
      waitFor(hasContentDescription(text(Res.string.message_more)))
      tap(hasContentDescription(text(Res.string.message_more)))
      waitFor(hasText(text(Res.string.run_scripts_in_chat)))
      assertEquals(
        onNode(hasText(text(Res.string.message_draw_as)) and hasClickAction()).getBoundsInRoot().bottom,
        onNode(hasText(text(Res.string.run_scripts_in_chat)) and hasClickAction()).getBoundsInRoot().top,
      )

      tap(hasText(text(Res.string.run_scripts_in_chat)))
      assertDisplayed(ScriptsLine.Running, runOffered = false)
      awaitSnapshot(running = true)
      assertTrue(runBlocking { scriptsAllowed.isAllowed(chatId) })

      openSettings()
      tap(hasText(text(Res.string.scripts_in_this_chat)))
      awaitScriptsLine(ScriptsLine.Asks)
      closePanel()
      assertFalse(runBlocking { scriptsAllowed.isAllowed(chatId) })
      assertTrue(runOffered())
      awaitSnapshot(running = false)
      val cachedCount = renderer.requests.size

      runBlocking { levels.choose(JavaScriptLevel.Everywhere) }
      assertDisplayed(ScriptsLine.Hidden, runOffered = false)
      awaitSnapshot(running = true)

      runBlocking { levels.choose(JavaScriptLevel.Off) }
      assertDisplayed(ScriptsLine.Hidden, runOffered = false)
      awaitSnapshot(running = false)

      runBlocking { levels.choose(JavaScriptLevel.ChatAfterFirstScript) }
      assertDisplayed(ScriptsLine.Asks, runOffered = true)
      awaitSnapshot(running = false)
      assertEquals(cachedCount, renderer.requests.size)
    }
  }

  @HeavyUi
  @Test
  fun failingTheGateKeepsJavaScriptOffEvenWhenSetToEverywhere() = LiveLibrary.use { library ->
    val renderer = RecordingSnapshotRenderer()
    library.snapshotRenderer = renderer
    library.javaScriptGateStatus = JavaScriptGateStatus.ProbeFailed
    library.createChatWithGreeting("Gated Keeper", JS_FIXTURE)
    runBlocking { library.koin.get<JavaScriptLevels>().choose(JavaScriptLevel.Everywhere) }

    runComposeUiTest {
      openChat(library, "Gated Keeper")

      waitUntil(timeoutMillis = WAIT_MILLIS) { renderer.requests.isNotEmpty() }
      waitForIdle()
      assertEquals(false, renderer.requests.last().javaScriptRequested)
    }
  }

  @HeavyUi
  @Test
  fun overridingAMessageThenTheChatRedrawsBothAndTheMessageOverrideWins() = LiveLibrary.use { library ->
    val renderer = RecordingSnapshotRenderer()
    library.snapshotRenderer = renderer
    val (chatId, webMessageId) = library.createChatWithGreeting("Harbour", JS_FIXTURE)
    val replies = library.koin.get<ReplyWriter>()
    val chats = library.koin.get<ChatRepository>()
    runBlocking {
      assertIs<ReplyStartResult.Started>(replies.send(chatId, NATIVE_FIXTURE))
      replies.stop(chatId)
      replies.replies.first { chatId !in it }
    }
    val userMessageId = runBlocking { chats.messages(chatId).first()[1].id }
    val overrides = library.koin.get<TierOverrideRepository>()

    runComposeUiTest {
      openChat(library, "Harbour")

      waitUntil(timeoutMillis = WAIT_MILLIS) { renderer.requests.any { "Signal Counter" in it.page.html } }

      tap(hasContentDescription(text(Res.string.message_more)))
      waitFor(hasText(text(Res.string.message_draw_as)))
      onNodeWithText(text(Res.string.draw_as_web_same_as_chat)).assertExists()
      tap(hasText(text(Res.string.message_draw_as)))
      waitFor(radio(text(Res.string.draw_tier_native)))
      tap(radio(text(Res.string.draw_tier_native)))

      waitUntil(timeoutMillis = WAIT_MILLIS) { drawsAsText("Signal Counter") }
      assertEquals(RenderingTier.Native, runBlocking { overrides.messageOverride(webMessageId) })

      tap(hasContentDescription(text(Res.string.chat_settings)))
      waitFor(hasText(text(Res.string.draw_messages)))
      tap(hasText(text(Res.string.draw_messages)))
      waitFor(radio(text(Res.string.draw_tier_web)))
      tap(radio(text(Res.string.draw_tier_web)))

      waitUntil(timeoutMillis = WAIT_MILLIS) { renderer.requests.any { NATIVE_FIXTURE in it.page.html } }
      assertEquals(RenderingTier.Web, runBlocking { overrides.chatOverride(chatId) })
      assertTrue(drawsAsText("Signal Counter"))
      assertEquals(null, runBlocking { overrides.messageOverride(userMessageId) })

      onRoot().performTouchInput { click(Offset(width * 0.5f, centerY)) }
      waitForIdle()

      tap(hasContentDescription(text(Res.string.message_more)))
      waitFor(hasText(text(Res.string.message_draw_as)))
      onNode(hasText(text(Res.string.message_draw_as)) and hasClickAction())
        .assert(hasText(text(Res.string.draw_as_native_for_message)))
      tap(hasText(text(Res.string.message_draw_as)))
      waitFor(radio(text(Res.string.draw_message_same_as_chat)))
      tap(radio(text(Res.string.draw_message_same_as_chat)))

      waitUntil(timeoutMillis = WAIT_MILLIS) { !drawsAsText("Signal Counter") }
      assertEquals(null, runBlocking { overrides.messageOverride(webMessageId) })
    }
  }

  @HeavyUi
  @Test
  fun failingChatOverrideOrScriptsWriteShowsFailureNote() = LiveLibrary.use { library ->
    val renderer = RecordingSnapshotRenderer()
    library.snapshotRenderer = renderer
    library.createChatWithGreeting("Failing Display", JS_FIXTURE)
    runBlocking { library.koin.get<JavaScriptLevels>().choose(JavaScriptLevel.ChatAfterFirstScript) }
    library.refuseChangesTo("chat_scripts_allowed")

    runComposeUiTest {
      openChat(library, "Failing Display")

      waitUntil(timeoutMillis = WAIT_MILLIS) { renderer.requests.isNotEmpty() }
      tap(hasContentDescription(text(Res.string.message_more)))
      waitFor(hasText(text(Res.string.run_scripts_in_chat)))
      tap(hasText(text(Res.string.run_scripts_in_chat)))
      waitFor(hasText(text(Res.string.chat_scripts_not_saved), substring = true))
      waitForIdle()
      assertNull(library.koin.get<LiveWebCoordinator>().awaitingScripts.value)

      library.allowChangesAgain()
      library.refuseChangesTo("chat_tier_overrides")

      tap(hasContentDescription(text(Res.string.chat_settings)))
      waitFor(hasText(text(Res.string.draw_messages)))
      tap(hasText(text(Res.string.draw_messages)))
      waitFor(radio(text(Res.string.draw_tier_web)))
      tap(radio(text(Res.string.draw_tier_web)))

      waitFor(hasText(text(Res.string.chat_override_not_saved), substring = true))
    }
  }

  @HeavyUi
  @Test
  fun chatSettingsPanelLeavesARegexSlotAndShowsDisplayOnDeletedCharacterChats() = runComposeUiTest {
    val activePage = testChatPage(
      title = "Kept Chat",
      characterName = "Mira",
      connectionId = null,
      logs = KeptLogs.Unknown,
    )
    var subpage by mutableStateOf<PanelSubpage?>(null)
    val slot = object : ChatRegexPanelSlot.Attached {
      @Composable
      override fun Row(page: ChatPage, onOpen: () -> Unit) {
        Text("Regex sets")
        androidx.compose.material3.TextButton(onClick = onOpen) { Text("Open regex") }
      }

      @Composable
      override fun ColumnScope.ListPage(page: ChatPage, onBack: () -> Unit, onAttach: () -> Unit) {
        Text("Regex list page")
      }

      @Composable
      override fun ColumnScope.AttachPage(page: ChatPage, onBack: () -> Unit) {
        Text("Regex attach page")
      }
    }
    var page by mutableStateOf(activePage)
    val actions = testPanelActions(onShow = { subpage = it })
    setContent {
      GlorianaTheme(WidthClass.of(400.dp)) {
        Column {
          ChatSettingsPanel(page, subpage, rememberChatTimes(), actions, regexSlot = slot)
        }
      }
    }

    onNodeWithText("Regex sets").assertExists()
    onNodeWithText(text(Res.string.chat_settings_display)).assertExists()
    onNodeWithText("Open regex").performClick()
    onNodeWithText("Regex list page").assertExists()

    subpage = null
    page = testChatPage(
      chatId = activePage.chat.id,
      title = "Kept Chat",
      connectionId = null,
      speaker = ChatSpeaker.Deleted,
      logs = KeptLogs.Unknown,
    )
    onNodeWithText(text(Res.string.chat_settings_display)).assertExists()
    onAllNodes(hasText("Regex sets")).fetchSemanticsNodes().let { assertEquals(0, it.size) }
  }
}
