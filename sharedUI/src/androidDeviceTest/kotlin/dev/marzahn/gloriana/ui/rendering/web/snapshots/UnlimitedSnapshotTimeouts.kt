package dev.marzahn.gloriana.ui.rendering.web.snapshots

import kotlin.time.Duration

internal val UNLIMITED_SNAPSHOT_TIMEOUTS = SnapshotTimeouts(
  load = Duration.INFINITE,
  extentRead = Duration.INFINITE,
  linkEval = Duration.INFINITE,
)
