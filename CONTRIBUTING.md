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

The Android app keeps its data out of Android's cloud backup and device-to-device transfer (`allowBackup`, the
backup and data extraction rules): chats and keys stay on the device unless the user exports them.

## Releases

The version is `gloriana.version` in `gradle.properties`, used by every app. It follows epoch semantic versioning: the
first number is EPOCH × 100 + MAJOR, then MINOR and PATCH. The first release is `100.1.0` (epoch 1, major 0). The
version code is first × 10000 + MINOR × 100 + PATCH, so MINOR and PATCH stay below 100. A release is tagged
`v<version>`; the tag starts `release.yml`, which checks it against `gloriana.version` and requires that commit to have
a passing `nightly.yml` run.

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
- `sharedUI` (`dev.marzahn.gloriana.ui`): the Compose screens, one package per screen. Each screen has a `ViewModel`
  exposing one `StateFlow` of screen state, and a Navigation 3 route. Every route is registered in
  `navigation/BackStack.kt`, so the back stack survives a configuration change and process death. `theme` holds the
  look, `components` the shared composables every screen is built from, and `navigation` the app shell.
- `androidApp` (`dev.marzahn.gloriana.android`) and `desktopApp` (`dev.marzahn.gloriana.desktop`): each platform's
  entry point and its implementations of the platform seams (plain interfaces in common code), bound in that
  platform's Koin module.
- `stubHost` (`dev.marzahn.gloriana.stubhost`): a test host for AI provider requests, used by tests and QA. Never part
  of an app.
- `detektRules` (`dev.marzahn.gloriana.detekt`): the project's own detekt rules, run on every other module.

## Build

Every module's build is a few lines on top of the convention plugins in `build-logic`: `gloriana.kmp-library`,
`gloriana.android-app`, `gloriana.kotlin-jvm`, `gloriana.compose`, `gloriana.koin`, `gloriana.serialization`,
`gloriana.room` (Room, its compiler and the bundled SQLite driver), `gloriana.jcef` (the pinned JetBrains Runtime
`jbr` from `gradle/libs.versions.toml` that desktop runs and packages on, with JCEF; provisioned into
`~/.gradle/gloriana-jbr/` on first configuration so fresh checkouts build with the configuration cache on),
`gloriana.detekt` and `gloriana.detekt-core` (detekt without the project's own rules, for `detektRules` itself). They
hold the shared settings once: the SDK levels, the JVM level, warnings as errors, JUnit Platform for every JVM test,
lint and detekt.

Every target compiles to Java 11 and, off Android, against Java 11's class library (`-Xjdk-release`, `release`), so
desktop and shared code can't use a JDK method newer than Java 11. That alone doesn't keep shared code within what
Android 8 offers: some Java 11 methods (`List.of`, `String.isBlank`) need a newer Android. Lint's `NewApi` check on
the Android target catches those.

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
(`jvmShared`) exposes its Koin module to common code through one `internal expect val` (`cardFilesModule`,
`vaultModule`, `debugModule`).

Debuggable-build hooks live in `logic.debug`: `DebugHooks` reads `debug/hooks.properties` (nothing in a release build)
and is the one binding of `Faults` and `DebugSwitches`. A write with fault points takes `Faults` and passes
`FaultPoint`s; a feature's switches are a `DebugSwitch` enum; both keys name their feature
(`fault.characters.DeleteRowRemoved=kill`, `fault.keys.NewKeysetStaged=fail`, `characters.import.hold=on`,
`assets.purge.now=on`, `keys.passphrase=on`). Before the feature prefixes, the keys were `fault.<Point>`, `import.hold`
and `purge.now`; a hooks file with those does nothing now.

## Storage

The library is one Room database, `GlorianaDatabase` in `sharedLogic`'s `storage` package, on the bundled SQLite
driver in WAL mode. Each platform's Koin module binds the database its builder makes (`androidGlorianaDatabase`,
`desktopGlorianaDatabase`). Both pass Room's generated `GlorianaDatabase_Impl` as the factory, so nothing finds it by
reflection and the desktop release's ProGuard keeps it. `desktopApp/proguard-rules.pro` keeps only what the bundled
driver's native code reaches by name: its native methods, and the `SQLiteException(String)` constructor it throws.
`DatabaseOpenedAtStart` opens the database at start on the app-wide `ApplicationScope` (`logic.app`). A failure
there goes to its `onFailure`, which in the app is `stopApp`: on Android the default crash handler, on desktop the
stack trace and exit code 1. The file is `library.db`:

- Android: the app's files directory, `/data/data/dev.marzahn.gloriana/files/library.db`
  (`dev.marzahn.gloriana.debug` for the debug build).
- Desktop: the per-OS application-data directory, in `Gloriana`, or `Gloriana Debug` for the debuggable build, so a
  test run never touches a real library: `~/Library/Application Support/` on macOS, `%APPDATA%` on Windows,
  `$XDG_DATA_HOME` (or `~/.local/share`) on Linux.

Files a row points to (avatars, a Character Card's assets) are in `assets/<first two hex digits>/<SHA-256>` beside
`library.db`. `AssetStore` writes a file to `assets/staging` while hashing it, syncs it, and renames it into place only
after the import has read the whole file, so a stored file is never partial and is never changed; rows hold the hash.

Rules for every table:

- **IDs and timestamps come only from `IdFactory` and `UpdatedAtClock`.** Every row's `id` is a UUIDv7 from the
  factory, stored as a 16-byte BLOB. Every write sets `updatedAt` to `UpdatedAtClock.updatedAt(previous)`, the larger
  of now and the previous value plus one, so it only grows when the clock steps back. A write that also stores a
  time (`deletedAt`) reads `now()` once and passes it to `updatedAt(previous, now)`. Tests pass their own `Clock` or
  `IdFactory`. Nothing orders rows by `id`.
- **Every user action that writes is one transaction** (`useWriterConnection { it.immediateTransaction { … } }`), so
  a crash leaves the state before or after it.
- **Deletes are final and leave tombstones.** In the delete's transaction, call `Tombstones.record` once per removed
  row, join rows included: the `EntityType` and the row's key (its `id`, or a join row's two ids in column order).
  Each table keeps one constant for its name, used by both `@Entity(tableName = …)` and its `EntityType`. Deleting
  a key again updates its one tombstone. `record` runs in its own transaction, which joins the delete's as a
  savepoint.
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
  `GlorianaTheme` (`colors`, `fonts`, `shapes`, `shadows`, `type`, `spacing`, `motion`, `avatarGradients`, `chat`).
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
- **Top-level screens** start with `TopLevelScreen`. Below expanded it hands the title row to the list as its first
  item, so it scrolls with the list; on the workbench it draws the top bar, the list pane and the detail pane, which
  shows the pushed screen or, with nothing pushed, the Nothing picked block. Its `TopLevelContent` is either `Empty`
  (one `EmptyBlock`, no Create) or `Items` (the list, its Nothing picked block and an optional `createRoute`, which
  Create pushes). Screens navigate through `LocalShellNavigator`; each `Destination` keeps its own back stack there.
- **Back and Escape.** A pushed screen pops on system Back, on Escape (desktop) and with the predictive gesture. System
  Back on a destination's root goes to Chats; Escape on a root does nothing.
