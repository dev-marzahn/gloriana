package dev.marzahn.gloriana.ui.rendering.web.live

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import dev.marzahn.gloriana.ui.rendering.pipeline.MessagePipeline
import dev.marzahn.gloriana.ui.rendering.pipeline.RenderedMessage
import dev.marzahn.gloriana.ui.rendering.web.document.WebDocument
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotBitmap
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotDocument
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotEnvironment
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRequest
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlin.test.assertIs

internal class DrawnSnapshots(private val delegate: SnapshotRenderer) : SnapshotRenderer {
  private val latestHeight = MutableStateFlow(0)
  private lateinit var environment: SnapshotEnvironment

  val latestHeightPx: Int get() = latestHeight.value

  override suspend fun render(request: SnapshotRequest): SnapshotResult = delegate.render(request).also {
    if (request.offsetYPx == 0) {
      environment = request.environment
      latestHeight.value = it.drawn().contentHeightPx
    }
  }

  fun heightOf(markup: String): Int = runBlocking {
    val rendered = assertIs<RenderedMessage.Rendered>(MessagePipeline.renderStandalone(markup))
    val stylesheet = SnapshotDocument.baseStylesheet(environment, Color.Black.toArgb())
    val request = SnapshotRequest(WebDocument.build(rendered.tree, stylesheet), environment)
    delegate.render(request).drawn().contentHeightPx
  }

  private fun SnapshotResult.drawn(): SnapshotBitmap = assertIs<SnapshotResult.Ready>(this).bitmap
}
