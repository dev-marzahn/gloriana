package dev.marzahn.gloriana.ui.janitor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import dev.marzahn.gloriana.logic.debug.DebugSetting
import dev.marzahn.gloriana.logic.debug.DebugSignal
import dev.marzahn.gloriana.logic.debug.DebugSwitch
import dev.marzahn.gloriana.logic.debug.DebugSwitches
import dev.marzahn.gloriana.logic.janitor.JanitorDebugSetting
import dev.marzahn.gloriana.logic.janitor.JanitorList
import dev.marzahn.gloriana.logic.janitor.JanitorSession
import dev.marzahn.gloriana.logic.janitor.JanitorSessionLookup
import dev.marzahn.gloriana.logic.janitor.JanitorSessionProvider
import dev.marzahn.gloriana.logic.testing.LocalHttpStubServer
import dev.marzahn.gloriana.logic.testing.RecordedHttpRequest
import dev.marzahn.gloriana.logic.testing.StubHttpResponse
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.characters.fields.parseFieldMarkup
import dev.marzahn.gloriana.ui.characters.fields.plainText
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.janitor_list_explore_all
import dev.marzahn.gloriana.ui.resources.janitor_list_following
import dev.marzahn.gloriana.ui.resources.janitor_list_popular
import dev.marzahn.gloriana.ui.resources.janitor_list_trending_24h
import dev.marzahn.gloriana.ui.resources.janitor_list_trending_week
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.core.module.Module
import org.koin.dsl.module
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val GRID_WAIT_MILLIS = 5_000L
private const val GRID_VALID_EXPIRES_AT = 4_102_444_800L
private val GRID_SIGNED_IN = JanitorSessionLookup.SignedIn(JanitorSession("tok", GRID_VALID_EXPIRES_AT))

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
class JanitorResultGridTest {
  @Test
  fun plainDescriptionStripsMarkupAndImagesAndJoinsParagraphs() {
    val raw = "**Bold** and *italic* with [a link](https://example.com) ![pic](https://example.com/a.png)\n\n" +
      "Second paragraph<br>line two."
    assertEquals("Bold and italic with a link Second paragraph line two.", parseFieldMarkup(raw).plainText())
    assertEquals("", parseFieldMarkup("   ").plainText())
  }

