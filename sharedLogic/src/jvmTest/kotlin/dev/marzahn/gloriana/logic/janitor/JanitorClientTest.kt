package dev.marzahn.gloriana.logic.janitor

import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryChoice
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.characters.CardFormat
import dev.marzahn.gloriana.logic.characters.FileImportResult
import dev.marzahn.gloriana.logic.characters.kept
import dev.marzahn.gloriana.logic.debug.DebugHooks
import dev.marzahn.gloriana.logic.debug.DebugSetting
import dev.marzahn.gloriana.logic.debug.DebugSignal
import dev.marzahn.gloriana.logic.debug.DebugSwitch
import dev.marzahn.gloriana.logic.debug.DebugSwitches
import dev.marzahn.gloriana.logic.debug.DebuggableBuild
import dev.marzahn.gloriana.logic.files.InMemoryPickedFile
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.LorebookLibrary
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.testing.LocalHttpStubServer
import dev.marzahn.gloriana.logic.testing.RecordedFallbacks
import dev.marzahn.gloriana.logic.testing.StubHttpResponse
import dev.marzahn.gloriana.stubhost.startStubHost
import io.ktor.http.Url
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import java.net.ServerSocket
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

class JanitorClientTest {
  @TempDir
  lateinit var directory: Path

  private lateinit var lorebooks: LorebookLibrary

  @BeforeEach
  fun open() {
    lorebooks = LorebookLibrary(directory)
  }

  @AfterEach
  fun close() = lorebooks.close()

  @Test
  fun allFourListsAndSearchReturnPagesAgainstFixtures() = runTest {
    val recordedPage = janitorFixture("list_popular_page1.json")
    LocalHttpStubServer { req ->
      when {
        req.path == "/hampter/characters" && req.query?.contains("page=295&") == true ->
          StubHttpResponse.json(syntheticFullPage(page = 295, filteredTotal = 10_000, paginationLimit = 10_000))
        req.path == "/hampter/characters" && req.query?.contains("page=2&") == true ->
          StubHttpResponse.json(syntheticFullPage(page = 2, filteredTotal = 10_000, paginationLimit = 10_000))
        req.path == "/hampter/characters" && req.query?.contains("page=1&") == true ->
          StubHttpResponse.json(recordedPage)
        else -> StubHttpResponse.json("""{"error":"unexpected"}""", status = 404)
      }
    }.use { server ->
      val signedOut = JanitorSessionProvider { JanitorSessionLookup.SignedOut }
      val signedOutClient = newClient(server.baseUrl, server.baseUrl, signedOut)
      val publicLists = listOf(
        JanitorList.Trending24h,
        JanitorList.TrendingWeek,
        JanitorList.Popular,
        JanitorList.ExploreAll,
      )
      for (list in publicLists) {
        val page = assertIs<JanitorOutcome.Success<JanitorPage>>(signedOutClient.list(list, page = 1)).value
        assertEquals(1, page.page)
        assertEquals(2, page.items.size)
        assertEquals("Willson Wáng", page.items[0].name)
        assertEquals("Shxou_Huang", page.items[0].creatorName)
        val expectedAvatar = "${server.baseUrl}/bot-avatars/6be9660b-554d-4f54-ab72-f3aecdc93b1a.jpg?width=400"
        assertEquals(expectedAvatar, page.items[0].avatarUrl)
        assertFalse(page.hasMore)
      }
      val sentQueries = server.recorded.mapNotNull { it.query }
      assertTrue(sentQueries.any { "sort=trending24" in it && "mode=all" in it })
      assertTrue(sentQueries.any { "sort=trending" in it && "mode=all" in it })
      assertTrue(sentQueries.any { "sort=popular" in it && "mode=all" in it })
      assertTrue(sentQueries.any { "sort=latest" in it && "mode=all" in it })
      assertTrue(server.recorded.all { it.authorization == null })

      val page2Denied = assertIs<JanitorOutcome.Failed>(signedOutClient.list(JanitorList.Popular, page = 2))
      val searchDenied = assertIs<JanitorOutcome.Failed>(signedOutClient.search("prince", page = 1))
      assertEquals(JanitorFailure.NeedsSignIn, page2Denied.failure)
      assertEquals(JanitorFailure.NeedsSignIn, searchDenied.failure)

      val signedInClient = newClient(server.baseUrl, server.baseUrl, signedInProvider("jwt-token-123"))
      val page2 = assertIs<JanitorOutcome.Success<JanitorPage>>(
        signedInClient.list(JanitorList.Popular, page = 2),
      ).value
      assertEquals(34, page2.items.size)
      assertTrue(page2.hasMore)

      val page295 = assertIs<JanitorOutcome.Success<JanitorPage>>(
        signedInClient.list(JanitorList.Popular, page = 295),
      ).value
      assertFalse(page295.hasMore)

      val searchPage = assertIs<JanitorOutcome.Success<JanitorPage>>(signedInClient.search("Cold Prince", 1)).value
      assertEquals(2, searchPage.items.size)
      val searchReq = server.recorded.last()
      val searchQuery = searchReq.query.orEmpty()
      assertEquals("Bearer jwt-token-123", searchReq.authorization)
      assertTrue(searchQuery.contains("sort=relevance"))
      assertTrue(searchQuery.contains("search=Cold+Prince"))
    }
  }

