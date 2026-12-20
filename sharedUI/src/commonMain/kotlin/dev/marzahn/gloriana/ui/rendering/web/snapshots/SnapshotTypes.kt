package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.compose.ui.graphics.ImageBitmap
import dev.marzahn.gloriana.logic.settings.JavaScriptLevel
import dev.marzahn.gloriana.ui.rendering.blocks.BlockStates
import dev.marzahn.gloriana.ui.rendering.web.document.HighlightLook
import dev.marzahn.gloriana.ui.rendering.web.document.SectionLook
import dev.marzahn.gloriana.ui.rendering.web.document.WebPage

object SnapshotConstants {
  const val MAX_SNAPSHOT_HEIGHT_PX: Int = 4_096
  const val MAX_TILE_HEIGHT_PX: Int = 2_048
  const val BYTES_PER_MIB: Long = 1_024L * 1_024L
  const val DESKTOP_CACHE_BUDGET_BYTES: Long = 256L * BYTES_PER_MIB
  const val ANDROID_MEMORY_CLASS_DIVISOR: Long = 4L
  const val BYTES_PER_PIXEL: Long = 4L

  fun androidBudgetBytes(memoryClassMb: Int): Long =
    (memoryClassMb.coerceAtLeast(1).toLong() * BYTES_PER_MIB) / ANDROID_MEMORY_CLASS_DIVISOR
}

fun interface SnapshotCacheBudget {
  fun budgetBytes(): Long
}

data class SnapshotTheme(
  val dark: Boolean,
  val linkColorArgb: Int,
  val sections: SectionLook,
  val highlights: HighlightLook,
)

data class SnapshotEnvironment(
  val theme: SnapshotTheme,
  val fontSizeCssPx: Float,
  val density: Float,
  val widthPx: Int,
  val loadImages: Boolean,
) {
  init {
    require(fontSizeCssPx > 0f && fontSizeCssPx.isFinite()) { "fontSizeCssPx must be positive and finite" }
    require(density > 0f && density.isFinite()) { "density must be positive and finite" }
    require(widthPx > 0) { "widthPx must be positive" }
  }
}

data class SnapshotKey(
  val htmlHash: String,
  val textColorArgb: Int,
  val tileIndex: Int = 0,
  val javaScriptRequested: Boolean = false,
) {
  init {
    require(htmlHash.isNotEmpty()) { "htmlHash must not be empty" }
    require(tileIndex >= 0) { "tileIndex must be non-negative" }
  }
}

data class SnapshotLinkRect(
  val url: String,
  val leftPx: Float,
  val topPx: Float,
  val rightPx: Float,
  val bottomPx: Float,
) {
  fun contains(xPx: Float, yPx: Float): Boolean =
    xPx in leftPx..rightPx && yPx in topPx..bottomPx
}

data class SummaryRow(val id: String, val open: Boolean, val bounds: androidx.compose.ui.geometry.Rect, val row: Int)

class SnapshotBitmap(
  val image: ImageBitmap,
  val widthPx: Int,
  val heightPx: Int,
  val contentHeightPx: Int,
  val offsetYPx: Int = 0,
  val links: List<SnapshotLinkRect> = emptyList(),
  val summaries: List<SummaryRow> = emptyList(),
  val probeLimitReached: Boolean = false,
  val heightMeasured: Boolean = true,
) {
  init {
    require(widthPx > 0) { "widthPx must be positive" }
    require(heightPx > 0) { "heightPx must be positive" }
    require(offsetYPx >= 0) { "offsetYPx must be non-negative" }
    require(contentHeightPx >= offsetYPx + heightPx) {
      "contentHeightPx must be at least offsetYPx + heightPx"
    }
  }

  val byteSize: Long get() = widthPx.toLong() * heightPx.toLong() * SnapshotConstants.BYTES_PER_PIXEL

  fun linkAt(xPx: Float, yPx: Float): String? =
    links.firstOrNull { it.contains(xPx, yPx) }?.url
}

data class SnapshotRequest(
  val page: WebPage,
  val environment: SnapshotEnvironment,
  val javaScriptRequested: Boolean = false,
  val maxHeightPx: Int = SnapshotConstants.MAX_SNAPSHOT_HEIGHT_PX,
  val offsetYPx: Int = 0,
) {
  init {
    require(maxHeightPx > 0) { "maxHeightPx must be positive" }
    require(offsetYPx >= 0) { "offsetYPx must be non-negative" }
  }
}

sealed interface SnapshotResult {
  data class Ready(val bitmap: SnapshotBitmap) : SnapshotResult

  data class Failed(val reason: String = "") : SnapshotResult {
    companion object {
      fun from(failure: Throwable): Failed = Failed(
        listOfNotNull(failure::class.simpleName, failure.message?.takeIf { it.isNotBlank() }).joinToString(": "),
      )
    }
  }

  data object Unavailable : SnapshotResult
}

interface SnapshotRenderer {
  suspend fun render(request: SnapshotRequest): SnapshotResult
}

object UnsupportedSnapshotRenderer : SnapshotRenderer {
  override suspend fun render(request: SnapshotRequest): SnapshotResult = SnapshotResult.Unavailable
}

enum class WebScriptStatus {
  AllowedOrNone,
  ScriptsOff,
  GateBlocked,
  AskToRun,
}

data class JavaScriptPolicy(
  val level: JavaScriptLevel = JavaScriptLevel.Off,
  val chatScriptsAllowed: Boolean = false,
  val gateAllowed: Boolean = false,
) {
  fun scriptStatus(hasScript: Boolean): WebScriptStatus = when {
    !hasScript -> WebScriptStatus.AllowedOrNone
    level == JavaScriptLevel.Off -> WebScriptStatus.ScriptsOff
    !gateAllowed -> WebScriptStatus.GateBlocked
    level == JavaScriptLevel.ChatAfterFirstScript && !chatScriptsAllowed -> WebScriptStatus.AskToRun
    else -> WebScriptStatus.AllowedOrNone
  }

  fun requestsJavaScript(hasScript: Boolean): Boolean =
    hasScript && scriptStatus(hasScript) == WebScriptStatus.AllowedOrNone
}

data class WebTierDisplay(
  val javaScript: JavaScriptPolicy = JavaScriptPolicy(),
  val blockStates: BlockStates,
)
