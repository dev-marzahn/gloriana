package dev.marzahn.gloriana.ui.rendering.web.snapshots

import kotlin.test.fail

internal fun SnapshotResult.drawn(): SnapshotBitmap = when (this) {
  is SnapshotResult.Ready -> bitmap
  is SnapshotResult.Failed -> fail("The snapshot wasn't drawn: $reason")
  SnapshotResult.Unavailable -> fail("No snapshot can be drawn on this platform")
}
