package dev.marzahn.gloriana.desktop.di

import dev.marzahn.gloriana.desktop.SkiaAvatarTranscoder
import dev.marzahn.gloriana.desktop.janitor.DesktopJanitorSignInProcessRunner
import dev.marzahn.gloriana.desktop.janitor.DesktopJanitorSignInProcesses
import dev.marzahn.gloriana.desktop.janitor.DesktopJanitorSignInRunner
import dev.marzahn.gloriana.desktop.janitor.DesktopJanitorSignInWebViewHost
import dev.marzahn.gloriana.desktop.janitor.DesktopJanitorWebStorage
import dev.marzahn.gloriana.desktop.keys.JavaKeyringKeychain
import dev.marzahn.gloriana.desktop.tasks.DesktopKeepAlive
import dev.marzahn.gloriana.desktop.tasks.ProcessActivities
import dev.marzahn.gloriana.logic.assets.CacheDirectory
import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.characters.AvatarTranscoder
import dev.marzahn.gloriana.logic.connection.api.LocalNetworkAccess
import dev.marzahn.gloriana.logic.connection.api.OpenLocalNetwork
import dev.marzahn.gloriana.logic.contextlog.desktopContextLogDatabase
import dev.marzahn.gloriana.logic.debug.DebuggableBuild
import dev.marzahn.gloriana.logic.di.logicModule
import dev.marzahn.gloriana.logic.janitor.signin.JanitorWebStorage
import dev.marzahn.gloriana.logic.keys.DeviceKeyStore
import dev.marzahn.gloriana.logic.keys.KeychainKeyStore
import dev.marzahn.gloriana.logic.storage.DesktopBuild
import dev.marzahn.gloriana.logic.storage.DesktopEnvironment
import dev.marzahn.gloriana.logic.storage.desktopGlorianaDatabase
import dev.marzahn.gloriana.logic.tasks.KeepAlive
import dev.marzahn.gloriana.ui.di.uiModule
import dev.marzahn.gloriana.ui.janitor.signin.JanitorSignInWebViewHost
import dev.marzahn.gloriana.ui.rendering.web.DesktopJavaScriptGate
import dev.marzahn.gloriana.ui.rendering.web.DesktopJcefApp
import dev.marzahn.gloriana.ui.rendering.web.DesktopJcefRuntime
import dev.marzahn.gloriana.ui.rendering.web.DesktopSandbox
import dev.marzahn.gloriana.ui.rendering.web.DesktopSandboxPolicy
import dev.marzahn.gloriana.ui.rendering.web.DesktopSnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.JavaScriptGate
import dev.marzahn.gloriana.ui.rendering.web.desktopJcefPool
import dev.marzahn.gloriana.ui.rendering.web.live.DesktopLiveWebViewHost
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebViewHost
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotCacheBudget
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotConstants
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRenderer
import org.koin.dsl.bind
import org.koin.dsl.module

private val desktopPlatformModule = module {
  single<LibraryDirectory> { LibraryDirectory { DesktopEnvironment.current().dataDirectory } }
  single<CacheDirectory> { CacheDirectory { DesktopEnvironment.current().cacheDirectory } }
  single { desktopGlorianaDatabase(get<LibraryDirectory>().path()) }
  single { desktopContextLogDatabase(get<LibraryDirectory>().path()) }
  single<DebuggableBuild> { DebuggableBuild { DesktopBuild.current() == DesktopBuild.Debuggable } }
  single { SkiaAvatarTranscoder() } bind AvatarTranscoder::class
  single<DeviceKeyStore> { KeychainKeyStore(JavaKeyringKeychain(service = DesktopBuild.current().directoryName)) }
  single<KeepAlive> { DesktopKeepAlive(ProcessActivities.forOs(System.getProperty("os.name"))) }
  single<LocalNetworkAccess> { OpenLocalNetwork }
  single<SnapshotCacheBudget> { SnapshotCacheBudget { SnapshotConstants.DESKTOP_CACHE_BUDGET_BYTES } }
  single<DesktopSandbox> {
    val resolved = DesktopSandboxPolicy.resolveForInProcessApp()
    DesktopSandbox { resolved }
  }
  single<DesktopJcefRuntime> {
    val decision = get<DesktopSandbox>().decision()
    object : DesktopJcefRuntime {
      override fun start() = DesktopJcefApp.start(decision)
      override fun disposeIfInitialized() = DesktopJcefApp.disposeIfInitialized()
    }
  }
  single { DesktopJcefLifecycle(get()) }
  single<JavaScriptGate> { DesktopJavaScriptGate(get<DesktopSandbox>().decision()) }
  single {
    get<DesktopJcefLifecycle>().track(desktopJcefPool(get(), get(), get<DesktopSandbox>().decision()))
  }
  single<SnapshotRenderer> { DesktopSnapshotRenderer(get()) }
  single<LiveWebViewHost> { DesktopLiveWebViewHost(get()) }
  single { DesktopJanitorSignInProcesses() }
  single<JanitorWebStorage> { DesktopJanitorWebStorage(get()) }
  single<DesktopJanitorSignInRunner> { DesktopJanitorSignInProcessRunner(get(), get()) }
  single<JanitorSignInWebViewHost> { DesktopJanitorSignInWebViewHost(get()) }
}

val desktopAppModule = module {
  includes(logicModule, uiModule, desktopPlatformModule)
}
