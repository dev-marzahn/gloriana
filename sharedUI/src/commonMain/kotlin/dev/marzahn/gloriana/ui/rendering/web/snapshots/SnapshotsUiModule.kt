package dev.marzahn.gloriana.ui.rendering.web.snapshots

import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebCoordinator
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebViewHost
import dev.marzahn.gloriana.ui.rendering.web.live.UnsupportedLiveWebViewHost
import org.koin.dsl.module
import org.koin.plugin.module.dsl.single

internal val snapshotsUiModule = module {
  single<SnapshotCache>()
  single<LiveWebCoordinator>()
  single<LiveWebViewHost> { UnsupportedLiveWebViewHost }
}
