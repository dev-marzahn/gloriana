# Contributing

## Prerequisites

- A JDK. Gradle downloads JDK 25 for its daemon if needed (`gradle/gradle-daemon-jvm.properties`).
- The Android SDK, with its path in `local.properties` (`sdk.dir=…`).
- Node.js (`node` on `PATH`), used by `:sharedLogic:jvmTest` to generate the import and search test fixtures (`tools/import-search-fixtures/generate.mjs`).

## Running

- Desktop: `./gradlew :desktopApp:run`. The run is the desktop's debuggable build: it sets the system property
  `gloriana.debuggable=true`; a packaged app never sets it.
- Android: `./gradlew :androidApp:installDebug` with a device or emulator attached, then open Gloriana. The debug
  build installs as `dev.marzahn.gloriana.debug`, beside a release install of `dev.marzahn.gloriana`.

For the [Android backup policy](README.md#privacy), see `allowBackup` and the backup and data extraction rules
in the manifest.

## Releases

The version is `gloriana.version` in `gradle.properties`, used by every app. It follows epoch semantic versioning: the
first number is EPOCH × 100 + MAJOR, then MINOR and PATCH, so epoch 1, major 0, minor 1 is `100.1.0`. The
version code is first × 10000 + MINOR × 100 + PATCH, so MINOR and PATCH stay below 100. Tag the release `v<version>`.
The [release workflow](#ci) checks the tag against `gloriana.version`.

Android builds one APK per ABI (`arm64-v8a`, `armeabi-v7a`, `x86_64`), configured in `androidApp/build.gradle.kts`.
Each APK's version code is the version code times 10 plus its ABI's number (`armeabi-v7a` 1, `arm64-v8a` 2, `x86_64` 3),
so every ABI of one release can be published side by side and a device gets its best match: `100.1.0` gives 10001001,
10001002 and 10001003. The version is read only through `appVersion` in `build-logic`; `AppVersion` and `Abi` there turn
it into the version codes, refuse a version whose codes would pass Google Play's limit, and are tested there.

Android release signing comes from the shared `conventions.android-app` plugin via four environment variables
(`ANDROID_KEYSTORE_FILE`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`). A relative
`ANDROID_KEYSTORE_FILE` resolves against `androidApp/`. With none of those variables set, `:androidApp:assembleRelease`
builds unsigned APKs.

For rolling prereleases, `-Pgloriana.versionLabel=100.2.0+12.fa9720c` sets only the APK's `versionName`: 12 commits
since `v100.2.0`, at `fa9720c`. Android version codes and the desktop package version use `gloriana.version`.
Download names use the channel (`gloriana-canary-arm64-v8a.apk`, `gloriana-nightly-linux-x64.deb`) instead of the
version, so links survive an update. Stable releases keep versioned names.

## Modules

Each module's code lives under its own package root, so a test can tell the modules apart by package.

- `sharedLogic` (`dev.marzahn.gloriana.logic`): the domain and everything below it (storage, networking), with no
  Compose. One package per feature, each holding its domain types, use cases and storage. A feature's Room entities
  and DAOs stay inside it: other features see its repositories and domain types only, so a feature can change its
  tables without touching another feature's code.
- `sharedUI` (`dev.marzahn.gloriana.ui`): Compose screens grouped by feature. ViewModels expose screen state through
  `StateFlow`. Register Navigation 3 routes in `navigation/BackStack.kt` for back stack restoration. `theme` holds
  the look, `components` the shared composables and `navigation` the app shell.
- `androidApp` (`dev.marzahn.gloriana.android`) and `desktopApp` (`dev.marzahn.gloriana.desktop`): each platform's
  entry point and its implementations of the platform seams (plain interfaces in common code), bound in that
  platform's Koin module.
- `logicTesting` (`dev.marzahn.gloriana.logic.testing`): test helpers shared by the other modules' tests, and the
  heavy-tier annotations (see [Test tiers](#test-tiers)).
- `stubHost` (`dev.marzahn.gloriana.stubhost`): a test host for AI provider requests, used by tests and QA. Never part
  of an app. Its [README](stubHost/README.md) says how to run it.
- `detektRules` (`dev.marzahn.gloriana.detekt`): the project's own detekt rules, run on every other module.

The scripts in `tools/` make test fixtures; each folder's README says how to run it:

- [`tools/import-search-fixtures`](tools/import-search-fixtures/README.md): synthetic fixtures for the import and
  search tests.
- [`tools/prompt-goldens`](tools/prompt-goldens/README.md): captures SillyTavern's requests for the prompt golden tests.
- [`tools/rendering-fixtures`](tools/rendering-fixtures/README.md): captures SillyTavern's output for the rendering
  fixtures.

Where the JanitorAI import fixtures come from is in
[`sharedLogic/src/jvmTest/resources/janitor/README.md`](sharedLogic/src/jvmTest/resources/janitor/README.md).

## Build

Use the `conventions.*` plugins from `dev-marzahn/conventions` for Kotlin Multiplatform, Android (including
[release signing](#releases)) and JVM builds, detekt, copy-paste detection (CPD), Android Lint and test tiers. Keep
Gloriana-specific settings in the `gloriana.*` plugins in `build-logic`: `gloriana.android-app` (AndroidX Test
Orchestrator, device-test timeout/watchdog, and stripping APK dependency and release VCS metadata),
`gloriana.device-tests` (library device-test timeout, failure reporting and stall watchdog), `gloriana.compose`,
`gloriana.koin`, `gloriana.room` (Room, its compiler and the bundled SQLite driver), `gloriana.jcef` (the pinned
JetBrains Runtime `jbr` from `gradle/libs.versions.toml` that desktop runs and packages on, with JCEF; provisioned into
`~/.gradle/gloriana-jbr/` on first configuration so fresh checkouts build with the configuration cache on),
`gloriana.detekt` (adds the project's own rules from `detektRules`), `gloriana.no-http-logging` (see
[Logs, keys and chats](#logs-keys-and-chats)), `gloriana.benchmark` (kotlinx-benchmark, for `sharedLogic`) and
`gloriana.test-jvm` (caps parallel test forks using `BUILD_SLOT_CPUS`).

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
lambdas, which the `verify()` tests read. The plugin's own graph check is off (`compileSafety = false` in
`gloriana.koin`): it can't follow modules declared in other Gradle modules, so the `verify()` tests are the graph
check. A feature whose implementation is shared JVM code (`jvmShared`) exposes its Koin module to common code
through one `internal expect val` (`cardFilesModule`, `vaultModule`, `debugModule`).

Debuggable-build hooks live in `logic.debug`: `DebugHooks` reads `debug/hooks.properties` in the library directory
(nothing in a release build)
and is the one binding of `Faults` and `DebugSwitches`. A write with fault points takes `Faults` and passes
`FaultPoint`s; a feature's switches are a `DebugSwitch` enum; both keys name their feature
(`fault.characters.DeleteRowRemoved=kill`, `fault.keys.NewKeysetStaged=fail`, `characters.import.hold=on`,
`assets.purge.now=on`, `keys.passphrase=on`).

## Storage

The library is one Room database, `GlorianaDatabase` in `sharedLogic`'s `storage` package, on the bundled SQLite
driver in WAL mode. Each platform's Koin module binds the database its builder makes (`androidGlorianaDatabase`,
`desktopGlorianaDatabase`). Both pass Room's generated `GlorianaDatabase_Impl` as the factory, so nothing finds it by
reflection and the desktop release's ProGuard keeps it. For the database, `desktopApp/proguard-rules.pro` keeps only
what the bundled driver's native code reaches by name: its native methods, and the `SQLiteException(String)`
constructor it throws. `DatabaseOpenedAtStart` opens the database at start on the app-wide `ApplicationScope`
(`logic.app`), and the start-up work launched on that scope waits for it. A failure there goes to the scope's
`onFailure`, which in the app is `stopApp`: on Android the default crash handler, on desktop the stack trace and exit
code 1. The file is `library.db`:

- Android: the app's files directory, `/data/data/dev.marzahn.gloriana/files/library.db`
  (`dev.marzahn.gloriana.debug` for the debug build).
- Desktop: `Gloriana` for release builds or `Gloriana Debug` for debug runs, under the OS application-data
  directory: `~/Library/Application Support/` on macOS, `%APPDATA%` on Windows,
  `$XDG_DATA_HOME` (or `~/.local/share`) on Linux.

Files a row points to (avatars, a Character Card's assets) are in `assets/<first two hex digits>/<SHA-256>` beside
`library.db`. `AssetStore` writes a file to `assets/staging` while hashing it, syncs it, and renames it into place only
after the import has read the whole file, so a stored file is never partial and is never changed; rows hold the hash.

Storage conventions:

- **IDs and timestamps.** Use `IdFactory` for UUIDv7 ids and store them as 16-byte BLOBs. `PersonaDao` uses the
  timestamp prefix for recency and the full id to break ties. For rows with `updatedAt`, use
  `UpdatedAtClock.updatedAt(previous)` to take the larger of the current time and the previous value plus one.
  To record `deletedAt` too, read `now()` once and pass it to `updatedAt(previous, now)`.
- **Transactions.** Group writes that must succeed together in one `immediateTransaction` on the writer connection.
  `BulkBatchWriter` commits each batch separately, so earlier batches can survive a failed import.
- **Tombstones.** In the delete transaction, pass `Tombstones.record` an `EntityType` and one or more row keys.
  Include join rows, with their ids in column order. Recording the same key again updates its tombstone.
  Drop the corresponding tombstones when undoing a deletion.
- **A feature's entities and DAOs stay in its package** (`dev.marzahn.gloriana.logic.<feature>`); other code sees its
  repositories and domain types. Only the `@Database` class in `logic.storage` lists them, and each feature binds its
  own DAOs in its own Koin module. `FeatureBoundaryTest` (Konsist) enforces it.
- **Every schema change is a migration with its test.** Bump `DATABASE_VERSION`, keep the exported schema in
  `sharedLogic/schemas`, add the migration to `migrations`, and test it with `MigrationHarness`: `createAt` the
  previous version and write rows, then `migrateToLatest` and read them back through the DAOs. Never
  `fallbackToDestructiveMigration`: without a migration Room refuses to open the database, and the file stays as it
  was (`GlorianaDatabaseTest` checks this for a file from a newer version).

## Strings

Put UI strings, including accessibility labels, in `sharedUI/src/commonMain/composeResources`. Use plural resources
for plurals and placeholders for arguments. Never join pieces of translated text in code.
The strings Android itself shows, the launcher label and the background-work notification channel's name, are
Android resources in `androidApp/src/main/res/values/strings.xml`; `LauncherLabelTest` keeps the label equal to the
Compose `app_name`.

## Look

The default theme uses [Elizabeth Design](https://github.com/dev-marzahn/elizabeth-design), pinned to the release in
`build-logic/elizabeth.version`. From the repo root, check the generated `ElizabethTokens.kt`, Android launch colours,
static fonts and licences against the pinned release:

```sh
bash build-logic/elizabeth.sh
```

To update the pin and those files together, pass a release tag (`v<major>.<minor>.<patch>`) or a full 40-character
lowercase commit SHA:

```sh
bash build-logic/elizabeth.sh v100.0.0
```

Review the diff, update third-party notices if versions changed, and commit the files together. Normal builds use the
checked-in files. Don't edit the generated file: change the source upstream or adjust how `ui/theme` maps it into the
default `LookTokens`.

- **Tokens only.** Don't hardcode colours, fonts, radii, spacing, sizes, shadows, state alphas or durations in screens.
  Read them through `GlorianaTheme` (`colors`, `fonts`, `shapes`, `shadows`, `type`, `spacing`, `gutter`, `motion`,
  `sizes`, `states`, `chat`). `LookTokens` holds fonts, radii (`shapes`), spacing, motion, sizes and states. Its light
  and dark `LookSet` values each supply colours, shadows and chat styling.
- **Wrappers and shared states.** Use the `components` wrappers (`GlorianaButton`, `GlorianaIconButton`,
  `GlorianaSwitch`, `ListRow`, `SearchField`, `GlorianaSheet` and the rest) in screens, never the Material component
  directly: they supply token colours and keep the shadow and focus outline on the drawn shape, inside the touch target
  (`ControlFrame`). Material's ripple is off; `GlorianaTheme` sets `GlorianaIndication(shapes.control)` as
  `LocalIndication`.
  - **State layer and focus outline.** `GlorianaIndication(shape, feedback, onInverse)` draws a state layer in the
    control's live `LocalContentColor` over its fill at `states.stateLayerHover`, `states.stateLayerFocus` and
    `states.stateLayerPressed` (press winning over focus and hover), and a keyboard focus outline in `colors.accent`
    (`colors.inverseAccent` when `onInverse` is true) that appears at once on keyboard focus. The state layer and focus
    outline removal animate on `motion.fade { fast }` and snap under `reducedMotion`. Use `Feedback.LayerOnly` for a
    state layer alone, `Modifier.focusRing(interactionSource, shape, onInverse)` for `Feedback.FocusOnly`, and
    `Modifier.tappable(shape, …)` or `GlorianaIndication(shape)` for a plain clickable.
  - **Disabled.** A disabled control takes no events. Use `Modifier.fadeWhenDisabled(enabled)` to fade a control as a
    whole to `states.disabledAlpha` (animating on `motion.fade { fast }`, snapping under `reducedMotion`),
    `disabledControlColors(hasContainer, hasBorder)` to split container and border (`states.disabledContainerAlpha`)
    from content (`states.disabledAlpha`), or `Color.disabled()` / `disabledUnless(enabled)` on individual colours.
  - **Busy.** `BusyContent(busy, modifier, trailing, spacing, indicator, content)` keeps `content` visible and
    cross-fades `trailing` to `indicator` (default `RunningDot(color = LocalContentColor.current)`) in a slot separated
    by `spacing` (default `spacing.s8`) on `motion.fade { fast }` (snapping under `reducedMotion`), reserving the full
    row width so the control doesn't resize. The default dot draws in the content colour, so a caller on a coloured
    container needs no indicator of its own. When `trailing` is null, `content` sits centred at rest and slides to make
    room for `indicator` after it, on the same transition. Pass `busy` and `busyDescription` to `Modifier.tappable` (or
    `paddedTarget`) to ignore repeat activations and announce progress through a polite live region without dropping
    focus.
- **Work while a list is shown.** A top-level list that acts on the shell from background work (an import opening the
  page it made) runs that work in `WhileRootShown(destination)`: it runs only while that destination is current and
  its root is on screen, not while it fades out or a pushed screen slides over it. Pages go through a `PageOpener`,
  which opens a page only while a list shows and hands back any page the list left before opening, so the importer
  shows its Snackbar instead.
- **Width classes.** `WidthClass` (compact under 600 dp, medium to 839 dp, expanded from 840 dp) comes from the
  window's width and carries the policies that depend on it: the `Navigation` (bar, labelled rail, or the workbench of
  rail, top bar, list pane and detail pane), the `SheetStyle`, and `pointerDense` (expanded's denser type and controls,
  with no 48 dp touch-target padding).
- **Top-level screens** start with `TopLevelScreen`. Below expanded, `PinnedTopHeader` keeps the title above the
  scrolling list. On the workbench, `TopLevelScreen` draws the top bar, list pane and detail pane, which
  shows the pushed screen or, with nothing pushed, the Nothing picked block. Its `TopLevelContent` is either `Empty`
  (one `EmptyBlock`, no Create) or `Items` (the list, its Nothing picked block and an optional `create`, the title
  row's Create action). Screens navigate through `LocalShellNavigator`; each `Destination` keeps its own back stack there.
- **Back and Escape.** A pushed screen pops on system Back, on Escape (desktop) and with the predictive gesture. System
  Back on a destination's root goes to Chats; Escape on a root does nothing.
- **Unsaved changes.** A page that edits a copy calls `GuardUnsavedChanges(route, page)` with an `UnsavedPage` while
  something differs from what is stored. `ShellNavigator` asks before any `pop`, `returnToRoot` or other move made
  through `leaving` that would drop it, and Discard runs the page's `discard` first. `replaceTop` goes through
  `returnToRoot` when it changes the stack.
  Use `closeWithoutAsking` for a page whose subject is gone, `closePushedPagesWithoutAsking` to close all pushed
  pages without a prompt, and `replaceWithoutAsking` when a page changes route on its first save. On desktop,
  closing the window and system quit go through `QuitRequests`. One confirmation covers all unsaved pages.
  With no changes, the app quits without asking. The question sits above the keys gate, so quitting works at the
  unlock screen too.
- **The edited copy** is one `UnsavedCopy` (`ui/state`) per page: the stored value it follows, the user's edits as
  `DraftEdit`s replayed over it, and the running save. A write from elsewhere lands under the open edits; a later
  edit to the same field replaces the earlier one; edits made during a save stay over the saved value. Feed it
  every stored emission with `storedNow`, from the one collector that reads the row.
- **Detail pages** are built from `DetailPage` (scroll, padding, the back button by width), `DetailHeader` or
  `PageTitle`, `SaveButton` and `DetailSkeleton` in `ui/components`; a key, value or address inside copy goes
  through `textWithCode`, which sets it in monospace.
- **Fonts and icons.** Put static TTF files in `composeResources/font`, vector drawables in
  `composeResources/drawable` and licences in `composeResources/files/licenses`. See the
  [third-party notices](THIRD_PARTY_NOTICES.md) for the bundled assets.

## Logs, keys and chats

No API key, custom header value or message text is ever logged, put in an error message, or sent anywhere but the
host the user set up for it. A log line can't be taken back once it is in a crash report or a shared bug report.
The `checkNoHttpLogging` task (part of `check`, from `gloriana.no-http-logging`) refuses Ktor's and OkHttp's HTTP
loggers on each app's shipped runtime classpath, and `NoHttpLoggingTest` refuses their imports in production sources.
`KeysAtRestTest` saves a Connection with a marker key and header value through `ConnectionRepository`, searches
every file the app writes, with the database open, in UTF-8 and UTF-16, and the test's standard output and
`java.util.logging` output for the markers, then deletes the Connection and checks that no ciphertext of it opens.
`KeysAtRestDeviceTest` does the same in the Android app's data directory and its logcat; it repeats the JVM test's
small search helpers, since an Android test can't use the JVM test sources.

Keys and custom header values go through `KeyVault` (`logic.keys`) and nothing else:

- `seal` encrypts a value for a `SecretSlot` (a Connection's key, or one header of it by `HeaderName`) and `open`
  decrypts it for requests, held-value checks and moves between slots on save. The Connection id and, for headers,
  the lower-case header name are bound into the ciphertext, so renaming a header means sealing its value again.
  Store the `SealedSecret` bytes; never keep the opened value in state. The vault clears every passphrase array it is given.
- Each Connection has its own data key in `keys/connections.json`, made on its first `seal`. Call `erase` right after a
  Connection's delete commits, and after every save when the Connection's row, read again, holds no key or header
  value (a failed save of a new Connection, or a save that removed them all); never erase a data key that stored
  values still need. A row this version can't read counts as needing its key. `ConnectionRepository` makes every
  erase through its `DataKeyErasure`, and runs saves and deletes one at a time under one lock
  (`rowAndDataKeyWrites`), so no other save commits between that read and the erase.
- `findings` tells the screens which values can't be opened: a Connection with no data key on file, or a value `open`
  found missing. A screen that shows held values collects `KeyVault.secretChecks(connections)` (`logic.connection`):
  it opens each held value when the keyset opens and again when the held values change, so a value sealed under a data
  key a reset or Start over erased reads as missing after a restart too, without a send failing first.
  `Connection.secretsState` turns the findings and the vault state into what a row or page shows. A count of
  Connections holding keys (the reset and Start over warnings) uses `KeyFindings.countHolding`, which leaves out
  values a reset or Start over already erased. `prepare(KeysOpening.IfPassphraseProtected)` opens only a passphrase
  keyset (no keychain is asked) and leaves a device keyset closed; the keys gate calls it at launch and asks for the
  passphrase whenever the keys are passphrase-protected. `prepare(KeysOpening.IfStored)` checks for a Connection data key or a
  Janitor session key. If either exists or the check fails, the vault tries to open the stored keyset.
- At start (`DataKeysSweptAtStart`, through `prepare(KeysOpening.IfPassphraseProtected)`) the vault removes every data key whose
  Connection `StoredConnections` (bound in
  `connectionsModule`) doesn't list, so a crash between a delete and its `erase` still erases the key. If the ids or
  the file can't be read or written, the sweep fails nothing and runs again at the vault's next call, until the first
  `seal` of the run, after which it waits for the next start. Neither `erase` nor the sweep opens the keyset; `erase`
  answers `KeyFileResult.Unavailable` when the file can't be written. Distinguish `OpenResult.Missing` from
  `OpenResult.Blocked` and check `why` for `Locked`, `Unreadable` or `Unavailable`.
- One app instance per library. A second desktop instance on the same library can sweep the data key of a Connection
  the first is still saving, so that value reads as missing.
- The vault stores `keys/keyset-device.json` or `keys/keyset-passphrase.json`. The device file names the key in
  the platform's `DeviceKeyStore`: an AES-GCM key in the Android Keystore or a secret in the desktop OS keychain
  through java-keyring. On confirmed loss (`DeviceKey.Lost` or `KeysetOpening.Lost`), `Keyring` tries to create a
  replacement device key. If creation succeeds, it erases the Connection and Janitor keys before writing the
  replacement keyset, then deletes the old device key. An unconfirmed lookup gives `DeviceKeyNotFound` instead.
  In that state or `DeviceDamaged`, the user can start over with `replaceDeviceKeyset`.
- Which store wraps the keyset is recorded in the file name, so a device that starts on the passphrase stays on it.
  Where no store exists the state is `NoKeychain`, `seal` answers `NeedsPassphrase` and `setPassphrase` sets one
  (Argon2id, at most the shipped cost, which needs the Android app's large heap); after a restart it is `Locked`,
  and `seal` returns `SealResult.Blocked(KeysBlocked.Locked)` until `unlock`. `changePassphrase` wraps the same keyset under a new passphrase in one
  file replace and answers `NotAvailable` in a state it doesn't apply to or when the write fails; a failed write
  leaves the old file and keeps the vault as it was, so an unlocked vault stays unlocked and nothing asks for the
  passphrase again before the next launch. `reset` (a forgotten or damaged passphrase) and `replaceDeviceKeyset`
  (Start over) erase every data key first, then write the new keyset; the rows keep their ciphertext, which then
  reads as missing. Report the outcome accurately: reserve `NothingChanged` for an untouched store,
  `KeysErasedKeysetKept` for erased keys with the old keyset still on file, and `Done` for a completed rewrite.
  In the debuggable Android build, `keys.passphrase=on` skips the Keystore for a fresh library;
  turned on over a Keystore keyset it leaves the vault `Unavailable`, so clear the app's data first.
- Files the vault keeps are written with `writeAtomically` (`logic.storage`): a temporary file, synced, renamed over
  the old one, then the directory synced where the file system allows it; new directories come from
  `createDirectoriesDurably`. A `.part` file a kill leaves in `keys/` is removed the next time the keyset is opened.
- `desktopApp/proguard-rules.pro` keeps what Tink, JNA and the keychain backends reach by reflection. Check a change to
  the rules or those libraries with a packaged desktop build in a disposable OS account with a working keychain.
  Save a Connection with a made-up key and quit the app. Launch it again in the same account. Check that the page
  shows the key as saved and that `keys/keyset-device.json` in the [library directory](#storage) hasn't changed.

## Calling a model

`ModelApi` (`logic.connection.api`) is the one way to ask a saved Connection for a reply: it takes the prompt as
role-tagged sections and a `Connection`, opens the key and header values from `KeyVault` just for the request, and
returns a flow of events (text, reasoning, usage, then one finish or one failure). Handle host and vault errors as
`ModelApiError` values.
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
  the save checks and `mergeSamplers` both use them. For supported samplers, a Connection value takes
  precedence over an in-range global value. The Preset sampler offer uses `sentValue` for this choice. Check the
  final body too: `ChatCompletionsAdapter` merges custom JSON after `samplers.putInto`, so it can override the choice.
- `headerFaults` (`logic.connection`) is the one header rule: the save refuses what it finds, and `HostCalls` refuses
  it again before sending. The key itself must pass `firstUnsendableCharacter`. The HTTP client trims spaces and tabs
  around a header value, so the checks look at the trimmed value, the draft check stores keys and header values
  trimmed, and the scrubber learns the trimmed form. A key of only spaces is refused; a header value of only spaces
  is sent empty, which HTTP allows.
- `HostCalls` maps network `IOException`s to `ModelApiError` values in `HostReply` or `HostEvent`. `Unreachable`
  is the fallback when no specific cause matches. Other exceptions can propagate. It reads the response stream
  (`readEventData`), because Ktor's SSE plugin ends its flow quietly on a read error. The Connection's timeout is the
  connect and idle timeout, with no total timeout, and no redirect is followed. A request that isn't a chat reply (a
  model list) is built with `hostRequest` and sent through it too.
- Every host body that becomes an error (`KeyRejected`, `RateLimited`, `HostError`) goes through `Scrubber` where the
  error is made: `HostCalls` for a status, the `StreamReader` for an error in the stream, `ModelReplies` for an error
  in a 200 body. A successful reply is never scrubbed, since a short key would cut into its JSON. The scrubber is
  built from the secrets the request carries: every value sent under a credential header (each format's key header,
  `api-key`, `x-goog-api-key`), the Connection's key or a custom header that replaces it, and the token after an
  `Authorization` scheme, also JSON-escaped and percent-encoded. Other custom header values are not searched for.
- A stream stops being read at its format's last event (once `StreamReader.over` is set), so nothing a host sends or fails after
  it reaches the caller.
- Plain `http` reaches private-network addresses only. The plain client never uses a proxy (`Proxy.NO_PROXY` and
  sockets made with it, since a bare `Socket` still asks the system for a SOCKS proxy), refuses an address literal
  that isn't private, and resolves names through `PrivateAddressesOnly`, which refuses a name unless every address
  is private; OkHttp connects only to the addresses it returns. Android's network security config permits
  cleartext and trusts system CAs only, so this check is the rule. Desktop sets `java.net.useSystemProxies` in `main`
  before Koin starts, so `https` requests take the system proxy.
- Tests run the adapters against the stub host in-process (`startStubHost`), never a mock engine.

## Versions

Use the shared `conventions` catalog for dependencies it covers, including Kotlin and Compose. Keep the catalog
and plugin versions in sync in `settings.gradle.kts` and `build-logic/settings.gradle.kts`. For Gloriana's own
dependencies, use `libs` (`gradle/libs.versions.toml`). Before updating Kotlin, check support in the Koin compiler
plugin. Check detekt against the Compose rules, Material 3 against Compose Multiplatform and `androidx-sqlite`
against Room.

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

- detekt runs its default rules plus the Compose rules, from `config/detekt/detekt.yml`. That file lists only where the
  project differs: `FunctionNaming` skips `@Composable` functions, which are named in PascalCase; Material 2 is
  refused, since the app is Material 3 only; `TooManyFunctions` skips Room's `@Dao` and `@Database` classes,
  `logicTesting` and the test source sets the file lists; and a `CompositionLocal` must be on the file's allowlist.
  Existing detekt findings are recorded per module and source set in `<module>/detekt-baseline-*.xml`.
- Copy-paste detection (CPD) runs from the shared conventions as part of `check` and `fastCheck`, with per-module
  baselines in `<module>/config/cpd/baseline.txt`.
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
- Lint ignores the checks that compare dependencies and the Android Gradle plugin with the newest releases
  (`lint.xml`): a release elsewhere must not fail a build that passed. It also skips `RestrictedApi` in KSP's
  generated sources. The app also skips `ChromeOsAbiSupport`, which can't read the ABI list from
  `Abi` (the list holds `x86_64`).
- Lint checks shipped Android code only: the Android target of `sharedLogic` and `sharedUI`, with the common code
  they share with desktop, and the app. It skips the desktop target and test sources.

Start with the narrowest task that covers your change, such as `./gradlew :sharedUI:jvmTest --tests '*TopLevelScreenTest'`
or `./gradlew :desktopApp:detekt`. Use `./gradlew heavyTest` for the heavy tier alone. The Konsist architecture rules
run in `:sharedLogic:archTest` (part of `check` and `fastCheck`), so `:sharedLogic:jvmTest` reruns only on
`sharedLogic`'s own inputs.

Set `BUILD_SLOT_CPUS` to the build's CPU budget (default 2). The JVM conventions cap parallel test forks at
half that budget, rounded up. `jvmJcefTest` uses one fork.

To run the instrumented tests for `androidApp`, `sharedLogic` and `sharedUI`, connect an Android device or
start an emulator, then run `./gradlew deviceTest` from the repo root. Each device test carries a 90-second
`AndroidJUnitRunner` timeout (`timeout_msec=90000`), and `build-logic` adds a 10-minute stall watchdog that dumps
device state and fails a hung device-test task, plus failure reporting in the build log.

The nightly and release workflows run the device tests on emulators. Both workflows fail before publication
if a device test or heavy JVM test fails or Android Lint reports an error.

### Test tiers

JVM tests are split into two tiers:

- **Fast tier** (unannotated tests): unit and in-process tests with no browser (JCEF), no Compose UI rendering, no
  emulator, no Docker, no real network and no `xvfb`.
- **Heavy tier**: end-to-end (live JCEF), Compose UI, screenshot and any other slow test.

Mark a heavy test class or function with an annotation from `dev.marzahn.gloriana.logic.testing` naming its kind:

- `@HeavyE2e` for end-to-end and live-browser tests (live JCEF tests also carry `@Tag(JCEF_LIVE_TAG)` so they run in
  the isolated `jvmJcefTest` JVM).
- `@HeavyUi` for Compose UI tests (`runComposeUiTest`, `ImageComposeScene`). Tag at method level when a test class
  mixes pure unit tests and Compose UI tests.
- `@HeavyScreenshot` for screenshot capture and pixel-comparison tests.
- `@HeavySlow` for other slow tests.

Each annotation applies the JUnit tag `heavy` and its kind tag (`e2e`, `ui`, `screenshot` or `slow`). `fastTest`
excludes `heavy` and `jcef-live`; `heavyTest` includes `heavy` and runs `:sharedUI:jvmJcefTest`; `check` runs every
JVM test in both tiers.

## CI

GitHub Actions uses the shared `.github/actions/setup` action and runs the workflows in `.github/workflows`:

| Workflow | Trigger outside packaging PRs | Checks and output |
| --- | --- | --- |
| `build.yml` | All PRs and pushes to `main` | Elizabeth Design comparison, `fastCheck` (with skipped tests in the run summary) and the shared conventions drift check |
| `canary.yml` | Push to `main` | Package and publish the rolling `canary` prerelease without waiting for nightly |
| `nightly.yml` | Daily at 03:00 UTC or manual dispatch on `main` | Heavy tests under `xvfb`, Android Lint, emulator device tests and packaging for the rolling `nightly` prerelease |
| `release.yml` | Tag matching `v[0-9]*.[0-9]*.[0-9]*` | Verify `gloriana.version`, run or reuse the publication checks, rebuild and publish the versioned release |

If a nightly passed on the same commit, the scheduled nightly skips it and the release workflow reuses that
result instead of rerunning the checks. To rebuild the same commit, run the nightly manually on `main`.

**Packaging PRs** also run the workflows whose `pull_request.paths` match. Matching workflows run CI script tests and
unsigned packaging without publishing; a `nightly.yml` match also runs heavy tests, Android Lint and device tests before
merge.

Canary, nightly and release use `package-apps.yml` for APKs, desktop installers and `SHA256SUMS`. The Android job runs
`:androidApp:assembleRelease` to build the release APKs, and the Linux packaging job smoke-tests the AppImage under
`xvfb`. To retry a rolling prerelease, rerun the whole workflow. Publication needs a fresh packaging check in the same
run attempt that the commit is at or ahead of the channel tag, so a retry can't roll back a later build. Release notes
are generated with git-cliff from `cliff.toml`.

When updating the shared workflows or actions from `dev-marzahn/conventions`, check the `uses:` pins across
`.github/workflows/`.

The `build` job in `build.yml` is the required check on `main`. Every third-party action is pinned to a full commit
SHA; Renovate proposes dependency and action updates via `renovate.json`.