  @Test
  fun invalidPageThrowsIllegalArgumentException() = runTest {
    val client = newClient("http://127.0.0.1:1", "http://127.0.0.1:1", signedInProvider("jwt"))
    assertFailsWith<IllegalArgumentException> { client.list(JanitorList.Popular, page = 0) }
    assertFailsWith<IllegalArgumentException> { client.list(JanitorList.Popular, page = -2) }
    assertFailsWith<IllegalArgumentException> { client.search("prince", page = 0) }
  }

  @Test
  fun previewReportsHiddenDefinitionAndCustomTagsFromCharacterDetail() = runTest {
    LocalHttpStubServer { req ->
      when (req.path) {
        "/hampter/characters/b2d5e572-da25-4156-91e6-c20fbdfe1aa7" ->
          StubHttpResponse.json(janitorFixture("card_public_sfw.json"))
        "/hampter/characters/0d97bea1-eb06-4093-a470-c7945d14a58a" ->
          StubHttpResponse.json(janitorFixture("card_hidden_def.json"))
        "/hampter/characters/77c2b246-7751-4fc0-a990-e86d43ed11ca" ->
          StubHttpResponse.json(janitorFixture("card_public_custom_tags.json"))
        else -> StubHttpResponse.json("{}", status = 404)
      }
    }.use { server ->
      val signedOut = JanitorSessionProvider { JanitorSessionLookup.SignedOut }
      val client = newClient(server.baseUrl, server.baseUrl, signedOut)
      val publicPreview = assertIs<JanitorOutcome.Success<JanitorPreview>>(
        client.fetchPreview("b2d5e572-da25-4156-91e6-c20fbdfe1aa7"),
      ).value
      assertFalse(publicPreview.definitionHidden)
      assertEquals("Ayato Hiroshi | Cold Prince", publicPreview.name)

      val hiddenPreview = assertIs<JanitorOutcome.Success<JanitorPreview>>(
        client.fetchPreview("0d97bea1-eb06-4093-a470-c7945d14a58a"),
      ).value
      assertTrue(hiddenPreview.definitionHidden)
      assertTrue(hiddenPreview.allowProxy)

      val customTagsPreview = assertIs<JanitorOutcome.Success<JanitorPreview>>(
        client.fetchPreview("77c2b246-7751-4fc0-a990-e86d43ed11ca"),
      ).value
      assertFalse(customTagsPreview.definitionHidden)
      assertEquals(listOf("👨 Male", "🧑‍🎨 OC", "📚 Fictional", "❤️‍🩹 Fluff", "singledad"), customTagsPreview.tags)

      val customTagsDto = janitorJson.decodeFromString(
        JanitorCharacterDto.serializer(),
        janitorFixture("card_public_custom_tags.json"),
      )
      val expectedCustomTagsExport = janitorJson.parseToJsonElement(
        janitorFixture("userscript_export_public_custom_tags.json"),
      )
      assertEquals(expectedCustomTagsExport, buildCharacterCardJson(customTagsDto))
    }
  }

