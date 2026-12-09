package dev.marzahn.gloriana.ui.rendering.web.snapshots

import org.koin.dsl.module
import org.koin.plugin.module.dsl.single

internal val snapshotsUiModule = module {
  single<SnapshotCache>()
}