  @Test
  fun phoneGridShowsTwoColumnsWithCardPartsAndEqualRowHeights() = runComposeUiTest {
    val richDescription = "**Bold** [keeper](https://example.com) ![img](https://example.com/a.png)\\n\\nSecond line."
    val richTags = listOf("Fantasy", "Mystery", "Adventure", "Cozy", "Slowburn", "Magic", "Tavern")
    val items = listOf(
      gridCardItem("c1", "Mireille Dusk | The Lantern Keeper", "quillfox", richDescription, richTags),
      gridCardItem("c2", "Bramble", "", "", emptyList()),
      gridCardItem("c3", "Clockmaker", "brass", "Builds gears.", listOf("Steampunk")),
      gridCardItem("c4", "Ione", "", "Watches the bay.", listOf("Sea")),
    )
    LocalHttpStubServer { req ->
      if (req.path == "/hampter/characters") {
        StubHttpResponse.json(gridPageJson(1, 34, items.size, items))
      } else {
        StubHttpResponse.json("""{"message":"not found"}""", status = 404)
      }
    }.use { server ->
      LiveLibrary.use(extraModule = gridJanitorModule(server.baseUrl)) { library ->
        val navigator = showGridLibrary(library, width = 400.dp, height = 1000.dp)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForGridText("Mireille Dusk | The Lantern Keeper")

        val card1Spoken = "Mireille Dusk | The Lantern Keeper, by quillfox. " +
          "Bold keeper Second line. Tags: ${richTags.joinToString(", ")}"
        val card2Spoken = "Bramble."
        val card3Spoken = "Clockmaker, by brass. Builds gears. Tags: Steampunk"
        val card4Spoken = "Ione. Watches the bay. Tags: Sea"

        val card1Bounds = onNodeWithContentDescription(card1Spoken).getBoundsInRoot()
        val card2Bounds = onNodeWithContentDescription(card2Spoken).getBoundsInRoot()
        assertEquals(card1Bounds.top, card2Bounds.top)
        assertTrue(card1Bounds.right < card2Bounds.left)
        assertTrue(abs((card1Bounds.width - card2Bounds.width).value) <= 1f)
        assertTrue(abs((card1Bounds.height - card2Bounds.height).value) <= 1f)

        val nameBounds = onNodeWithText("Mireille Dusk | The Lantern Keeper", useUnmergedTree = true).getBoundsInRoot()
        val pictureBounds = onNodeWithTag(janitorResultPictureTag("c1"), useUnmergedTree = true).getBoundsInRoot()
        val creatorBounds = onNodeWithText("by quillfox", useUnmergedTree = true).getBoundsInRoot()
        val descBounds = onNodeWithText("Bold keeper Second line.", useUnmergedTree = true).getBoundsInRoot()
        val tagBounds = onNodeWithText("Fantasy", useUnmergedTree = true).getBoundsInRoot()
        assertEquals(card1Bounds.left, pictureBounds.left)
        assertEquals(card1Bounds.right, pictureBounds.right)
        assertTrue(abs(pictureBounds.height.value - pictureBounds.width.value * 5f / 4f) <= 1f)
        assertTrue(nameBounds.bottom < pictureBounds.top)
        assertTrue(pictureBounds.bottom < creatorBounds.top)
        assertTrue(creatorBounds.bottom < descBounds.top)
        assertTrue(descBounds.bottom < tagBounds.top)
        assertTrue(onAllNodesWithText("+", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())

        onNode(hasScrollToIndexAction()).performScrollToIndex(6)
        waitForGridText("Clockmaker")
        val card3Bounds = onNodeWithContentDescription(card3Spoken).getBoundsInRoot()
        val card4Bounds = onNodeWithContentDescription(card4Spoken).getBoundsInRoot()
        assertEquals(card1Bounds.left, card3Bounds.left)
        assertEquals(card2Bounds.left, card4Bounds.left)
        assertEquals(card3Bounds.top, card4Bounds.top)
      }
    }
  }

  @Test
  fun pagingLoadsNextPageAsGridScrollsInEveryListAndFollowing() = runComposeUiTest {
    LocalHttpStubServer(::allListsPagingResponse).use { server ->
      LiveLibrary.use(extraModule = gridJanitorModule(server.baseUrl)) { library ->
        val navigator = showGridLibrary(library, width = 400.dp, height = 760.dp)
        runOnIdle { navigator.openJanitorBrowse() }

        for (list in JanitorList.entries) {
          onNode(hasScrollToIndexAction()).performScrollToIndex(0)
          if (list != JanitorList.Trending24h) {
            onNodeWithText(getString(list.gridLabelRes)).performScrollTo().performClick()
          }
          waitForGridText("${list.name} 1")
          onNode(hasScrollToIndexAction()).performScrollToIndex(12)
          waitUntil(timeoutMillis = GRID_WAIT_MILLIS) {
            server.recorded.any { req ->
              req.query?.contains("page=2") == true && requestList(req) == list
            }
          }
          waitForIdle()
          onNode(hasScrollToIndexAction()).performScrollToIndex(13)
          waitForGridText("${list.name} Page Two")
          onNodeWithText("${list.name} Page Two").assertIsDisplayed()
        }
      }
    }
  }

  private fun ComposeUiTest.showGridLibrary(
    library: LiveLibrary,
    width: Dp,
    height: Dp,
  ): ShellNavigator {
    lateinit var navigator: ShellNavigator
    setContent {
      library.Show {
        navigator = rememberShellNavigator(Destination.Library)
        Box(Modifier.size(width, height)) {
          GlorianaApp(
            koinEntryProvider(),
            escapeKey = EscapeKey(),
            navigator = navigator,
            messages = library.koin.get(),
          )
        }
      }
    }
    waitForIdle()
    return navigator
  }

  private fun ComposeUiTest.waitForGridText(text: String) {
    waitUntil(timeoutMillis = GRID_WAIT_MILLIS) {
      onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }
  }
}

private fun gridJanitorModule(apiBaseUrl: String): Module = module {
  single<DebugSwitches> {
    object : DebugSwitches {
      override fun isOn(switch: DebugSwitch): Boolean = false
      override fun take(signal: DebugSignal): Boolean = false
      override fun string(setting: DebugSetting): String? = when (setting) {
        JanitorDebugSetting.ApiBaseUrl, JanitorDebugSetting.AvatarBaseUrl -> apiBaseUrl
        else -> null
      }
    }
  }
  single<JanitorSessionProvider> { JanitorSessionProvider { GRID_SIGNED_IN } }
}

private fun requestList(req: RecordedHttpRequest): JanitorList {
  val query = req.query.orEmpty()
  return when {
    query.contains("following=true") -> JanitorList.Following
    query.contains("sort=trending24") -> JanitorList.Trending24h
    query.contains("sort=trending") -> JanitorList.TrendingWeek
    query.contains("sort=popular") -> JanitorList.Popular
    query.contains("sort=latest") -> JanitorList.ExploreAll
    else -> JanitorList.Trending24h
  }
}

private fun allListsPagingResponse(req: RecordedHttpRequest): StubHttpResponse {
  if (req.path != "/hampter/characters") {
    return StubHttpResponse.json("""{"message":"not found"}""", status = 404)
  }
  val query = req.query.orEmpty()
  val list = requestList(req)
  val page2 = query.contains("page=2")
  return if (page2) {
    val items = listOf(
      gridCardItem("${list.name}-p2-1", "${list.name} Page Two", "Maker", "Second page card.", listOf("Fantasy")),
    )
    StubHttpResponse.json(gridPageJson(2, 10, 11, items))
  } else {
    val items = (1..10).map { idx ->
      gridCardItem("${list.name}-p1-$idx", "${list.name} $idx", "Maker", "Card $idx description.", listOf("Fantasy"))
    }
    StubHttpResponse.json(gridPageJson(1, 10, 20, items))
  }
}

private fun gridPageJson(page: Int, size: Int, filteredTotal: Int, items: List<String>): String =
  """{"data":[${items.joinToString(",")}],"page":$page,"size":$size,"total":$filteredTotal,""" +
    """"filtered_total":$filteredTotal,"pagination_limit":10000,"total_relation":"eq"}"""

private fun gridCardItem(
  id: String,
  name: String,
  creator: String,
  description: String,
  tags: List<String>,
): String {
  val tagsJson = tags.joinToString(",") { """{"name":"$it"}""" }
  return """{"id":"$id","name":"$name","creator_id":"u1","creator_name":"$creator",""" +
    """"description":"$description","tags":[$tagsJson],"custom_tags":[]}"""
}

private val JanitorList.gridLabelRes: StringResource
  get() = when (this) {
    JanitorList.Trending24h -> Res.string.janitor_list_trending_24h
    JanitorList.TrendingWeek -> Res.string.janitor_list_trending_week
    JanitorList.Popular -> Res.string.janitor_list_popular
    JanitorList.ExploreAll -> Res.string.janitor_list_explore_all
    JanitorList.Following -> Res.string.janitor_list_following
  }
