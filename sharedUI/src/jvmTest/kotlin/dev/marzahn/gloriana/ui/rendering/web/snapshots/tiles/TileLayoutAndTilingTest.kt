package dev.marzahn.gloriana.ui.rendering.web.snapshots.tiles

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebCoordinator
import dev.marzahn.gloriana.ui.rendering.web.live.UnsupportedLiveWebViewHost
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotBitmap
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotCache
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotConstants
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotDocument
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotEnvironment
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotKey
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotVariant
import dev.marzahn.gloriana.ui.rendering.web.snapshots.TestTier2SnapshotMessage
import dev.marzahn.gloriana.ui.rendering.web.snapshots.UnsupportedSnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.VariantSnapshots
import dev.marzahn.gloriana.ui.rendering.web.snapshots.testSnapshotTheme
import dev.marzahn.gloriana.ui.rendering.web.snapshots.testTile
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TileLayoutAndTilingTest {
  private val tallMarkup = "<style>.tall{display:grid;}</style><div class=\"tall\">Tall fixture</div>"

  private fun env(widthPx: Int = 320): SnapshotEnvironment = SnapshotEnvironment(
    theme = testSnapshotTheme(dark = false, linkColorArgb = 0xFF112233.toInt()),
    fontSizeCssPx = 16f,
    density = 1f,
    widthPx = widthPx,
    loadImages = false,
  )

  @Test
  fun `messages up to 4096 px use a single snapshot and taller messages slice into 2048 px tiles`() {
    assertFalse(TileLayout.isTiled(4_096))
    assertTrue(TileLayout.isTiled(4_097))

    val single = TileLayout.slicesFor(4_096)
    assertEquals(listOf(TileSlice(index = 0, offsetYPx = 0, heightPx = 4_096)), single)

    val boundary = TileLayout.slicesFor(4_097)
    assertEquals(
      listOf(
        TileSlice(index = 0, offsetYPx = 0, heightPx = 2_048),
        TileSlice(index = 1, offsetYPx = 2_048, heightPx = 2_048),
        TileSlice(index = 2, offsetYPx = 4_096, heightPx = 1),
      ),
      boundary,
    )

    val even = TileLayout.slicesFor(6_144)
    assertEquals(
      listOf(
        TileSlice(index = 0, offsetYPx = 0, heightPx = 2_048),
        TileSlice(index = 1, offsetYPx = 2_048, heightPx = 2_048),
        TileSlice(index = 2, offsetYPx = 4_096, heightPx = 2_048),
      ),
      even,
    )
  }

  @Test
  fun `requiredSliceRanges covers the real bottom-anchored viewport including a short final tile`() {
    val slices = TileLayout.slicesFor(10_241)
    assertEquals(6, slices.size)
    assertEquals(1, slices.last().heightPx)

    val ranges = SnapshotTiles.requiredSliceRanges(
      slices = slices,
      previousHeightPx = 400,
      visibleBand = VisibleBand(localTopPx = 0f, localBottomPx = 400f, viewportHeightPx = 2_300f),
    )

    assertTrue(ranges.any { 3 in it && 4 in it && 5 in it }, "$ranges")
  }

  @Test
  fun `activeSliceIndices selects visible tiles plus prefetch band`() {
    val slices = TileLayout.slicesFor(6_144)

    assertEquals(
      0..0,
      TileLayout.activeSliceIndices(
        slices = slices,
        visibleLocalTopPx = 0f,
        visibleLocalBottomPx = 800f,
        prefetchPx = 800f,
      ),
    )

    assertEquals(
      0..1,
      TileLayout.activeSliceIndices(
        slices = slices,
        visibleLocalTopPx = 1_000f,
        visibleLocalBottomPx = 1_800f,
        prefetchPx = 800f,
      ),
    )

    assertEquals(
      1..2,
      TileLayout.activeSliceIndices(
        slices = slices,
        visibleLocalTopPx = 3_500f,
        visibleLocalBottomPx = 4_300f,
        prefetchPx = 800f,
      ),
    )

    assertEquals(
      IntRange.EMPTY,
      TileLayout.activeSliceIndices(
        slices = slices,
        visibleLocalTopPx = 0f,
        visibleLocalBottomPx = 0f,
        prefetchPx = 800f,
      ),
    )
  }

  @Test
  fun `snapshot cache stores each tile separately and remembers total content height`(): Unit = runBlocking {
    val environment = env(widthPx = 10)
    val tileBytes = 10L * 2_048L * SnapshotConstants.BYTES_PER_PIXEL
    val cache = SnapshotCache(maxBytes = tileBytes * 2)
    val tile0 = testTile(contentHeightPx = 6_144, offsetYPx = 0)
    val tile1 = testTile(contentHeightPx = 6_144, offsetYPx = 2_048)
    val tile2 = testTile(contentHeightPx = 6_144, offsetYPx = 4_096)

    val k0 = SnapshotKey("hash", 0xFF000000.toInt(), tileIndex = 0)
    val k1 = SnapshotKey("hash", 0xFF000000.toInt(), tileIndex = 1)
    val k2 = SnapshotKey("hash", 0xFF000000.toInt(), tileIndex = 2)

    cache.put(k0, environment, tile0)
    cache.put(k1, environment, tile1)
    assertEquals(6_144, cache.lastKnownHeightPx("hash", environment))
    assertEquals(2, cache.entryCount())

    cache.put(k2, environment, tile2)
    assertNull(cache.get(k0, environment))
    assertNotNull(cache.get(k1, environment))
    assertNotNull(cache.get(k2, environment))
  }

  @Test
  fun `a cached picture of another slice is no tile, even under the slice's own key`() = runBlocking {
    val environment = env(widthPx = 10)
    val cache = SnapshotCache(maxBytes = 1_024L * 1_024L)
    val rendered = assertIs<RenderedMessage.Rendered>(MessagePipeline.renderStandalone(tallMarkup))
    val key = SnapshotKey("hash", 0xFF000000.toInt())
    val headStyle = SnapshotDocument.headStyle(environment, key.textColorArgb)
    val variant = SnapshotVariant(key, choices = emptyMap(), rendered.tree, headStyle)
    val snapshots = VariantSnapshots(environment, UnsupportedSnapshotRenderer, cache)
    val slice = TileSlice(index = 1, offsetYPx = 2_048, heightPx = 2_048)
    suspend fun cachedAfter(picture: SnapshotBitmap): SnapshotBitmap? {
      cache.put(key.copy(tileIndex = slice.index), environment, picture)
      return snapshots.cachedTile(variant, slice)
    }
    val sameSlice = testTile(contentHeightPx = 6_144, offsetYPx = 2_048)

    assertNull(cachedAfter(testTile(contentHeightPx = 6_144, offsetYPx = 0)))
    assertNull(cachedAfter(testTile(contentHeightPx = 6_144, offsetYPx = 2_048, ImageBitmap(10, 1_000))))
    assertSame(sameSlice, cachedAfter(sameSlice))
  }

  @HeavyUi
  @Test
  fun `tall message renders tiles on demand as it scrolls into view`() = runComposeUiTest {
    val totalHeightPx = 6_144
    val renderedOffsets = mutableListOf<Int>()
    val renderer = object : SnapshotRenderer {
      override suspend fun render(request: SnapshotRequest): SnapshotResult {
        renderedOffsets += request.offsetYPx
        val height = if (request.offsetYPx == 0) {
          SnapshotConstants.MAX_TILE_HEIGHT_PX
        } else {
          minOf(request.maxHeightPx, totalHeightPx - request.offsetYPx)
        }
        val image = ImageBitmap(request.environment.widthPx, height)
        return SnapshotResult.Ready(testTile(totalHeightPx, request.offsetYPx, image))
      }
    }
    val cache = SnapshotCache(maxBytes = 64L * 1_024L * 1_024L)
    val rendered: RenderedMessage.Rendered = assertIs(MessagePipeline.renderStandalone(tallMarkup))
    lateinit var scrollState: androidx.compose.foundation.ScrollState

    setContent {
      scrollState = rememberScrollState()
      CompositionLocalProvider(LocalDensity provides Density(density = 1f, fontScale = 1f)) {
        GlorianaTheme(WidthClass.of(400.dp)) {
          Box(Modifier.size(320.dp, 600.dp).verticalScroll(scrollState)) {
            TestTier2SnapshotMessage(
              rendered = rendered,
              style = GlorianaTheme.type.message,
              color = GlorianaTheme.colors.text,
              modifier = Modifier.fillMaxWidth(),
              renderer = renderer,
              cache = cache,
              liveCoordinator = LiveWebCoordinator(),
              liveHost = UnsupportedLiveWebViewHost,
            )
          }
        }
      }
    }

    waitUntil(timeoutMillis = 5_000L) { renderedOffsets.contains(0) }
    waitForIdle()
    onNodeWithTag("tile-image-0").assertExists()
    onNodeWithTag("tile-placeholder-0").assertDoesNotExist()
    assertFalse(renderedOffsets.contains(4_096))

    runBlocking { scrollState.scrollTo(2_000) }
    waitUntil(timeoutMillis = 5_000L) { renderedOffsets.contains(2_048) }
    onNodeWithTag("tile-image-1").assertExists()
    onNodeWithTag("tile-placeholder-1").assertDoesNotExist()

    runBlocking { scrollState.scrollTo(4_200) }
    waitUntil(timeoutMillis = 5_000L) { renderedOffsets.contains(4_096) }
    onNodeWithTag("tile-image-2").assertExists()
    onNodeWithTag("tile-placeholder-2").assertDoesNotExist()

    assertEquals(3, runBlocking { cache.entryCount() })
  }
}
