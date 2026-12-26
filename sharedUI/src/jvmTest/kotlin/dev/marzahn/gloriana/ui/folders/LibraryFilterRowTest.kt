package dev.marzahn.gloriana.ui.folders

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.components.FilterChipPicker
import dev.marzahn.gloriana.ui.components.assertFocusShowsWholeOutline
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.filter_clear
import dev.marzahn.gloriana.ui.resources.filter_favourites
import dev.marzahn.gloriana.ui.resources.filter_has_lorebook
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.jetbrains.compose.resources.getString
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals

private const val SORT_LABEL = "Newest first"
private const val ABOVE = "above"
private const val BELOW = "below"
private const val CLEAR = "clear"
private val NeighbourShorterThanATouchTarget = 44.dp
private val GapToNeighbours = 8.dp
private val RowWidth = 400.dp

private data class VerticalPlace(val top: Dp, val height: Dp)

private fun filters(favouritesOnly: Boolean = false, tagFilterCount: Int = 0, hasLorebook: Boolean = false) =
  FilterRowState(
    sortHeader = "Sort",
    currentSort = SORT_LABEL,
    sortOptions = listOf(SortOption(SORT_LABEL, SORT_LABEL)),
    favouritesOnly = favouritesOnly,
    tagFilterCount = tagFilterCount,
    hasLorebook = hasLorebook,
  )

@OptIn(ExperimentalTestApi::class)
private class FilterRowBetweenNeighbours(private val test: ComposeUiTest, widthClass: WidthClass, fontScale: Float) {
  var state by mutableStateOf(filters())
  val touched = mutableListOf<String>()

  init {
    test.setContent {
      CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
        GlorianaTheme(widthClass) {
          LazyColumn(Modifier.width(RowWidth)) {
            item { Neighbour(ABOVE, Modifier.padding(bottom = GapToNeighbours)) }
            item {
              LibraryFilterRow(
                state = state,
                actions = FilterRowActions(
                  tagsPicker = FilterChipPicker(open = false) {},
                  onSort = {},
                  onToggleFavourites = {},
                  onToggleHasLorebook = {},
                  onClearFilters = {
                    touched += CLEAR
                    state = filters()
                  },
                ),
                contentPadding = PaddingValues(horizontal = 16.dp),
                modifier = Modifier.padding(bottom = GapToNeighbours),
              )
            }
            item { Neighbour(BELOW) }
          }
        }
      }
    }
  }

  @Composable
  private fun Neighbour(name: String, modifier: Modifier = Modifier) {
    Box(
      modifier.fillMaxWidth().height(NeighbourShorterThanATouchTarget).testTag(name).clickable { touched += name },
    )
  }

  suspend fun clearFilters(): SemanticsNodeInteraction = test.onNodeWithText(getString(Res.string.filter_clear))

  suspend fun places(): Map<String, VerticalPlace> = mapOf(
    ABOVE to test.onNodeWithTag(ABOVE),
    "sort" to test.onNodeWithText(SORT_LABEL),
    "favourites" to test.onNodeWithText(getString(Res.string.filter_favourites)),
    BELOW to test.onNodeWithTag(BELOW),
  ).mapValues { (_, node) -> node.verticalPlace() }
}

@OptIn(ExperimentalTestApi::class)
private fun SemanticsNodeInteraction.verticalPlace(): VerticalPlace =
  getUnclippedBoundsInRoot().let { VerticalPlace(it.top, it.height) }

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class LibraryFilterRowTest {
  @TestFactory
  fun turningAFilterOnOrOffMovesNothing(): List<DynamicTest> =
    listOf(WidthClass.Compact, WidthClass.Expanded).flatMap { widthClass ->
      listOf(1f, 2f).map { fontScale ->
        DynamicTest.dynamicTest("$widthClass at ${fontScale}x text") {
          runComposeUiTest {
            val library = FilterRowBetweenNeighbours(this, widthClass, fontScale)
            val unfiltered = library.places()
            library.clearFilters().assertDoesNotExist()

            mapOf(
              "Favourites" to filters(favouritesOnly = true),
              "a Tag" to filters(tagFilterCount = 1),
              "Has a Lorebook" to filters(hasLorebook = true),
            ).forEach { (filter, filtered) ->
              library.state = filtered
              assertEquals(unfiltered, library.places(), "with $filter on")
              assertEquals(unfiltered["favourites"], library.clearFilters().verticalPlace(), "Clear filters")

              library.clearFilters().performScrollTo().performClick()
              library.clearFilters().assertDoesNotExist()
              assertEquals(unfiltered, library.places(), "with $filter off again")
            }
          }
        }
      }
    }

  @TestFactory
  fun aTouchInTheGapReachesClearFiltersAndOneFurtherOutTheNeighbour(): List<DynamicTest> =
    listOf(1f, 2f, 3f).map { fontScale ->
      DynamicTest.dynamicTest("at ${fontScale}x text") { assertTouchesInTheGapReachClearFilters(fontScale) }
    }

  private fun assertTouchesInTheGapReachClearFilters(fontScale: Float) = runComposeUiTest {
    val library = FilterRowBetweenNeighbours(this, WidthClass.Compact, fontScale)
    val filtered = filters(favouritesOnly = true)
    library.state = filtered
    val bounds = library.clearFilters().performScrollTo().getBoundsInRoot()
    val middle = (bounds.left + bounds.right) / 2

    val reached = listOf(
      bounds.top - 8.5.dp,
      bounds.top - 7.5.dp,
      bounds.bottom + 7.5.dp,
      bounds.bottom + 8.5.dp,
    ).map { y ->
      library.state = filtered
      library.clearFilters().performScrollTo()
      library.touched.clear()
      onRoot().performTouchInput { click(with(density) { Offset(middle.toPx(), y.toPx()) }) }
      waitForIdle()
      library.touched.toList()
    }

    assertEquals(listOf(listOf(ABOVE), listOf(CLEAR), listOf(CLEAR), listOf(BELOW)), reached)
  }

  @Test
  fun aFocusedChipAtEitherEdgeOfTheRowShowsItsWholeOutline() = runComposeUiTest {
    FilterRowBetweenNeighbours(this, WidthClass.Compact, fontScale = 1f)

    listOf(getString(Res.string.filter_has_lorebook), SORT_LABEL).forEach { chip ->
      assertFocusShowsWholeOutline(onNodeWithText(chip), RowWidth)
    }
  }
}