  @Test
  fun publicCardImportsMatchingUserscriptExportFixtureAndDuplicateDetection() = runTest {
    val cardId = "77c2b246-7751-4fc0-a990-e86d43ed11ca"
    val avatarBytes = minimalPngBytes()
    val userscriptExportText = janitorFixture("userscript_export_public_with_definition.json")
    val expectedUserscriptJson = janitorJson.parseToJsonElement(userscriptExportText)

    LocalHttpStubServer { req ->
      when (req.path) {
        "/hampter/characters/$cardId" -> StubHttpResponse.json(janitorFixture("card_public_with_definition.json"))
        "/bot-avatars/kOFx4d4-uHk-ENQnvfxZL.webp" -> StubHttpResponse.bytes(avatarBytes, "image/webp")
        else -> StubHttpResponse.json("{}", status = 404)
      }
    }.use { server ->
      val client = newClient(server.baseUrl, server.baseUrl, signedInProvider("jwt-import-secret"))
      val fetched = assertIs<JanitorOutcome.Success<JanitorFetchedCard>>(client.fetchCard(cardId)).value
      val actualCardJson = janitorJson.parseToJsonElement(fetched.cardJson.decodeToString())
      assertEquals(expectedUserscriptJson, actualCardJson)

      var duplicateAsked = false
      val outcome = client.importCard(
        id = cardId,
        alreadyInLibrary = AlreadyInLibraryQuestion {
          duplicateAsked = true
          AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Cancel)
        },
      )
      val completed = assertIs<JanitorImportOutcome.Completed>(outcome)
      assertFalse(completed.leftoverChatOnAccount)
      assertFalse(duplicateAsked)
      val importedFromJanitor = assertIs<FileImportResult.Imported>(completed.result)
      val storedFromJanitor = lorebooks.chats.characters.character(importedFromJanitor.id)

      val importedFromUserscript = assertIs<FileImportResult.Imported>(
        lorebooks.chats.characters.repository.import(
          files = listOf(InMemoryPickedFile("userscript.json", userscriptExportText.encodeToByteArray())),
          alreadyInLibrary = copyAnswer,
        ).single(),
      )
      val storedFromUserscript = lorebooks.chats.characters.character(importedFromUserscript.id)

      assertEquals(storedFromUserscript.fields, storedFromJanitor.fields)
      assertEquals(storedFromUserscript.kept.tags, storedFromJanitor.kept.tags)
      assertNotNull(storedFromJanitor.avatar)

      val avatarReq = server.recorded.first { it.path.startsWith("/bot-avatars/") }
      assertNull(avatarReq.authorization)

      val second = client.importCard(
        id = cardId,
        alreadyInLibrary = AlreadyInLibraryQuestion {
          duplicateAsked = true
          AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Cancel)
        },
      )
      assertTrue(duplicateAsked)
      assertIs<FileImportResult.LeftOut>(assertIs<JanitorImportOutcome.Completed>(second).result)
    }
  }

  @Test
  fun avatarFetchRejectsHtmlCheckPageAndNonImageBodies() = runTest {
    val cardId = "77c2b246-7751-4fc0-a990-e86d43ed11ca"
    var avatarResponse = StubHttpResponse.html(
      "<!DOCTYPE html><html><body>Cloudflare check</body></html>",
      status = 200,
    )
    LocalHttpStubServer { req ->
      when (req.path) {
        "/hampter/characters/$cardId" -> StubHttpResponse.json(janitorFixture("card_public_with_definition.json"))
        "/bot-avatars/kOFx4d4-uHk-ENQnvfxZL.webp" -> avatarResponse
        else -> StubHttpResponse.json("{}", status = 404)
      }
    }.use { server ->
      val client = newClient(server.baseUrl, server.baseUrl, signedInProvider("jwt-avatar"))
      val htmlAvatarCard = assertIs<JanitorOutcome.Success<JanitorFetchedCard>>(client.fetchCard(cardId)).value
      assertNull(htmlAvatarCard.avatar)

      avatarResponse = StubHttpResponse.json("""{"error":"not found"}""", status = 404)
      val missingAvatarCard = assertIs<JanitorOutcome.Success<JanitorFetchedCard>>(client.fetchCard(cardId)).value
      assertNull(missingAvatarCard.avatar)

      avatarResponse = StubHttpResponse.bytes(
        "<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>".encodeToByteArray(),
        "image/svg+xml",
      )
      val svgAvatarCard = assertIs<JanitorOutcome.Success<JanitorFetchedCard>>(client.fetchCard(cardId)).value
      assertNull(svgAvatarCard.avatar)

      avatarResponse = StubHttpResponse.bytes("not a real png body".encodeToByteArray(), "image/png")
      val fakePngAvatarCard = assertIs<JanitorOutcome.Success<JanitorFetchedCard>>(client.fetchCard(cardId)).value
      assertNull(fakePngAvatarCard.avatar)

      avatarResponse = StubHttpResponse.bytes(minimalPngBytes(), "image/png")
      val validAvatarCard = assertIs<JanitorOutcome.Success<JanitorFetchedCard>>(client.fetchCard(cardId)).value
      assertNotNull(validAvatarCard.avatar)
    }
  }

  @Test
  fun cardWithAttachedLorebookImportsAndEmbedsPublicBookOnly() = runTest {
    val cardId = "b2d5e572-da25-4156-91e6-c20fbdfe1aa7"
    LocalHttpStubServer { req ->
      when (req.path) {
        "/hampter/characters/$cardId" -> StubHttpResponse.json(janitorFixture("card_public_with_lorebook.json"))
        "/hampter/script/script-lb-public" -> StubHttpResponse.json(janitorFixture("script_lorebook_public.json"))
        "/hampter/script/script-lb-closed-code" ->
          StubHttpResponse.json(janitorFixture("script_lorebook_private_code.json"))
        "/bot-avatars/4cbdb987-a175-41ef-be16-8179277c59c3.jpeg" ->
          StubHttpResponse.bytes(minimalPngBytes(), "image/jpeg")
        else -> StubHttpResponse.json("{}", status = 404)
      }
    }.use { server ->
      val client = newClient(server.baseUrl, server.baseUrl, signedInProvider("jwt-lore"))
      val outcome = client.importCard(cardId, copyAnswer)
      val imported = assertIs<FileImportResult.Imported>(assertIs<JanitorImportOutcome.Completed>(outcome).result)
      val attached = lorebooks.chats.characters.attachedLorebooks(imported.id)
      assertEquals(1, attached.size)
      val book = attached.single()
      assertEquals("Seiran Academy Lore", book.name)
      assertEquals(2, book.entries.size)
      assertEquals(EntryPosition.BeforeCharacter, book.entries[0].fields.position)
      assertTrue(book.entries[0].fields.constant)
      assertEquals(listOf("academy", "seiran"), book.entries[0].fields.keys)
      assertEquals(4, book.entries[0].fields.depth)
      assertEquals(EntryPosition.AfterCharacter, book.entries[1].fields.position)
      assertTrue(book.entries[1].fields.caseSensitive == true)
      assertEquals(listOf("president"), book.entries[1].fields.secondaryKeys)

      assertFalse(server.recorded.any { it.path.contains("script-lb-private") })
      assertFalse(server.recorded.any { it.path.contains("script-other") })

      val (_, exportedJson) = lorebooks.chats.characters.export(imported.id, CardFormat.Json)
      val exportedBook = janitorJson.parseToJsonElement(exportedJson.decodeToString())
        .jsonObject["data"]?.jsonObject?.get("character_book")?.jsonObject
      assertNotNull(exportedBook)
      assertEquals("Seiran Academy Lore", exportedBook["name"]?.jsonPrimitive?.content)
    }
  }

  @Test
  fun offlineErrorStatusAndUnreadableFailWithTypedReasonAndStoreNothing() = runTest {
    val closedPort = ServerSocket(0).use { it.localPort }
    val deadUrl = "http://127.0.0.1:$closedPort"
    val offlineClient = newClient(deadUrl, deadUrl, signedInProvider("jwt"))
    val offlineList = assertIs<JanitorOutcome.Failed>(offlineClient.list(JanitorList.Popular))
    assertEquals(JanitorFailure.Offline, offlineList.failure)
    val offlineImport = assertIs<JanitorImportOutcome.Failed>(offlineClient.importCard("any-id", copyAnswer))
    assertEquals(JanitorFailure.Offline, offlineImport.failure)

    val secretToken = "super-secret-jwt-999"
    LocalHttpStubServer { req ->
      when (req.path) {
        "/hampter/characters/err500" -> StubHttpResponse.json("""{"error":"bad $secretToken"}""", status = 500)
        "/hampter/characters/html403" -> StubHttpResponse.html("<!DOCTYPE html><html><body>Check</body></html>", 403)
        "/hampter/characters/html200" -> StubHttpResponse.html("<html><body>Unexpected page</body></html>", 200)
        "/hampter/characters/badjson" -> StubHttpResponse.json("""{"not":"a character"}""", status = 200)
        else -> StubHttpResponse.json("""{"message":"Unauthorized"}""", status = 401)
      }
    }.use { server ->
      val client = newClient(server.baseUrl, server.baseUrl, signedInProvider(secretToken))
      val err500 = assertIs<JanitorImportOutcome.Failed>(client.importCard("err500", copyAnswer)).failure
      val hostErr = assertIs<JanitorFailure.HostError>(err500)
      assertEquals(500, hostErr.status)
      assertFalse(secretToken in hostErr.detail)

      val html403 = assertIs<JanitorImportOutcome.Failed>(client.importCard("html403", copyAnswer)).failure
      assertEquals(JanitorFailure.Unreadable, html403)

      val html200 = assertIs<JanitorImportOutcome.Failed>(client.importCard("html200", copyAnswer)).failure
      assertEquals(JanitorFailure.Unreadable, html200)

      val badJson = assertIs<JanitorImportOutcome.Failed>(client.importCard("badjson", copyAnswer)).failure
      assertEquals(JanitorFailure.Unreadable, badJson)

      val unauth = assertIs<JanitorImportOutcome.Failed>(client.importCard("unauth", copyAnswer)).failure
      assertEquals(JanitorFailure.NeedsSignIn, unauth)

      assertEquals(emptyList(), lorebooks.chats.characters.repository.characters().first())
    }
  }

  @Test
  fun onlyARequestThatFailsForAnotherReasonThanTheNetworkIsRecordedAndNeverItsToken() = runTest {
    val closedPort = ServerSocket(0).use { it.localPort }
    val deadUrl = "http://127.0.0.1:$closedPort"
    val unsendableToken = "super-secret-jwt-999\n"
    RecordedFallbacks().use { fallbacks ->
      val offline = newClient(deadUrl, deadUrl, signedInProvider("jwt")).list(JanitorList.Popular)
      assertEquals(JanitorOutcome.Failed(JanitorFailure.Offline), offline)
      assertEquals(emptyList(), fallbacks.entries)

      val rejected = newClient(deadUrl, deadUrl, signedInProvider(unsendableToken)).list(JanitorList.Popular)
      assertEquals(JanitorOutcome.Failed(JanitorFailure.Offline), rejected)
      val entry = fallbacks.entries.single()
      assertContains(entry, "io.ktor.http.IllegalHeaderValueException")
      assertFalse(unsendableToken.trim() in entry)
    }
  }

  @Test
  fun requestsGoOnlyToSpecHostsAndRejectUnsafeAvatarsOrNonLoopbackOverrides() = runTest {
    val defaultHosts = JanitorHosts(DebugSwitches.None)
    assertTrue(defaultHosts.isAllowedHost(Url("https://janitorai.com/hampter/characters")))
    assertTrue(defaultHosts.isAllowedHost(Url("https://ella.janitorai.com/bot-avatars/a.png")))
    assertTrue(defaultHosts.isApiHost(Url("https://janitorai.com/hampter/characters")))
    assertFalse(defaultHosts.isApiHost(Url("https://ella.janitorai.com/bot-avatars/a.png")))
    assertFalse(defaultHosts.isAllowedHost(Url("https://janitorsunite.b-cdn.net/bot-avatars/a.png")))
    assertFalse(defaultHosts.isAllowedHost(Url("https://smee.io/channel")))
    assertFalse(defaultHosts.isAllowedHost(Url("http://janitorai.com/hampter/characters")))
    assertFalse(defaultHosts.isAllowedHost(Url("https://evil.example.com/hampter/characters")))

    assertNull(defaultHosts.buildAvatarUrl("https://janitorsunite.b-cdn.net/bot-avatars/x.png"))
    assertNull(defaultHosts.buildAvatarUrl("../escape.png"))
    assertNull(defaultHosts.buildAvatarUrl("a/b.png"))
    assertNull(defaultHosts.buildAvatarUrl("a.png?width=10"))
    assertNull(defaultHosts.buildAvatarUrl("a.png#frag"))
    assertNull(defaultHosts.buildAvatarUrl("   "))
    assertEquals(
      "https://ella.janitorai.com/bot-avatars/valid-avatar.webp?width=400",
      defaultHosts.buildAvatarUrl("valid-avatar.webp", BROWSE_AVATAR_WIDTH),
    )

    val badOverrideHosts = JanitorHosts(settingsMap(JanitorDebugSetting.ApiBaseUrl to "https://evil.example.com"))
    assertIs<ResolvedBaseUrl.Refused>(badOverrideHosts.apiBaseUrl())
    val badClient = JanitorClient(
      clients = OkHttpJanitorClients(),
      switches = settingsMap(JanitorDebugSetting.ApiBaseUrl to "https://evil.example.com"),
      sessions = signedInProvider("jwt"),
      wrapperStore = JanitorWrapperStore.None,
      characters = lorebooks.chats.characters.repository,
    )
    assertEquals(
      JanitorFailure.DisallowedHost,
      assertIs<JanitorOutcome.Failed>(badClient.list(JanitorList.Popular)).failure,
    )

    val hooksDir = directory.resolve("debug")
    Files.createDirectories(hooksDir)
    Files.writeString(hooksDir.resolve("hooks.properties"), "janitor.api.baseUrl=http://127.0.0.1:12345\n")
    val releaseHooks = DebugHooks(LibraryDirectory { directory }, DebuggableBuild { false })
    assertNull(releaseHooks.string(JanitorDebugSetting.ApiBaseUrl))
  }

  @Test
  fun debugHooksStubHostOverrideAnswers500HtmlCheckAnd401() = runTest {
    val recordFile = directory.resolve("stub-record.ndjson")
    startStubHost(recordFile).use { stub ->
      val hooksDir = directory.resolve("debug")
      Files.createDirectories(hooksDir)
      val hooksFile = hooksDir.resolve("hooks.properties")
      val debugHooks = DebugHooks(LibraryDirectory { directory }, DebuggableBuild { true })
      val client = JanitorClient(
        clients = OkHttpJanitorClients(),
        switches = debugHooks,
        sessions = signedInProvider("jwt-stub-check"),
        wrapperStore = JanitorWrapperStore.None,
        characters = lorebooks.chats.characters.repository,
      )

      Files.writeString(hooksFile, "janitor.api.baseUrl=${stub.janitorBaseUrl("500")}\n")
      val err500 = assertIs<JanitorOutcome.Failed>(client.list(JanitorList.Popular)).failure
      assertEquals(500, assertIs<JanitorFailure.HostError>(err500).status)

      Files.writeString(hooksFile, "janitor.api.baseUrl=${stub.janitorBaseUrl("html-check")}\n")
      val htmlCheck = assertIs<JanitorOutcome.Failed>(client.list(JanitorList.Popular)).failure
      assertEquals(JanitorFailure.Unreadable, htmlCheck)

      Files.writeString(hooksFile, "janitor.api.baseUrl=${stub.janitorBaseUrl("401")}\n")
      val err401 = assertIs<JanitorOutcome.Failed>(client.list(JanitorList.Popular)).failure
      assertEquals(JanitorFailure.NeedsSignIn, err401)
    }
  }

  @Test
  fun debugHooksWithStubHostServeFollowingPages() = runTest {
    withStubHostClient("stub-janitor-following.jsonl", mode = "normal") { client, _ ->
      val page1 = assertIs<JanitorOutcome.Success<JanitorPage>>(client.list(JanitorList.Following, page = 1)).value
      assertEquals(listOf("Followed Character One", "Followed Character Two"), page1.items.map(JanitorResult::name))
      assertTrue(page1.hasMore)

      val page2 = assertIs<JanitorOutcome.Success<JanitorPage>>(client.list(JanitorList.Following, page = 2)).value
      assertEquals(listOf("Followed Character Three"), page2.items.map(JanitorResult::name))
      assertFalse(page2.hasMore)
    }
  }

  @Test
  fun debugHooksWithStubHostImportHiddenDefinitionAndRecordDeletes() = runTest {
    withStubHostClient("stub-janitor-hidden.jsonl", mode = "normal") { client, readRecorded ->
      val page2 = assertIs<JanitorOutcome.Success<JanitorPage>>(client.list(JanitorList.Following, page = 2)).value
      val hiddenId = page2.items.single().id
      val imported = assertIs<JanitorImportOutcome.Completed>(
        client.importCard(hiddenId, alreadyInLibrary = { error("unexpected duplicate") }),
      )
      assertFalse(imported.leftoverChatOnAccount)
      val savedId = assertIs<FileImportResult.Imported>(imported.result).id
      val saved = lorebooks.chats.characters.character(savedId)
      assertEquals("Followed Character Three", saved.fields.name)
      assertEquals("Stub hidden personality for Followed Character Three.", saved.fields.description)
      assertEquals("Stub hidden scenario for Followed Character Three.", saved.fields.scenario)
      assertEquals("Stub hidden example dialog for Followed Character Three.", saved.fields.exampleMessages)
      assertEquals("Stub hidden greeting for Followed Character Three.", saved.fields.firstMessage)

      val records = readRecorded()
        .lines()
        .filter(String::isNotBlank)
        .map { janitorJson.parseToJsonElement(it).jsonObject }
      val deleteCount = records.count { record ->
        record["method"]?.jsonPrimitive?.content == "DELETE" &&
          record["path"]?.jsonPrimitive?.content?.startsWith("/janitor/normal/hampter/chats/") == true
      }
      assertEquals(2, deleteCount)
    }
  }

  @Test
  fun debugHooksWithStubHostServeEmptyFollowingInFollowingEmptyMode() = runTest {
    withStubHostClient("stub-janitor-following-empty.jsonl", mode = "following-empty") { client, _ ->
      val emptyFollowing = assertIs<JanitorOutcome.Success<JanitorPage>>(
        client.list(JanitorList.Following, page = 1),
      ).value
      assertTrue(emptyFollowing.items.isEmpty())
    }
  }

  private suspend fun withStubHostClient(
    recordFileName: String,
    mode: String,
    block: suspend (client: JanitorClient, readRecorded: suspend () -> String) -> Unit,
  ) {
    val recordFile = directory.resolve(recordFileName)
    startStubHost(recordFile).use { stub ->
      val hooksDir = directory.resolve("debug")
      Files.createDirectories(hooksDir)
      val base = stub.janitorBaseUrl(mode)
      Files.writeString(
        hooksDir.resolve("hooks.properties"),
        "janitor.api.baseUrl=$base\njanitor.avatar.baseUrl=$base\n",
      )
      val debugHooks = DebugHooks(LibraryDirectory { directory }, DebuggableBuild { true })
      val client = JanitorClient(
        clients = OkHttpJanitorClients(),
        switches = debugHooks,
        sessions = signedInProvider("jwt-stub-check"),
        wrapperStore = JanitorWrapperStore.None,
        characters = lorebooks.chats.characters.repository,
      )
      block(client, stub::recorded)
    }
  }

  @Test
  fun expiredSessionVaultStatesAndProxyDisabledFailCleanly() = runTest {
    val closedProxyId = "no-proxy-id"
    LocalHttpStubServer { req ->
      when (req.path) {
        "/hampter/characters/$closedProxyId" -> StubHttpResponse.json(
          """{"id":"$closedProxyId","name":"Closed","showdefinition":false,"allow_proxy":false}""",
        )
        else -> StubHttpResponse.json("{}", status = 404)
      }
    }.use { server ->
      val fixedClock = UpdatedAtClock(object : Clock {
        override fun now(): Instant = Instant.fromEpochSeconds(200L)
      })
      val expired = JanitorClient(
        clients = OkHttpJanitorClients(),
        switches = settingsMap(JanitorDebugSetting.ApiBaseUrl to server.baseUrl),
        sessions = signedInProvider("old-jwt", expiresAt = 100L),
        wrapperStore = JanitorWrapperStore.None,
        characters = lorebooks.chats.characters.repository,
        clock = fixedClock,
      )
      assertEquals(JanitorFailure.NeedsSignIn, assertIs<JanitorOutcome.Failed>(expired.search("test")).failure)
      assertEquals(
        JanitorFailure.NeedsSignIn,
        assertIs<JanitorOutcome.Failed>(expired.list(JanitorList.Popular)).failure,
      )
      assertEquals(
        JanitorFailure.NeedsSignIn,
        assertIs<JanitorOutcome.Failed>(expired.fetchPreview(closedProxyId)).failure,
      )

      val locked = newClient(server.baseUrl, server.baseUrl) { JanitorSessionLookup.KeysLocked }
      assertEquals(JanitorFailure.KeysLocked, assertIs<JanitorOutcome.Failed>(locked.search("test")).failure)

      val unavailable = newClient(server.baseUrl, server.baseUrl) { JanitorSessionLookup.KeysUnavailable }
      val unavailableOutcome = assertIs<JanitorOutcome.Failed>(unavailable.search("test"))
      assertEquals(JanitorFailure.KeysUnavailable, unavailableOutcome.failure)

      val signedIn = newClient(server.baseUrl, server.baseUrl, signedInProvider("jwt-ok"))
      val proxyOff = assertIs<JanitorImportOutcome.Failed>(signedIn.importCard(closedProxyId, copyAnswer))
      assertEquals(JanitorFailure.ProxyDisabled, proxyOff.failure)
      assertFalse(proxyOff.leftoverChatOnAccount)
      assertEquals(emptyList(), lorebooks.chats.characters.repository.characters().first())
    }
  }

  @Test
  fun followingListRequiresSignInAndQueriesFollowedCreators() = runTest {
    val page1Json = janitorFixture("list_following_page1.json")
    val page2Json = janitorFixture("list_following_page2.json")
    val emptyJson = janitorFixture("list_following_empty.json")
    var mode = "pages"
    LocalHttpStubServer { req ->
      when {
        req.path != "/hampter/characters" || req.query?.contains("following=true") != true ->
          StubHttpResponse.json("""{"error":"unexpected"}""", status = 404)
        mode == "401" -> StubHttpResponse.json("""{"message":"Unauthorized","statusCode":401}""", status = 401)
        mode == "empty" -> StubHttpResponse.json(emptyJson)
        req.query?.contains("page=2&") == true -> StubHttpResponse.json(page2Json)
        else -> StubHttpResponse.json(page1Json)
      }
    }.use { server ->
      val signedOut = newClient(server.baseUrl, server.baseUrl) { JanitorSessionLookup.SignedOut }
      val denied = assertIs<JanitorOutcome.Failed>(signedOut.list(JanitorList.Following, page = 1))
      assertEquals(JanitorFailure.NeedsSignIn, denied.failure)
      assertTrue(server.recorded.isEmpty())

      val signedIn = newClient(server.baseUrl, server.baseUrl, signedInProvider("jwt-follow-1"))
      val page1 = assertIs<JanitorOutcome.Success<JanitorPage>>(signedIn.list(JanitorList.Following, page = 1)).value
      assertEquals(listOf("Followed Character One", "Followed Character Two"), page1.items.map { it.name })
      assertTrue(page1.hasMore)

      val page2 = assertIs<JanitorOutcome.Success<JanitorPage>>(signedIn.list(JanitorList.Following, page = 2)).value
      assertEquals(listOf("Followed Character Three"), page2.items.map { it.name })
      assertFalse(page2.hasMore)

      mode = "empty"
      val empty = assertIs<JanitorOutcome.Success<JanitorPage>>(signedIn.list(JanitorList.Following, page = 1)).value
      assertEquals(emptyList(), empty.items)
      assertFalse(empty.hasMore)

      mode = "401"
      val expired = assertIs<JanitorOutcome.Failed>(signedIn.list(JanitorList.Following, page = 1))
      assertEquals(JanitorFailure.NeedsSignIn, expired.failure)

      val req = server.recorded.first()
      val query = req.query.orEmpty()
      assertEquals("Bearer jwt-follow-1", req.authorization)
      assertTrue(query.contains("sort=latest"))
      assertTrue(query.contains("following=true"))
      assertTrue(query.contains("mode=all"))
    }
  }

  private val copyAnswer = AlreadyInLibraryQuestion { AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Copy) }

  private fun newClient(
    apiBaseUrl: String,
    avatarBaseUrl: String,
    sessions: JanitorSessionProvider,
  ): JanitorClient = JanitorClient(
    clients = OkHttpJanitorClients(),
    switches = settingsMap(
      JanitorDebugSetting.ApiBaseUrl to apiBaseUrl,
      JanitorDebugSetting.AvatarBaseUrl to avatarBaseUrl,
    ),
    sessions = sessions,
    wrapperStore = JanitorWrapperStore.None,
    characters = lorebooks.chats.characters.repository,
  )

  private fun syntheticFullPage(page: Int, filteredTotal: Int, paginationLimit: Int): String {
    val items = (1..34).map { idx ->
      buildJsonObject {
        put("id", "char-$page-$idx")
        put("name", "Character $page-$idx")
        put("avatar", "avatar-$idx.webp")
        put("creator_id", "creator-$idx")
        put("creator_name", "Creator $idx")
        put("description", "<p>Bio $idx</p>")
        put("tags", JsonArray(emptyList()))
        put("custom_tags", JsonArray(listOf(JsonPrimitive("tag$idx"))))
      }
    }
    return buildJsonObject {
      put("data", JsonArray(items))
      put("page", page)
      put("size", 34)
      put("total", 658_650)
      put("filtered_total", filteredTotal)
      put("pagination_limit", paginationLimit)
      put("total_relation", "gte")
    }.toString()
  }
}

