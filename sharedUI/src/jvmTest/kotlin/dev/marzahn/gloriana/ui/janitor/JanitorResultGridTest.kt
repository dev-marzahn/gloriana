package dev.marzahn.gloriana.ui.janitor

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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import dev.marzahn.gloriana.logic.janitor.JanitorList
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.logic.testing.LocalHttpStubServer
import dev.marzahn.gloriana.logic.testing.RecordedHttpRequest
import dev.marzahn.gloriana.logic.testing.StubHttpResponse
import dev.marzahn.gloriana.ui.characters.fields.parseFieldMarkup
import dev.marzahn.gloriana.ui.characters.fields.plainText
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import org.jetbrains.compose.resources.getString
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class JanitorResultGridTest {
  @Test
  fun plainDescriptionStripsMarkupAndImagesAndJoinsParagraphs() {
    val raw = "**Bold** and *italic* with [a link](https://example.com) ![pic](https://example.com/a.png)\n\n" +
      "Second paragraph<br>line two."
    assertEquals("Bold and italic with a link Second paragraph line two.", parseFieldMarkup(raw).plainText())
    assertEquals("", parseFieldMarkup("   ").plainText())
  }

  @HeavyUi
  @Test
  fun phoneGridShowsTwoColumnsWithCardPartsAndEqualRowHeights() = runComposeUiTest {
    val richDescription = "**Bold** [keeper](https://example.com) ![img](https://example.com/a.png)\\n\\nSecond line."
    val richTags = listOf("Fantasy", "Mystery", "Adventure", "Cozy", "Slowburn", "Magic", "Tavern")
    val items = listOf(
      janitorCardJson("c1", "Mireille Dusk | The Lantern Keeper", "quillfox", richDescription, richTags),
      janitorCardJson("c2", "Bramble", "", "", emptyList()),
      janitorCardJson("c3", "Clockmaker", "brass", "Builds gears.", listOf("Steampunk")),
      janitorCardJson("c4", "Ione", "", "Watches the bay.", listOf("Sea")),
    )
    LocalHttpStubServer { req ->
      if (req.path == "/hampter/characters") {
        StubHttpResponse.json(janitorPageJson(1, 34, items.size, items))
      } else {
        StubHttpResponse.json("""{"message":"not found"}""", status = 404)
      }
    }.use { server ->
      LiveLibrary.use(extraModule = janitorTestModule(server.baseUrl)) { library ->
        val navigator = showJanitorLibrary(library, width = 400.dp, height = 1000.dp)
        runOnIdle { navigator.openJanitorBrowse() }
        waitForJanitorText("Mireille Dusk | The Lantern Keeper")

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

        onNode(hasScrollToIndexAction()).performScrollToIndex(3)
        waitForJanitorText("Clockmaker")
        val card3Bounds = onNodeWithContentDescription(card3Spoken).getBoundsInRoot()
        val card4Bounds = onNodeWithContentDescription(card4Spoken).getBoundsInRoot()
        assertEquals(card1Bounds.left, card3Bounds.left)
        assertEquals(card2Bounds.left, card4Bounds.left)
        assertEquals(card3Bounds.top, card4Bounds.top)
      }
    }
  }

  @HeavyUi
  @Test
  fun pagingLoadsNextPageAsGridScrollsInEveryListAndFollowing() = runComposeUiTest {
    LocalHttpStubServer(::allListsPagingResponse).use { server ->
      LiveLibrary.use(extraModule = janitorTestModule(server.baseUrl)) { library ->
        val navigator = showJanitorLibrary(library, width = 400.dp, height = 760.dp)
        runOnIdle { navigator.openJanitorBrowse() }

        for (list in JanitorList.entries) {
          onNode(hasScrollToIndexAction()).performScrollToIndex(0)
          if (list != JanitorList.Trending24h) {
            onNodeWithText(getString(list.labelRes)).performScrollTo().performClick()
          }
          waitForJanitorText("${list.name} 1")
          onNode(hasScrollToIndexAction()).performScrollToIndex(9)
          waitUntil(timeoutMillis = JANITOR_TEST_WAIT_MILLIS) {
            server.recorded.any { req ->
              req.query?.contains("page=2") == true && janitorRequestList(req) == list
            }
          }
          waitForIdle()
          onNode(hasScrollToIndexAction()).performScrollToIndex(10)
          waitForJanitorText("${list.name} Page Two")
          onNodeWithText("${list.name} Page Two").assertIsDisplayed()
        }
      }
    }
  }
}

private fun allListsPagingResponse(req: RecordedHttpRequest): StubHttpResponse {
  if (req.path != "/hampter/characters") {
    return StubHttpResponse.json("""{"message":"not found"}""", status = 404)
  }
  val query = req.query.orEmpty()
  val list = janitorRequestList(req)
  val page2 = query.contains("page=2")
  return if (page2) {
    val items = listOf(
      janitorCardJson("${list.name}-p2-1", "${list.name} Page Two", "Maker", "Second page card.", listOf("Fantasy")),
    )
    StubHttpResponse.json(janitorPageJson(2, 10, 11, items))
  } else {
    val items = (1..10).map { idx ->
      janitorCardJson("${list.name}-p1-$idx", "${list.name} $idx", "Maker", "Card $idx description.", listOf("Fantasy"))
    }
    StubHttpResponse.json(janitorPageJson(1, 10, 20, items))
  }
}
