# Contributing

## Prerequisites

- A JDK. Gradle downloads JDK 25 for its daemon if needed (`gradle/gradle-daemon-jvm.properties`).
- The Android SDK, with its path in `local.properties` (`sdk.dir=…`). The Android targets compile in every build.
- Node.js (`node` on `PATH`), used by `:sharedLogic:jvmTest` to generate the import and search test fixtures (`tools/import-search-fixtures/generate.mjs`).

## Running

- Desktop: `./gradlew :desktopApp:run`. The run is the desktop's debuggable build: it sets the system property
  `gloriana.debuggable=true`; a packaged app never sets it.
- Android: `./gradlew :androidApp:installDebug` with a device or emulator attached, then open Gloriana. The debug
  build installs as `dev.marzahn.gloriana.debug`, beside a release install of `dev.marzahn.gloriana`.

See [Privacy](README.md#privacy) for Android's backup policy.

## Releases

The version is `gloriana.version` in `gradle.properties`, used by every app. It follows epoch semantic versioning: the
first number is EPOCH × 100 + MAJOR, then MINOR and PATCH. For example, `100.1.0` has epoch 1 and major 0. The
version code is first × 10000 + MINOR × 100 + PATCH, so MINOR and PATCH stay below 100. Tag the release `v<version>`.
The [release workflow](#ci) checks the tag against `gloriana.version`.

Android builds one APK per ABI (`arm64-v8a`, `armeabi-v7a`, `x86_64`). Each APK's version code is the version code
times 10 plus its ABI's number (`armeabi-v7a` 1, `arm64-v8a` 2, `x86_64` 3), so every ABI of one release can be
published side by side and a device gets its best match: `100.1.0` gives 10001001, 10001002 and 10001003. The version
is read only through `appVersion` in `build-logic`; `AppVersion` and `Abi` there turn it into the version codes,
refuse a version whose codes would pass Google Play's limit, and are tested there.

For rolling prereleases, `-Pgloriana.versionLabel=100.2.0+12.fa9720c` sets only the APK's `versionName`: 12 commits
since `v100.2.0`, at `fa9720c`. Android version codes and the desktop package version still use `gloriana.version`.
Download names use the channel (`gloriana-canary-arm64-v8a.apk`, `gloriana-nightly-linux-x64.deb`) instead of the
version, so links survive an update. Stable releases keep versioned names.

## Modules

Each module's code lives under its own package root, so a test can tell the modules apart by package.

- `sharedLogic` (`dev.marzahn.gloriana.logic`): the domain and everything below it (storage, networking), with no
  Compose. One package per feature, each holding its domain types, use cases and storage. A feature's Room entities
  and DAOs stay inside it: other features see its repositories and domain types only, so a feature can change its
  tables without touching another feature's code.
- `sharedUI` (`dev.marzahn.gloriana.ui`): Compose screens and their view models. A view model can expose several
  `StateFlow`s. For example, `RegexSetsViewModel` exposes `listing` and `importState` separately. Register
  Navigation 3 routes in `navigation/BackStack.kt` for back stack restoration. Put shared composables in
  `components`, theme definitions in `theme` and the app shell in `navigation`.
- `androidApp` (`dev.marzahn.gloriana.android`) and `desktopApp` (`dev.marzahn.gloriana.desktop`): each platform's
  entry point and its implementations of the platform seams (plain interfaces in common code), bound in that
  platform's Koin module.
- `stubHost` (`dev.marzahn.gloriana.stubhost`): a test host for AI provider requests, used by tests and QA. Never part
  of an app.
- `logicTesting` (`dev.marzahn.gloriana.logic.testing`): shared test helpers and [test tier annotations](#test-tiers).
- `detektRules` (`dev.marzahn.gloriana.detekt`): the project's own detekt rules.

## Build

Use the `conventions.*` plugins from `dev-marzahn/conventions` for Kotlin Multiplatform, Android and JVM builds,
detekt, Android Lint and test tiers. Keep Gloriana-specific settings in the `gloriana.*` plugins in `build-logic`.
For example, `gloriana.android-app` configures release signing, and `gloriana.jcef` provisions the JetBrains Runtime
with JCEF for running and packaging the desktop app (`jbr` in `gradle/libs.versions.toml`).

All targets compile to Java 17 bytecode. In common and Android code, use APIs available on Android 8 (API 26).
A method can compile against the JDK but fail on an older phone. The shared `NewApi` rule in detekt flags calls
such as `java.time.Duration.toSecondsPart()`, which needs API 31.

Tests in `sharedLogic` and `sharedUI` go in `jvmTest`: the modules have no Android host tests, so a `commonTest` would
run on the JVM only and make the Android plugin warn.

## Dependency injection

Koin, one module per layer: `logicModule` (`sharedLogic`), `uiModule` (`sharedUI`) and each app's platform module.
Each app has one app module (`androidAppModule`, `desktopAppModule`) that includes all three; the app starts Koin with
it, and a `verify()` test per platform (`AndroidGraphTest`, `DesktopGraphTest`) checks that every definition in it
resolves. `sharedUI` applies the Koin compiler plugin and uses its DSL (`viewModel<LibraryViewModel>()`), which wires
constructors at compile time; `sharedLogic` and the apps don't apply it and call constructors in `single { … }`
lambdas, which the `verify()` tests read. The plugin's own graph check is off: it cannot yet follow modules declared in
other Gradle modules, so the `verify()` tests are the graph check. A feature whose implementation is shared JVM code
(`jvmSharedMain`) exposes its Koin module to common code through one `internal expect val` (`cardFilesModule`,
`vaultModule`, `debugModule`).

Debuggable-build hooks live in `logic.debug`: `DebugHooks` reads `debug/hooks.properties` (nothing in a release build)
and is the one binding of `Faults` and `DebugSwitches`. A write with fault points takes `Faults` and passes
`FaultPoint`s; a feature's switches are a `DebugSwitch` enum; both keys name their feature
(`fault.characters.DeleteRowRemoved=kill`, `fault.keys.NewKeysetStaged=fail`, `characters.import.hold=on`,
`assets.purge.now=on`, `keys.passphrase=on`).

## Storage

The library is one Room database, `GlorianaDatabase` in `sharedLogic`'s `storage` package, on the bundled SQLite
driver in WAL mode. Each platform's Koin module binds the database its builder makes (`androidGlorianaDatabase`,
`desktopGlorianaDatabase`). Both pass Room's generated `GlorianaDatabase_Impl` as the factory, so nothing finds it by
reflection and the desktop release's ProGuard keeps it. The SQLite rules in `desktopApp/proguard-rules.pro` keep the
bundled driver's native methods and the `SQLiteException(String)` constructor.
`DatabaseOpenedAtStart` opens the database at start on the app-wide `ApplicationScope` (`logic.app`). A failure
there goes to its `onFailure`, which in the app is `stopApp`: on Android the default crash handler, on desktop the
stack trace and exit code 1. The file is `library.db`:

- Android: the app's files directory, `/data/data/dev.marzahn.gloriana/files/library.db`
  (`dev.marzahn.gloriana.debug` for the debug build).
- Desktop: `Gloriana` for release builds or `Gloriana Debug` for debug runs, under the OS application-data
  directory: `~/Library/Application Support/` on macOS, `%APPDATA%` on Windows,
  `$XDG_DATA_HOME` (or `~/.local/share`) on Linux.

Files a row points to (avatars, a Character Card's assets) are in `assets/<first two hex digits>/<SHA-256>` beside
`library.db`. `AssetStore` writes a file to `assets/staging` while hashing it, syncs it, and renames it into place only
after the import has read the whole file, so a stored file is never partial and is never changed; rows hold the hash.

Rules for library tables:

- **IDs and timestamps.** Use `IdFactory.newId()` when generating a UUID for a row. `UuidV7IdFactory` generates
  UUIDv7 values and `StorageConverters` stores UUIDs as 16-byte BLOBs. For a monotonic `updatedAt`, use
  `UpdatedAtClock.updatedAt(previous)`: the current time for a new row, otherwise the larger of the current time
  and the previous value plus one.
- **Group related writes in one transaction** (`useWriterConnection { it.immediateTransaction { … } }`).
- **Record tombstones in the delete transaction.** Use `Tombstones.record` for individual keys. For bulk
  deletes, see the `INSERT_TOMBSTONES … SELECT` queries in `ChatDao`. `MessageWrites.recall` records tombstones
  for the messages and their Swipes. To undo a recall, `restore` puts the rows back and drops their tombstones.
- **A feature's entities and DAOs stay in its package** (`dev.marzahn.gloriana.logic.<feature>`); other code sees its
  repositories and domain types. Only the `@Database` class in `logic.storage` lists them, and each feature binds its
  own DAOs in its own Koin module. `FeatureBoundaryTest` (Konsist) enforces it.
- **Every schema change is a migration with its test.** Bump `DATABASE_VERSION`, keep the exported schema in
  `sharedLogic/schemas`, add the migration to `migrations`, and test it with `MigrationHarness`: `createAt` the
  previous version and write rows, then `migrateToLatest` and read them back through the DAOs. Never
  `fallbackToDestructiveMigration`: without a migration Room refuses to open the database, and the file stays as it
  was (`GlorianaDatabaseTest` checks this for a file from a newer version).

## Strings

Every string the UI shows is a Compose resource in `sharedUI/src/commonMain/composeResources`, with plurals as plural
resources and arguments as placeholders, never joined from pieces, so the app can be translated without code changes.
The one Android resource string, the launcher label in `androidApp/src/main/res/values/strings.xml`, has to be an
Android resource; `LauncherLabelTest` keeps it equal to the Compose `app_name`.

## Look

The default theme uses [Elizabeth Design](https://github.com/dev-marzahn/elizabeth-design). To update the pin,
generated `ElizabethTokens.kt`, Android launch colours, static fonts and licences together, run this from the repo
root with the new release tag:

```sh
bash build-logic/elizabeth.sh v1.0.0
```

A full commit SHA works for an untagged release. If the release lacks a file or its launch colours can't be read,
the command stops before changing anything. Review the diff, update third-party notices if versions changed,
and commit the files together. Without an argument the same command compares them with `build-logic/elizabeth.version`
using Git, as CI does. Normal builds use the checked-in files offline. Don't edit the generated file: change the
source upstream or adjust how `ui/theme` maps it into the default `LookTokens`.

- **Tokens only.** No screen names a colour, font, radius, spacing, shadow or duration: it reads them through
  `GlorianaTheme` (`colors`, `fonts`, `shapes`, `shadows`, `type`, `spacing`, `motion`, `chat`).
  `LookTokens` holds a light and a dark `LookSet` with all of them, Material's container and fixed roles included, so a
  theme can replace the whole look at run time. Material You's dynamic colour is not used.
- **Wrappers only.** Screens use the `components` wrappers (`GlorianaButton`, `GlorianaIconButton`, `GlorianaSwitch`,
  `ListRow`, `SearchField`, `GlorianaSheet` and the rest), never the Material component directly: the wrappers give
  each one its token colours, its hover and pressed fills and its keyboard focus ring (`Modifier.focusRing`), and keep
  its shadow and ring on the drawn shape, inside the touch target. Material's ripple is off; a plain clickable takes
  `GlorianaIndication(shape)` for its own shape. A disabled control draws with `Color.disabled()` (or
  `disabledUnless(enabled)`).
- **Work while a list is shown.** A top-level list that acts on the shell from background work (an import opening the
  page it made) runs that work in `WhileRootShown(destination)`: it runs only while that destination is current and
  its root is on screen, not while it fades out or a pushed screen slides over it. Pages go through a `PageOpener`,
  which opens a page only while a list shows and hands back any page the list left before opening, so the importer
  shows its Snackbar instead.
- **Width classes.** `WidthClass` (compact under 600 dp, medium to 839 dp, expanded from 840 dp) comes from the
  window's width and carries the policies that depend on it: the `Navigation` (bar, labelled rail, or the workbench of
  rail, top bar, list pane and detail pane), the `SheetStyle`, and `pointerDense` (expanded's denser type and controls,
  with no 48 dp touch-target padding).
- **Top-level screens** start with `TopLevelScreen`. At compact and medium widths the title stays pinned
  above the list. On the workbench, `TopLevelScreen` draws the top bar, the list pane and the detail pane, which
  shows the pushed screen or, with nothing pushed, the Nothing picked block. Its `TopLevelContent` is either `Empty`
  (one `EmptyBlock`, no Create) or `Items` (the list, its Nothing picked block and an optional `TitleCreate` action).
  Screens navigate through `LocalShellNavigator`; each `Destination` keeps its own back stack there.
- **Back and Escape.** A pushed screen pops on system Back, on Escape (desktop) and with the predictive gesture. System
  Back on a destination's root goes to Chats; Escape on a root does nothing.
- **Unsaved changes.** A page that edits a copy calls `GuardUnsavedChanges(route, page)` with an `UnsavedPage` while
  something differs from what is stored. Use `ShellNavigator.leaving` to check for unsaved changes before dropping
  pages. To bypass that check, `closeWithoutAsking(destination, shown)` removes a pushed page and those above it;
  `replaceWithoutAsking(destination, shown, with)` replaces a pushed page in place. On desktop, closing the window
  and the system quit go through `QuitRequests`, which ask once for every page still holding changes and quit at
  once when none does. The question sits above the keys gate, so quitting works at the unlock screen too.
- **The edited copy** is one `UnsavedCopy` (`ui/state`) per page: the stored value it follows, the user's edits as
  `DraftEdit`s replayed over it, and the running save. A write from elsewhere lands under the open edits; a later
  edit to the same field replaces the earlier one; edits made during a save stay over the saved value. Feed it
  every stored emission with `storedNow`, from the one collector that reads the row.
- **Detail pages** are built from `DetailPage` (scroll, padding, the back button by width), `DetailHeader` or
  `PageTitle`, `SaveButton` and `DetailSkeleton` in `ui/components`; a key, value or address inside copy goes
  through `textWithCode`, which sets it in monospace.
- **Fonts and icons** are bundled resources: Literata, Inter and JetBrains Mono as static TTF files in `composeResources/font`, and
  Material Symbols Outlined (weight 400, grade 0) as vector drawables in `composeResources/drawable`, copied one by
  one as screens need them. Licence texts live in `composeResources/files/licenses` and `THIRD_PARTY_NOTICES.md`.

## Logs, keys and chats

No API key, custom header value or message text is ever logged, put in an error message, or sent anywhere but the
host the user set up for it. A log line can't be taken back once it is in a crash report or a shared bug report.
The `checkNoHttpLogging` task (part of `check`, from `gloriana.no-http-logging`) refuses Ktor's and OkHttp's HTTP
loggers on each app's shipped runtime classpath, and `NoHttpLoggingTest` checks production sources for their imports.
`KeysAtRestTest` saves a Connection with a marker key and header value through `ConnectionRepository`, searches
every file the app writes, with the database open, in UTF-8 and UTF-16, and the test's standard output and
`java.util.logging` output for the markers, then deletes the Connection and checks that no ciphertext of it opens.
`KeysAtRestDeviceTest` does the same in the Android app's data directory and its logcat; it repeats the JVM test's
small search helpers, since an Android test can't use the JVM test sources.

Keys and custom header values go through `KeyVault` (`logic.keys`) and nothing else:

- `seal` encrypts a value for a `SecretSlot` (a Connection's key, or one header of it by `HeaderName`) and `open`
  decrypts it for uses such as requests and stored-value checks. The Connection's id and lower-case header name are bound into
  the ciphertext, so renaming a header means sealing its value again. Store the `SealedSecret` bytes; never keep the
  opened value in state. The vault clears every passphrase array it is given.
- Each Connection gets a data key in `keys/connections.json` on its first `seal`. Keep row writes and key cleanup
  under the same `ConnectionRepository` mutex (`rowAndDataKeyWrites`) so a save can't race an erase. After a
  delete commits, the repository calls `DataKeyErasure.erase`. If a save may have created or left behind a data
  key, `eraseUnlessStoredValuesNeedIt` checks the stored row again. It keeps the key if the read fails.
- `findings` tells the screens which values can't be opened: a Connection with no data key on file, or a value `open`
  found missing. A screen that shows held values collects `KeyVault.secretChecks(connections)` (`logic.connection`):
  it opens each held value when the keyset opens and again when the held values change, so a value sealed under a data
  key a reset or Start over erased reads as missing after a restart too, without a send failing first.
  `Connection.secretsState` turns the findings and the vault state into what a row or page shows. For reset and
  Start over warnings, use `KeyFindings.countHolding(connections)` to leave out values already erased.
- At launch the keys gate calls `prepare(KeysOpening.IfPassphraseProtected)` to check for a passphrase without
  asking the keychain. In Settings, `prepare(KeysOpening.IfStored)` returns the current state if both the
  Connection and Janitor data key checks return false. If either check returns true or throws `IOException`,
  the vault tries to open an existing keyset.
- At startup, `DataKeysSweptAtStart` triggers a sweep. `StoredConnections` lists the Connections that need data
  keys. The sweep removes unlisted Connection keys, including any left after a crash between delete and erase.
  If the sweep fails, `StartSweep` retries on later vault calls. Once `seal` or a Janitor session save obtains
  a data key, further cleanup by the sweep waits until the next launch.
- Distinguish `OpenResult.Missing` from `OpenResult.Blocked` before offering recovery. `KeysBlocked.Unreadable`
  means `DeviceDamaged` or `DeviceKeyNotFound`. Retry an unconfirmed keychain lookup before choosing Start over.
  Reserve `reset` for `Locked` or `PassphraseDamaged`.
- One app instance per library. A second desktop instance on the same library can sweep the data key of a Connection
  the first is still saving, so that value reads as missing.
- The vault owns the keyset file and opens it only when a key is needed (`prepare()` defaults to `KeysOpening.Always`). The file's name
  records what wraps it (`keys/keyset-device.json` or `keys/keyset-passphrase.json`), so even a damaged file keeps its
  protection. The platform's `DeviceKeyStore` holds named keys: an AES-GCM key in the Android Keystore, or a secret in
  the OS keychain through java-keyring on desktop; the device keyset's header names its key. A lookup answers `Found`,
  `Lost` (confirmed gone or invalidated, so the vault attempts replacement), `Unconfirmed` (the Secret Service
  reports D-Bus errors as not found; the state is `DeviceKeyNotFound`, retried at each use), `Unusable` (an entry that
  isn't a key), `Unreachable` (retried at the next use) or `NoStore`. A key that is there but doesn't open the keyset,
  an unusable entry or a damaged device file give `DeviceDamaged`. In `DeviceDamaged` and `DeviceKeyNotFound` the user
  can start over with `replaceDeviceKeyset`. Each new device keyset uses a fresh key name. The vault deletes
  the old key after installing the file. On desktop it reads the new key back before writing the keyset.
- Which store wraps the keyset is recorded in the file name, so a device that starts on the passphrase stays on it.
  Where no store exists the state is `NoKeychain`, `seal` answers `NeedsPassphrase` and `setPassphrase` sets one
  (Argon2id, at most the shipped cost, which needs the Android app's large heap); after a restart it is `Locked`,
  `seal` answers `Locked`, until `unlock`. `changePassphrase` wraps the same keyset under a new passphrase in one
  file replace and answers `NotAvailable` in a state it doesn't apply to or when the write fails; a failed write
  leaves the old file and keeps the vault as it was, so an unlocked vault stays unlocked and nothing asks for the
  passphrase again before the next launch. `reset` (a forgotten or damaged passphrase) and `replaceDeviceKeyset`
  (Start over) erase every data key first, then write the new keyset; the rows keep their ciphertext, which then
  reads as missing. They say which part happened: `Done`, `NothingChanged` (it doesn't apply, or the erase failed)
  or `KeysErasedKeysetKept` (the keys are gone but the old keyset is still the one on file, so the same step is
  offered again). In the debuggable Android build, `keys.passphrase=on` skips the Keystore for a fresh library;
  turned on over a Keystore keyset it leaves the vault `Unavailable`, so clear the app's data first.
- Files the vault keeps are written with `writeAtomically` (`logic.storage`): a temporary file, synced, renamed over
  the old one, then the directory synced where the file system allows it; new directories come from
  `createDirectoriesDurably`. A `.part` file a kill leaves in `keys/` is removed the next time the keyset is opened.
- `desktopApp/proguard-rules.pro` keeps what Tink, JNA and the keychain backends reach by reflection. Check a change to
  the rules or those libraries in a disposable VM with its own OS keychain and no shared application data.
  Changing `user.home` alone doesn't isolate the keychain. In the packaged desktop app, save a Connection with
  a made-up key, quit and relaunch. Check that the key still shows as saved. Discard the VM after the test.

## Calling a model

`ModelApi` (`logic.connection.api`) is the one way to ask a saved Connection for a reply: it takes the prompt as
role-tagged sections and a `Connection`, opens the key and header values from `KeyVault` just for the request, and
returns a flow of events (text, reasoning, usage, then one finish or one failure). `VaultModelApi.reply` rethrows
`CancellationException` and any `Throwable` that isn't an `Exception`. For other exceptions from the vault,
sampler settings or reply flow, it emits `ModelEvent.Failed(ModelApiError.Unexpected)`.
`ConnectionProbe` (same package) is the one way to try a Connection form before or without saving: Test and the
host's model list take a `ConnectionDraft` and the stored `Connection`, if any, refuse what the save would refuse
(the name aside; the model list also lets an empty model through), and store nothing.
`Connection.asDraft()` is the form as saved.

- `ConnectionDraft.check` (`logic.connection`) is the one check of what the save refuses, for the save and the probe:
  its `Ready` result holds the normalised fields and the `SecretSources`, where each key or header value comes from
  (typed, or a stored secret and its slot). Only the save turns sources into a `secretsPlan` for its target. Secret
  values are opened in one place, `openSecrets`, from sources, mapping a locked, missing or unavailable vault to its
  `ModelApiError`; `Connection.secretSources()` gives a saved Connection's.
- Each API format is one `FormatAdapter`: its path and model list target, its own headers, its key header, the
  request body (the Connection's custom body JSON merged over it with `mergedWith`) and the readers for a stream and a
  whole reply. A `StreamReader` keeps its own `ReplyState` and decides the final events, also when a stream ends early
  (`ended`). Custom headers come after the adapter's and replace one of the same name. Whether a reply streams is
  `ConnectionFields.streamValue`, the merged body's `stream`; the draft check refuses one that isn't a JSON boolean.
- `Sampler`, `SamplerRange` and each `ApiFormat`'s `samplerRanges` (`logic.connection`) are the one sampler model:
  the save checks and `mergeSamplers` both use them. A format sends only its own samplers; the Connection's value wins,
  and a global value goes only where it is inside the format's range. `sentValue`, beside the merge, says what a
  request sends for one sampler and where it comes from; the Preset sampler offer reads "sent now" from it.
- `headerFaults` (`logic.connection`) is the one header rule: the save refuses what it finds, and `HostCalls` refuses
  it again before sending. The key itself must pass `firstUnsendableCharacter`. The HTTP client trims spaces and tabs
  around a header value, so the checks look at the trimmed value, the draft check stores keys and header values
  trimmed, and the scrubber learns the trimmed form. A key of only spaces is refused; a header value of only spaces
  is sent empty, which HTTP allows.
- `HostCalls` catches `IOException` when sending a request or reading a response. It reports network failures as a
  `ModelApiError` in `HostReply.Failed` for whole replies or `HostEvent.Failed` for streams. Other exceptions
  propagate to the caller. `HostCalls` reads the stream from the response body with `readEventData` because Ktor's
  SSE plugin ends its flow quietly on a read error. The Connection's timeout is the
  connect and idle timeout, with no total timeout, and no redirect is followed. A request that isn't a chat reply (a
  model list) is built with `hostRequest` and sent through it too.
- Every host body that becomes an error (`KeyRejected`, `RateLimited`, `HostError`) goes through `Scrubber` where the
  error is made: `HostCalls` for a status, the `StreamReader` for an error in the stream, `ModelReplies` for an error
  in a 200 body. A successful reply is never scrubbed, since a short key would cut into its JSON. The scrubber is
  built from the secrets the request carries: every value sent under a credential header (each format's key header,
  `api-key`, `x-goog-api-key`), the Connection's key or a custom header that replaces it, and the token after an
  `Authorization` scheme, also JSON-escaped and percent-encoded. Other custom header values are not searched for.
- A stream stops being read at its format's last event (`StreamReader.over`), so nothing a host sends or fails after
  it reaches the caller.
- Plain `http` reaches private-network addresses only. The plain client never uses a proxy (`Proxy.NO_PROXY` and
  sockets made with it, since a bare `Socket` still asks the system for a SOCKS proxy), refuses an address literal
  that isn't private, and resolves names through `PrivateAddressesOnly`, which refuses a name unless every address
  is private; OkHttp connects only to the addresses it returns. Android's network security config permits
  cleartext and trusts system CAs only, so this check is the rule. Desktop sets `java.net.useSystemProxies` first
  thing in `main`, so `https` requests take the system proxy.
- Tests run the adapters against the stub host in-process (`startStubHost`), never a mock engine.

## Versions

Use the shared `conventions` catalog for dependencies it covers, including Kotlin and Compose. Keep the catalog
and plugin versions in sync in `settings.gradle.kts` and `build-logic/settings.gradle.kts`. For Gloriana's own
dependencies, use `libs` (`gradle/libs.versions.toml`).

For dependency updates, `renovate.json` extends the shared Renovate preset `github>dev-marzahn/conventions`.

Gradle's own JVM uses a 4 GB heap and 1 GB Metaspace (`gradle.properties`): Android, KSP and multiplatform compilations
run out of memory at Gradle's defaults (512 MB heap, 384 MB Metaspace). A user-home `gradle.properties` overrides this
locally, while CI and fresh checkouts rely on the repo setting.

## Checks

Run `./gradlew check` before you push. It compiles Android and desktop code and runs both [JVM test tiers](#test-tiers).
For the PR checks with just the fast tier, run `./gradlew fastCheck`. Both commands run the shared typed detekt
rules, `checkNoHttpLogging`, the Konsist architecture tests (`:sharedLogic:archTest`) and `:build-logic:check`.
Typed detekt needs the Android app's release compilation even in `fastCheck`.

**Android Lint runs separately.** Run `./gradlew lint` from the repo root to check your changes locally.
Neither `check` nor `fastCheck` runs Lint.

- Configure detekt and the Compose rules in `config/detekt/detekt.yml`. For example, use Material 3 instead of
  Material 2 and add any `CompositionLocal` to the allowlist.
- detekt also runs the project's own rules from `detektRules`, switched on in that module's bundled
  `config/config.yml`. `HardcodedUiText` checks selected UI text expressions, including `Text` and `BasicText`
  arguments, `contentDescription` values and notification titles. It flags literals containing letters after
  stripping recognised format specifiers. Test sources, `sharedLogic` and `stubHost` are out of its scope.
  `RawColor` fails on a colour literal: `Color(0x…)`, `Color` or `Color.hsv`/`hsl`/`rgb`/`argb`
  from numbers, or a named hue such as `Color.Red`; `Color.Black`, `Color.White` and `Color.Transparent` pass.
  `RawFontSize` fails on a raw `sp` size: `16.sp` or `TextUnit(…, TextUnitType.Sp)`. `RawAnimationDuration` fails on a
  timed animation: `tween`, `keyframes`, or `snap` with a delay. Each finding names the theme token to use instead:
  `GlorianaTheme.colors`, a `GlorianaTheme.type` style, a `GlorianaTheme.motion` spring. Test sources and the theme
  package (`ui/theme/`) are out of their scope.
- Lint ignores the checks that compare dependencies with the newest releases (`lint.xml`): a release elsewhere must
  not fail a build that passed. The app also skips `ChromeOsAbiSupport`, which can't read the ABI list from
  `Abi` (the list holds `x86_64`).

While you work, run the narrowest task that covers your change, such as `./gradlew :desktopApp:detekt`.
Use `./gradlew heavyTest` for the heavy tier alone.

Set `BUILD_SLOT_CPUS` to the build's CPU budget (defaults to 2 when unset); parallel test forks run at half the slot's
CPUs (rounding up, so 1 at 2 CPUs, 3 at 5, 4 at 8). Every test JVM runs with a heap cap from the convention plugins.

To run the instrumented tests for `androidApp`, `sharedLogic` and `sharedUI`, connect an Android device or
start an emulator, then run `./gradlew deviceTest` from the repo root.

The nightly and release workflows run the device tests on emulators. Both workflows fail before publication
if a device test or heavy JVM test fails or Android Lint reports an error.

### Test tiers

JVM tests are split into two tiers:

- **Fast tier** (unannotated tests): unit and in-process tests with no browser (JCEF), no Compose UI rendering, no
  emulator, no Docker, no real network and no `xvfb`.
- **Heavy tier**: end-to-end (live JCEF), Compose UI, screenshot and any other slow test.

Mark a new heavy test class or function with one annotation from `dev.marzahn.gloriana.logic.testing` naming its kind
(never a release); tests are grouped by feature through their package (`dev.marzahn.gloriana.ui.<feature>`), so a
single feature's heavy tests can be selected with `--tests 'dev.marzahn.gloriana.ui.<feature>.*'`:

- `@HeavyE2e` for end-to-end and live-browser tests (live JCEF tests also carry `@Tag(JCEF_LIVE_TAG)` so they run in
  the isolated `jvmJcefTest` JVM).
- `@HeavyUi` for Compose UI tests (`runComposeUiTest`, `ImageComposeScene`). Tag at method level when a test class
  mixes pure unit tests and Compose UI tests.
- `@HeavyScreenshot` for screenshot capture and pixel-comparison tests.
- `@HeavySlow` for any other slow test that does not fit the three kinds above.

Each annotation applies the JUnit tag `heavy` and its kind tag (`e2e`, `ui`, `screenshot` or `slow`). `fastTest`
excludes `heavy` and `jcef-live`; `heavyTest` includes `heavy` and runs `:sharedUI:jvmJcefTest`; `check` runs every
JVM test in both tiers.

## CI

GitHub Actions runs the workflows in `.github/workflows`:

| Workflow | Trigger | Result |
| --- | --- | --- |
| `build.yml` | Pull request or push to `main` | `fastCheck`, an Elizabeth Design comparison and the shared conventions drift check |
| `canary.yml` | Push to `main` | Rolling `canary` prerelease without waiting for the heavy tests |
| `nightly.yml` | Daily at 03:00 UTC or manual dispatch on `main` | Rolling `nightly` prerelease after the [checks](#checks) for publication |
| `release.yml` | Push of a tag matching `v[0-9]*.[0-9]*.[0-9]*` | Versioned GitHub Release after the tagged commit passes the [publication checks](#checks) |

If a nightly passed on the same commit, the scheduled nightly skips it and the release workflow reuses that
result instead of rerunning the checks. To rebuild the same commit, run the nightly manually on `main`.

Canary, nightly and release use `package-apps.yml` for APKs, desktop installers and `SHA256SUMS`. Pull requests
that match the packaging workflows' path filters run CI script tests and unsigned builds without publishing.
To retry a rolling prerelease, rerun the whole workflow. Publication needs a fresh packaging check that the
commit is at or ahead of the channel tag, so a retry can't roll back a later build.

When updating the shared workflows from `dev-marzahn/conventions`, check the `uses:` pins in all four workflows.
