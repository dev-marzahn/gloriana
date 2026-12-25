package dev.marzahn.gloriana.ui.rendering.web.snapshots

import androidx.compose.ui.graphics.ImageBitmap

fun testSnapshot(widthPx: Int, heightPx: Int, targets: SnapshotTargets = SnapshotTargets()): SnapshotBitmap =
  SnapshotBitmap(ImageBitmap(widthPx, heightPx), ContentHeight(heightPx, measured = true), targets = targets)

fun testTile(contentHeightPx: Int, offsetYPx: Int, image: ImageBitmap = ImageBitmap(10, 2_048)): SnapshotBitmap =
  SnapshotBitmap(image, ContentHeight(contentHeightPx, measured = true), offsetYPx)
