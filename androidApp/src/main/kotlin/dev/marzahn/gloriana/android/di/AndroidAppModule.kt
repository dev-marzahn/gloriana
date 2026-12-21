package dev.marzahn.gloriana.android.di

import android.content.pm.ApplicationInfo
import android.os.storage.StorageManager
import dev.marzahn.gloriana.android.AndroidAvatarTranscoder
import dev.marzahn.gloriana.android.LocalNetworkPermission
import dev.marzahn.gloriana.android.janitor.AndroidJanitorSignInWebViewHost
import dev.marzahn.gloriana.android.janitor.AndroidJanitorWebStorage
import dev.marzahn.gloriana.android.keys.AndroidKeystoreKeys
import dev.marzahn.gloriana.android.keys.KeystoreKeyStore
import dev.marzahn.gloriana.android.keys.PassphraseSwitch
import dev.marzahn.gloriana.android.tasks.AndroidKeepAlive
import dev.marzahn.gloriana.android.tasks.NoticeDrawing
import dev.marzahn.gloriana.android.tasks.TaskServiceStart
import dev.marzahn.gloriana.android.tasks.WakeLocks
import dev.marzahn.gloriana.logic.assets.CacheDirectory
import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.characters.AvatarTranscoder
import dev.marzahn.gloriana.logic.connection.api.LocalNetworkAccess
import dev.marzahn.gloriana.logic.contextlog.androidContextLogDatabase
import dev.marzahn.gloriana.logic.debug.DebuggableBuild
import dev.marzahn.gloriana.logic.di.logicModule
import dev.marzahn.gloriana.logic.janitor.signin.JanitorWebStorage
import dev.marzahn.gloriana.logic.keys.DeviceKeyStore
import dev.marzahn.gloriana.logic.storage.androidGlorianaDatabase
import dev.marzahn.gloriana.logic.tasks.KeepAlive
import dev.marzahn.gloriana.ui.di.uiModule
import dev.marzahn.gloriana.ui.janitor.signin.JanitorSignInWebViewHost
import dev.marzahn.gloriana.ui.rendering.web.AndroidJavaScriptGate
import dev.marzahn.gloriana.ui.rendering.web.JavaScriptGate
import dev.marzahn.gloriana.ui.rendering.web.androidWebViewPool
import dev.marzahn.gloriana.ui.rendering.web.live.AndroidLiveWebViewHost
import dev.marzahn.gloriana.ui.rendering.web.live.LiveWebViewHost
import dev.marzahn.gloriana.ui.rendering.web.snapshots.AndroidSnapshotBudget
import dev.marzahn.gloriana.ui.rendering.web.snapshots.AndroidSnapshotRenderer
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotCacheBudget
import dev.marzahn.gloriana.ui.rendering.web.snapshots.SnapshotRenderer
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.bind
import org.koin.dsl.module
import java.nio.file.Path

private val androidPlatformModule = module {
  single<LibraryDirectory> { LibraryDirectory { androidContext().filesDir.toPath() } }
  single<CacheDirectory> {
    val context = androidContext()
    val storage = context.getSystemService(StorageManager::class.java)
    object : CacheDirectory {
      override fun path(): Path = context.cacheDir.toPath()

      override fun allocatableBytes(directory: Path): Long =
        storage?.getAllocatableBytes(storage.getUuidForPath(directory.toFile()))
          ?: super.allocatableBytes(directory)

      override fun reclaimClearableCache(directory: Path, neededBytes: Long) {
        storage?.allocateBytes(storage.getUuidForPath(directory.toFile()), neededBytes)
      }
    }
  }
  single { androidGlorianaDatabase(androidContext(), get<LibraryDirectory>().path()) }
  single { androidContextLogDatabase(androidContext(), get<LibraryDirectory>().path()) }
  single<DebuggableBuild> {
    DebuggableBuild { androidContext().applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 }
  }
  single { AndroidAvatarTranscoder() } bind AvatarTranscoder::class
  single<DeviceKeyStore> { PassphraseSwitch(KeystoreKeyStore(AndroidKeystoreKeys()), get()) }
  single { TaskServiceStart.of(androidContext()) }
  single { WakeLocks.of(androidContext()) }
  single { NoticeDrawing.Strings }
  single { AndroidKeepAlive(get(), get(), get()) } bind KeepAlive::class
  single { LocalNetworkPermission.of(androidContext()) } bind LocalNetworkAccess::class
  single<SnapshotCacheBudget> { AndroidSnapshotBudget(androidContext()) }
  single<JavaScriptGate> { AndroidJavaScriptGate(androidContext()) }
  single { androidWebViewPool(androidContext(), get(), get()) }
  single<SnapshotRenderer> { AndroidSnapshotRenderer(get()) }
  single<LiveWebViewHost> { AndroidLiveWebViewHost(get()) }
  single<JanitorWebStorage> { AndroidJanitorWebStorage() }
  single<JanitorSignInWebViewHost> { AndroidJanitorSignInWebViewHost(get()) }
}

val androidAppModule = module {
  includes(logicModule, uiModule, androidPlatformModule)
}