internal fun signedInProvider(token: String, expiresAt: Long = Long.MAX_VALUE) = JanitorSessionProvider {
  JanitorSessionLookup.SignedIn(JanitorSession(token, expiresAt))
}

internal fun settingsMap(vararg pairs: Pair<DebugSetting, String>) = object : DebugSwitches {
  private val map = pairs.associate { (k, v) -> k.key to v }

  override fun isOn(switch: DebugSwitch) = false

  override fun string(setting: DebugSetting): String? = map[setting.key]

  override fun take(signal: DebugSignal) = false
}

internal fun janitorFixture(name: String): String =
  requireNotNull(JanitorClientTest::class.java.getResourceAsStream("/janitor/$name")) { "Missing fixture $name" }
    .bufferedReader()
    .use { it.readText() }

internal fun minimalPngBytes(): ByteArray = byteArrayOf(
  0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
  0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
  0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
  0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, 0xC4.toByte(), 0x89.toByte(),
  0x00, 0x00, 0x00, 0x0A, 0x49, 0x44, 0x41, 0x54,
  0x78, 0x9C.toByte(), 0x63, 0x00, 0x01, 0x00, 0x00, 0x05, 0x00, 0x01,
  0x0D, 0x0A, 0x2D, 0xB4.toByte(),
  0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44,
  0xAE.toByte(), 0x42, 0x60, 0x82.toByte(),
)