- **Unsaved changes.** A page that edits a copy calls `GuardUnsavedChanges(route, page)` with an `UnsavedPage` while
  something differs from what is stored. `ShellNavigator` asks before any pop, return to the root or `replaceTop` that
  would drop it, and Discard runs the page's `discard` first. Two moves never ask: `close(destination, route)`, for a
  page whose subject is gone (a deleted Connection), and `swap(destination, shown, with)`, for a page whose route
  changes under it (a new Connection's first Save turns its route into the saved one). On desktop, closing the window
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
loggers on each app's shipped runtime classpath, and `NoHttpLoggingTest` refuses their imports in any source.
`KeysAtRestTest` saves a Connection with a marker key and header value through `ConnectionRepository`, searches
every file the app writes, with the database open, in UTF-8 and UTF-16, and the test's standard output and
`java.util.logging` output for the markers, then deletes the Connection and checks that no ciphertext of it opens.
`KeysAtRestDeviceTest` does the same in the Android app's data directory and its logcat; it repeats the JVM test's
small search helpers, since an Android test can't use the JVM test sources.

Keys and custom header values go through `KeyVault` (`logic.keys`) and nothing else:

- `seal` encrypts a value for a `SecretSlot` (a Connection's key, or one header of it by `HeaderName`) and `open`
  decrypts it, only when a request is built. The Connection's id, and the header's name in lower case, are bound into
  the ciphertext, so renaming a header means sealing its value again. Store the `SealedSecret` bytes; never keep the
  opened value in state. The vault clears every passphrase array it is given.
- Each Connection has its own data key in `keys/connections.json`, made on its first `seal`. Call `erase` right after a
  Connection's delete commits, and after every save when the Connection's row, read again, holds no key or header
  value (a failed save of a new Connection, or a save that removed them all); never erase a data key that stored
  values still need. A row this version can't read counts as needing its key. Saves and deletes run one at a time
  inside `DataKeyErasure.oneAtATime`, the only place the erase can be called, so no other save commits between that
  read and the erase.
- `findings` tells the screens which values can't be opened: a Connection with no data key on file, or a value `open`
  found missing. A screen that shows held values collects `KeyVault.secretChecks(connections)` (`logic.connection`):
  it opens each held value when the keyset opens and again when the held values change, so a value sealed under a data
  key a reset or Start over erased reads as missing after a restart too, without a send failing first.
  `Connection.secretsState` turns the findings and the vault state into what a row or page shows. A count of
  Connections holding keys (the reset and Start over warnings) uses `holdsOpenableSecrets` or
  `countHoldingOpenableSecrets`, which leave out values a reset or Start over already erased.
  `prepareIfPassphraseProtected` opens only a passphrase keyset (no keychain is asked) and leaves a device keyset
  closed; the keys gate calls it at launch and asks for the passphrase whenever the keys are passphrase-protected.
  `prepareIfStored` opens a keyset only when a data key is filed and the keyset file exists, and never makes one, so
  a screen that only shows the vault's state (Settings) asks no keychain while no key or header value is stored.
- At start (`DataKeysSweptAtStart`, through `prepareIfPassphraseProtected`) the vault removes every data key whose
  Connection `StoredConnections` (bound in
  `connectionsModule`) doesn't list, so a crash between a delete and its `erase` still erases the key. If the ids or
  the file can't be read or written, the sweep fails nothing and runs again at the vault's next call, until the first
  `seal` of the run, after which it waits for the next start. Neither `erase` nor the sweep opens the keyset; `erase`
  answers `KeyFileResult.Unavailable` when the file can't be written. `open` answers `Missing` for a value whose data
  key is gone or can't be read, `Locked` until a passphrase is set or entered, `Unreadable` when the keyset is damaged
  or its device key is gone (only a reset or Start over helps), and `Unavailable` otherwise.
- One app instance per library. A second desktop instance on the same library can sweep the data key of a Connection
  the first is still saving, so that value reads as missing.
- The vault owns the keyset file and opens it only when a key is needed (`prepare` opens it at once). The file's name
  records what wraps it (`keys/keyset-device.json` or `keys/keyset-passphrase.json`), so even a damaged file keeps its
  protection. The platform's `DeviceKeyStore` holds named keys: an AES-GCM key in the Android Keystore, or a secret in
  the OS keychain through java-keyring on desktop; the device keyset's header names its key. A lookup answers `Found`,
  `Lost` (confirmed gone or invalidated: only then is a new key and keyset made), `Unconfirmed` (the Secret Service
  reports D-Bus errors as not found; the state is `DeviceKeyNotFound`, retried at each use), `Unusable` (an entry that
  isn't a key), `Unreachable` (retried at the next use) or `NoStore`. A key that is there but doesn't open the keyset,
  an unusable entry or a damaged device file give `DeviceDamaged`. In `DeviceDamaged` and `DeviceKeyNotFound` the user
  can start over with `replaceDeviceKeyset`; nothing replaces a key on its own. Every new keyset is written under a
  newly named key, and the old key is deleted only after the file is in place, so a replace cut short keeps the old
  key and file; data keys are erased first, as `reset` does. A desktop key is read back before a keyset is written
  under it.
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
  the rules or those libraries in the release build: run `./gradlew :desktopApp:proguardReleaseJars`, then
  `java -Duser.home=<empty temp dir> -Dgloriana.debuggable=true` with
  `-cp "desktopApp/build/compose/tmp/main-release/proguard/*" dev.marzahn.gloriana.desktop.MainKt`, save a
  Connection with a made-up key, quit and launch again: the page shows the key as saved and
  `keys/keyset-device.json` is unchanged. For a run without the window, a temporary `seal` and `open` call after Koin
  starts in `Main.kt` does the same. Remove the `Gloriana Debug` keychain entries afterwards.

## Calling a model

`ModelApi` (`logic.connection.api`) is the one way to ask a saved Connection for a reply: it takes the prompt as
role-tagged sections and a `Connection`, opens the key and header values from `KeyVault` just for the request, and
returns a flow of events (text, reasoning, usage, then one finish or one failure). Every failure of the host or the
vault is a `ModelApiError`, and only a host that can't be reached reads as `Unreachable`; a bug is not caught.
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
- `HostCalls` sends every request, streamed or whole, and returns every failure as a `ModelApiError` (`HostReply`,
  `HostEvent`); nothing it calls throws past it. It reads an event stream from the response body itself
  (`readEventData`), because Ktor's SSE plugin ends its flow quietly on a read error. The Connection's timeout is the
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

Exact versions live only in `gradle/libs.versions.toml`; build files refer to the catalog. Each library is on its
newest stable release, with these exceptions:

- Kotlin is on 2.4.20, the newest release the Koin compiler plugin supports: on 2.4.21 the plugin warns, and warnings
  are errors.
- detekt is on its 2.0 pre-release, the first that reads current Kotlin, with the Compose rules release built for it.
- Compose Multiplatform's Material 3 ships only as pre-releases for each Compose Multiplatform minor; it is on the
  newest one for the Compose Multiplatform version in use.
- `androidx-sqlite` stays on the line Room's release is built against.

Gradle's own JVM uses a 4 GB heap and 1 GB Metaspace (`gradle.properties`): Android, KSP and multiplatform compilations
run out of memory at Gradle's defaults (512 MB heap, 384 MB Metaspace). A user-home `gradle.properties` overrides this
locally, while CI and fresh checkouts rely on the repo setting.

## Checks

```sh
./gradlew check
```

It compiles every module for every target and runs every unit test (`build-logic`'s included), Android lint on every
Android module, and detekt on every module. Warnings are errors in the Kotlin compiler, lint and detekt.

- detekt runs its default rules plus the Compose rules, from `config/detekt/detekt.yml`. That file lists only where the
  project differs: `@Composable` functions are named in PascalCase; Material 2 is refused, since the app is Material 3
  only; `TooManyFunctions` skips Room's `@Dao` and `@Database` classes, `logicTesting` and every test source set but
  `androidDeviceTest`; and a `CompositionLocal` must be on the file's allowlist.
- detekt also runs the project's own rules from `detektRules`, switched on in that module's bundled
  `config/config.yml`. `HardcodedUiText` fails on a string literal passed as UI text: `Text`, `BasicText`, the
  `contentDescription` of `Icon`, `Image` or any named argument or assignment, a desktop `Notification`, and an Android
  notification's title, text, ticker, big text, summary or action title. Test sources, `sharedLogic` and `stubHost` are
  out of its scope. `RawColor` fails on a colour literal: `Color(0x…)`, `Color` or `Color.hsv`/`hsl`/`rgb`/`argb`
  from numbers, or a named hue such as `Color.Red`; `Color.Black`, `Color.White` and `Color.Transparent` pass.
  `RawFontSize` fails on a raw `sp` size: `16.sp` or `TextUnit(…, TextUnitType.Sp)`. `RawAnimationDuration` fails on a
  timed animation: `tween`, `keyframes`, or `snap` with a delay. Each finding names the theme token to use instead:
  `GlorianaTheme.colors`, a `GlorianaTheme.type` style, a `GlorianaTheme.motion` spring. Test sources and the theme
  package (`ui/theme/`) are out of their scope.
- Lint ignores the checks that compare dependencies with the newest releases (`lint.xml`): a release elsewhere must
  not fail a build that passed. The app also skips `ChromeOsAbiSupport`, which can't read the ABI list from
  `Abi` (the list holds `x86_64`).
- Lint checks shipped Android code only: the Android target of `sharedLogic` and `sharedUI`, with the common code
  they share with desktop, and the app. It skips the desktop target and test sources, which have no Android API or
  `minSdk` to check and which detekt already covers; on them lint cost more than half its time and found nothing.

Locally, run the narrowest tasks that cover your change first, for example `./gradlew :sharedUI:jvmTest` or
`./gradlew :desktopApp:detekt`, and `./gradlew check` before you push. `./gradlew fastCheck` runs the PR tier
(compile every module for every target — debug only for `androidApp`, with release compile checked in canary, nightly
and release — detekt, `checkNoHttpLogging`, `:sharedLogic:archTest`, `:build-logic:check` and the fast
JVM tests, without Android lint); `./gradlew heavyTest` runs only the heavy tier, and `./gradlew check` still runs
Android lint and both test tiers. The Konsist architecture
rules run in `:sharedLogic:archTest` (part of `check` and `fastCheck`) so `:sharedLogic:jvmTest` reruns only on
`sharedLogic`'s own inputs.

Set `BUILD_SLOT_CPUS` to the build's CPU budget (defaults to 2 when unset); parallel test forks run at half the slot's
CPUs (rounding up, so 1 at 2 CPUs, 3 at 5, 4 at 8). Every test JVM runs with a heap cap from the convention plugins.

The instrumented tests run only locally, with an emulator or device attached (API 26 and 36):
`./gradlew connectedCheck androidConnectedCheck` runs the app's instrumented tests and the libraries' device tests.
Run them when your change touches what they cover.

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

CI runs on GitHub Actions, set up by the shared `.github/actions/setup`, in four tiers:

| Tier | Workflow | Trigger | Checks and tests run | Publishes |
| --- | --- | --- | --- | --- |
| PR | `build.yml` (`build` job) | `pull_request`, `push` to `main` (keeps the Gradle cache warm for PRs) | Fast tier (`./gradlew fastCheck`: compile Android and desktop, detekt, fast tests; no Android lint, no app builds, no `xvfb`) | Nothing |
| Canary | `canary.yml` | Push to `main` | App builds from the merged commit before the heavy tier runs (Android APKs and desktop installers; no tests) | Moving prerelease tag `canary` (Android APKs and desktop installers) |
| Nightly | `nightly.yml` | Daily schedule (`0 3 * * *`) and `workflow_dispatch` on `main` only (skipped only for a green run with the tag, prerelease and all downloads still on this commit) | Heavy tier (`xvfb-run --auto-servernum ./gradlew heavyTest --continue`) and Android lint (`./gradlew lint --continue`) | Moving prerelease tag `nightly` when green; failing tests and lint issues in the run summary when red |
| Release | `release.yml` | Tag `v*` | None (checks `gloriana.version` and refuses any commit without a passing `nightly.yml` run) | Versioned GitHub Release (`v<version>`) rebuilt from that commit |

Android lint runs in `nightly.yml` (and locally in `./gradlew check`), and the app builds run in `canary.yml`,
`nightly.yml` and `release.yml`. The trade-off for faster PR checks is that a lint error or a packaging-only failure
surfaces after the merge (in canary or the next nightly) rather than on the PR; releases still require a green nightly.

All three use `package-apps.yml` for APKs, desktop installers and `SHA256SUMS`. Canary and nightly call two shared
workflows from `dev-marzahn/conventions`: `prerelease-version.yml` works out the version (`100.2.0+12.fa9720c`), and
`publish-prerelease.yml` replaces the channel's tag and prerelease, titled with the channel and the version without its
commit (`Canary 100.2.0+12`). Both are pinned to a conventions release tag in their `uses:` lines; to update it, change
the tag in all four lines of `canary.yml` and `nightly.yml` together. To retry publication, rerun the whole workflow.
Publishing requires a fresh packaging check that the build is at or ahead of the channel tag, so an older retry cannot
roll back a newer build.
Notes show changes since the previous build and since the last stable tag, using the same git-cliff and `cliff.toml`
as stable releases. Only `release.yml` calls `publish-release.yml`. Packaging PRs run the CI script tests and
unsigned builds without publishing.

The `build` job in `build.yml` is the required check on `main`. The instrumented (emulator) tests run only locally.

Every third-party action is pinned to a full commit SHA; Dependabot proposes the updates.
