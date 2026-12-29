# Contributing

## Prerequisites

- A JDK. Gradle downloads JDK 25 for its daemon if needed (`gradle/gradle-daemon-jvm.properties`).
- The Android SDK, with its path in `local.properties` (`sdk.dir=…`).
- Node.js (`node` on `PATH`), used by `:sharedLogic:jvmTest` to generate the import and search test fixtures (`tools/import-search-fixtures/generate.mjs`).

## Running

- Desktop: `./gradlew :desktopApp:run`. The run is the desktop's debuggable build: it sets the system property
  `gloriana.debuggable=true`; a packaged app never sets it.
- Release app on a Mac: `./gradlew :desktopApp:createReleaseDistributable` builds `Gloriana.app` in
  `desktopApp/build/compose/binaries/main-release/app/`.
- Android: `./gradlew :androidApp:installDebug` with a device or emulator attached, then open Gloriana. The debug
  build installs as `dev.marzahn.gloriana.debug`, beside a release install of `dev.marzahn.gloriana`. If it fails with
  `INSTALL_FAILED_VERSION_DOWNGRADE`, the installed debug build has a higher [version code](#releases) than your local
  one. Replace it and keep its library:

  ```sh
  ./gradlew :androidApp:assembleDebug
  adb install -r -d androidApp/build/outputs/apk/debug/androidApp-arm64-v8a-debug.apk
  ```

- The [smoke build](#the-smoke-build): the shrunk Android app on invented data.

For the [Android backup policy](README.md#privacy), see `allowBackup` and the backup and data extraction rules
in the manifest.

### The smoke build

The smoke build is the release app, shrunk by the same rules, with these differences:

- It is signed with the debug key but has the release's application id, `dev.marzahn.gloriana`. If a release, canary or
  nightly is installed, uninstall it first, which deletes its library. Uninstall the smoke build before you go back.
- It has no network permission. The `checkSmokeManifestIsOffline` task fails the build if one comes back.
- A fake model inside the app gives every message the same reply. It speaks only streamed OpenAI Chat Completions, so a
  Connection with another format or with streaming off gets an error.
- It can start on an invented library: a Character, Persona, Lorebook, Preset, Connection and chat.

Build the APKs, then install the one for your device's ABI:

```sh
./gradlew :androidApp:assembleSmoke
adb install -r androidApp/build/outputs/apk/smoke/androidApp-arm64-v8a-smoke.apk
```

If the install fails with `INSTALL_FAILED_VERSION_DOWNGRADE`, uninstall the installed smoke build first, which deletes
its library. `adb install -d` works on a phone only for a debuggable app, and the smoke build isn't one.

After a fresh install, open Gloriana from the launcher to start with an empty library. To start with the invented one,
run this instead:

```sh
adb shell am start -n dev.marzahn.gloriana/.android.smoke.FilledLibraryActivity
```

The app keeps its library between starts. To choose again, clear its data with
`adb shell pm clear dev.marzahn.gloriana`. Always clear it before you start the invented library over one of your own:

- If any of your chats has a Connection, the app opens your library without the invented one.
- If you have a Connection or a chat, but no chat has a Connection, the app stops with "The invented library is only
  partly filled". It also stops this way after an interrupted filling.
- If you have neither, the invented library is added to what is there. If the invented Character is still in your
  library, the app stops with an error.

The fakes and the invented library are in `androidApp/src/smoke`. Give an invented Connection a reserved host name such
as `host.example`, and put no web links in the library: a link opens in the device's browser, which has a network.

## Releases

**To release, promote a nightly that passed.** Run `promote.yml` on `main` with the release's version and the nightly's
commit, which the notes of the `nightly` prerelease start with:

```sh
gh workflow run promote.yml --ref main -f version=100.3.0 -f nightly=<commit>
```

Or open the **Actions** tab, pick **Promote a nightly** and choose **Run workflow**. If you leave the commit out, the
workflow takes the current nightly, which may be newer than the one you tested. Don't bump a version, commit or tag
first.

The workflow builds the APKs and installers from the nightly's commit, checks the files and writes the release notes.
**Then it waits for one review, in the GitHub environment `release`.** Before the approval there is no tag and no
release. After it, the workflow tags the nightly's commit `v100.3.0` and publishes the release.

The conventions explain [how to find an older nightly](https://github.com/dev-marzahn/conventions/blob/108.1.0/docs/workflows.md#promoting-a-nightly),
[how to review a release](https://github.com/dev-marzahn/conventions/blob/108.1.0/docs/workflows.md#the-review-before-a-release),
[what to do when it is rejected or expires](https://github.com/dev-marzahn/conventions/blob/108.1.0/docs/workflows.md#when-a-release-is-rejected-or-expires),
[what to do when a promotion is refused](https://github.com/dev-marzahn/conventions/blob/108.1.0/docs/workflows.md#when-a-promotion-is-refused)
and [when GitHub refuses the tag](https://github.com/dev-marzahn/conventions/blob/108.1.0/docs/workflows.md#when-github-refuses-the-tag).

**Choose the version by epoch semantic versioning.** The first number is EPOCH × 100 + MAJOR, then MINOR and PATCH, so
epoch 1, major 0, minor 1 is `100.1.0`. The version must be higher than the last release in the nightly's history. Keep
MINOR and PATCH below 100: the promotion's check accepts a higher number, but the APK build fails on it, before
the review.

**The canary, nightly and promotion workflows pass the version to Gradle.** A local build gets a fixed one:

| Package | Gradle property | In a release | In a canary or nightly | In a local build |
| --- | --- | --- | --- | --- |
| APKs | `conventionsVersion` | `100.3.0` | `100.2.0+12.fa9720c` | `0.0.0` |
| Desktop installers | `conventionsPackageVersion` | `100.3.0` | `100.2.0` | `1.0.0` |

`100.2.0+12.fa9720c` is 12 commits after `v100.2.0`, at the commit `fa9720c`. To give a local build a version, pass the
property, such as `-PconventionsVersion=100.3.0`. The shared `conventions.android-app` plugin turns `conventionsVersion`
into the APKs' version names and
[version codes](https://github.com/dev-marzahn/conventions/blob/108.1.0/docs/plugins.md#the-apps-version).
`desktopApp/build.gradle.kts` reads `conventionsPackageVersion`.

Android builds one APK per ABI, listed in `androidApp/build.gradle.kts`. If you change the list, change `abis` in
`canary.yml`, `nightly.yml` and `promote.yml` and `required-assets` in the first two.

`./gradlew :androidApp:assembleRelease` builds unsigned APKs unless you set the plugin's
[four signing variables](https://github.com/dev-marzahn/conventions/blob/108.1.0/docs/plugins.md#signing-the-release-build).

The files of a canary or nightly are named after the channel (`gloriana-canary-arm64-v8a.apk`,
`gloriana-nightly-linux-x64.deb`), so download links survive an update. A release's files have its version in their
names.

## Modules

Each module's code lives under its own package root, so a test can tell the modules apart by package. `logicTesting`'s
root sits inside `sharedLogic`'s, and the generated `ElizabethTokens.kt` in `sharedUI` keeps `dev.marzahn.elizabeth`.

- `sharedLogic` (`dev.marzahn.gloriana.logic`): the domain and everything below it (storage, networking), with no
  Compose. One package per feature, each holding its domain types, use cases and storage. [Storage](#storage) says what
  one feature may use of another's.
- `sharedUI` (`dev.marzahn.gloriana.ui`): Compose screens grouped by feature. ViewModels expose screen state through
  `StateFlow`. Register Navigation 3 routes in `navigation/BackStack.kt` for back stack restoration. `theme` holds
  the look, `components` the shared composables and `navigation` the app shell.
- `androidApp` (`dev.marzahn.gloriana.android`) and `desktopApp` (`dev.marzahn.gloriana.desktop`): each platform's
  entry point and its implementations of the platform seams (plain interfaces in common code), bound in that
  platform's Koin module. Other platform differences are `expect`/`actual` declarations in `sharedLogic` and
  `sharedUI`.
- `logicTesting` (`dev.marzahn.gloriana.logic.testing`): test helpers shared by the other modules' tests, and the
  heavy-tier annotations (see [Test tiers](#test-tiers)).
- `smoke-test` (`dev.marzahn.gloriana.walk`): [the walk](#the-walk), a test that uses the
  [smoke build](#the-smoke-build) from outside, as a user would.
- `stubHost` (`dev.marzahn.gloriana.stubhost`): a test host for AI provider requests, used by tests and QA. Never part
  of an app. Its [README](stubHost/README.md) says how to run it.
- `detektRules` (`dev.marzahn.gloriana.detekt`): the project's own detekt rules, run on every other module.

The scripts in these `tools/` folders make test fixtures; each one's README says how to run it:

- [`tools/import-search-fixtures`](tools/import-search-fixtures/README.md): synthetic fixtures for the import and
  search tests.
- [`tools/prompt-goldens`](tools/prompt-goldens/README.md): captures SillyTavern's requests for the prompt golden tests.
- [`tools/rendering-fixtures`](tools/rendering-fixtures/README.md): captures SillyTavern's output for the rendering
  fixtures.

Where the JanitorAI import fixtures come from is in
[`sharedLogic/src/jvmTest/resources/janitor/README.md`](sharedLogic/src/jvmTest/resources/janitor/README.md).

## Build

Use the `conventions.*` plugins from `dev-marzahn/conventions` for Kotlin Multiplatform, Android (including
[release signing](#releases)) and JVM builds, detekt, copy-paste detection (CPD), Android Lint, test tiers and
[`affectedCheck`](#checks). Keep Gloriana-specific settings in the `gloriana.*` plugins in `build-logic`:
`gloriana.android-app` (AndroidX Test Orchestrator, device-test timeout and watchdog, and stripping dependency and
release VCS metadata), `gloriana.device-tests` (library device-test timeout and watchdog), `gloriana.compose`,
`gloriana.koin`,
`gloriana.room` (Room, its compiler and the bundled SQLite driver), `gloriana.jcef` (the pinned
JetBrains Runtime `jbr` from `gradle/libs.versions.toml` that desktop runs and packages on, with JCEF; provisioned into
`~/.gradle/gloriana-jbr/` on first configuration so fresh checkouts build with the configuration cache on),
`gloriana.detekt` (adds the project's own rules from `detektRules`), `gloriana.elizabeth` (compares design files
with [Elizabeth Design](#look)), `gloriana.no-http-logging` (see
[Logs, keys and chats](#logs-keys-and-chats)), `gloriana.offline-smoke` (keeps network permissions out of the
[smoke build](#the-smoke-build)), `gloriana.smoke-test` (adds `fastCheck` to the `smoke-test` module),
`gloriana.benchmark` (kotlinx-benchmark, for `sharedLogic`) and `gloriana.test-jvm` (sets the test heap, caps parallel
test forks using `BUILD_SLOT_CPUS` and adds `checkScreenTestsAreHeavy`, see [Test tiers](#test-tiers)).

All targets compile to Java 17 bytecode. In common and Android code, use APIs available on Android 8 (API 26).
A method can compile against the JDK but fail on an older phone. The shared `NewApi` rule in detekt flags calls
such as `java.time.Duration.toSecondsPart()`, which needs API 31.

Compiler warnings fail the build in every module. One of them is an unused return value, such as the result of
`runCatching`, another standard library function like `map`, or a call to a lambda. If the code can ignore the
result, write `val _ = …`. To carry on after an unexpected failure, use a [fallback helper](#logs-keys-and-chats)
instead of dropping the `Result` of `runCatching`. The compiler doesn't flag every ignored result: it misses those of
the project's own functions and of Java methods such as `File.delete()`.

Tests in `sharedLogic` and `sharedUI` go in `jvmTest`: the modules have no Android host tests, so a `commonTest` would
run on the JVM only and make the Android plugin warn.

## Dependency injection

Koin, one module per layer: `logicModule` (`sharedLogic`), `uiModule` (`sharedUI`) and each app's platform module.
Each app has one app module (`androidAppModule`, `desktopAppModule`) that includes all three; the app starts Koin with
it. The Android app adds `fakeModules()`, which each build type defines in its own source set: empty in debug and
release, the fake model and the invented library in the [smoke build](#the-smoke-build).

`sharedUI` applies the Koin compiler plugin and uses its DSL (`viewModel<LibraryViewModel>()`), which wires
constructors at compile time; `sharedLogic` and the apps don't apply it. The apps call constructors in `single { … }`
lambdas. `sharedLogic` defines a class with `singleOf(::X)` or by calling its constructor in a `single { … }` lambda.
`singleOf` calls `get()` for every constructor parameter and never uses a default value, so use the lambda for a class
with a parameter that `get()` can't fill:

- one that keeps its default value, such as the `CoroutineDispatcher` of `CardSaver`;
- a list from `getAll()`;
- a value with no definition of its own, such as a constant.

The plugin's own graph check is off (`compileSafety = false` in `gloriana.koin`): it can't follow modules declared in
other Gradle modules, so a `verify()` test per platform (`AndroidGraphTest`, `DesktopGraphTest`) is the graph check.

`verify()` checks that the parameters of each defined type's public constructors have a definition. These pass without
one:

- a `String`, `Int`, `Long` or `Double`, and the types the test lists;
- a parameter with a default value;
- a `List` or `Lazy` whose element type has a definition or is one of the types above;
- a type whose full name is part of a defined type's full name: `logic.chat.Chat` has no definition, but
  `logic.chat.ChatLookup` does.

`verify()` misses:

- every dependency of a type with no public constructor, such as a class with an `internal constructor`
  (`ChatRepository`) or an implementation defined by its interface;
- a wrong `get()` in a `single { … }` lambda, since it doesn't run them;
- a parameter that `singleOf(::X)` can't fill, if it is one of those that pass without a definition.

`CharactersAndChatsGraphTest` in `sharedLogic` catches all three in the definitions that `charactersModule` and
`chatsModule` declare themselves: it builds each one, with its own stand-ins for what the platform modules define. It
builds a definition of an included module, such as `cardFilesModule`, only if one of those needs it.

Code that runs on `Dispatchers.IO`, `Dispatchers.Default` or `Dispatchers.Unconfined` takes it as the default value of a
`CoroutineDispatcher` parameter named after the work it runs:
`private val fileWrites: CoroutineDispatcher = Dispatchers.IO`. The default value means it needs no Koin definition.
Typed detekt (`InjectDispatcher`) fails on any of the three named inside a function body. In a test, pass a dispatcher on
the `runTest` scheduler, such as `StandardTestDispatcher(testScheduler)`. Use a real thread only where the test needs
one, for example because the code blocks its thread; `sharedUI`'s tests have `onWorkerThread` and `asyncOnWorkerThread`
(`ui/testing/WorkerThread.kt`) for that.

A function body may name `Dispatchers.Main` directly. A test replaces it with `Dispatchers.setMain`, and calls
`Dispatchers.resetMain` when it ends.

A feature whose implementation is shared JVM code (`jvmShared`) exposes its Koin module to common code through one
`internal expect val` (`cardFilesModule`, `vaultModule`, `debugModule`).

Debuggable-build hooks live in `logic.debug`: `DebugHooks` reads `debug/hooks.properties` in the library directory
(nothing in a release build)
and is the one binding of `Faults` and `DebugSwitches`. A write with fault points takes `Faults` and passes
`FaultPoint`s; a feature's switches are a `DebugSwitch` enum; both keys name their feature
(`fault.characters.DeleteRowRemoved=kill`, `fault.keys.NewKeysetStaged=fail`, `characters.import.hold=on`,
`assets.purge.now=on`, `keys.passphrase=on`). A hook that needs a value is a `DebugSetting` in the same file
(`janitor.api.baseUrl=…`), and a one-shot hook is a `DebugSignal`: a file in `debug/`, deleted when it is read.

### Classes that belong to one screen

**If a ViewModel and its helpers share a class that holds the screen's state, define them all in a Koin scope named
after the ViewModel.** Each ViewModel then gets its own instance of every `scoped` class, and all constructors in the
scope get that same instance. `uiModule` does this for the chat, shortened here:

```kotlin
scope<ChatViewModel> {
  scoped<CoroutineScope> { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }
  scoped<ShownChat>()
  scoped<ChatRenamer>()
  viewModel<ChatViewModel>()
}
```

- **Which classes go in:** the shared class (`ShownChat`) and every class that takes a scoped one (`ChatRenamer` takes
  `ShownChat`). They can also take definitions from outside the scope. Keep a helper that needs neither a scoped class
  nor state of its own per screen as a `single` outside, such as `MessageSaves`.
- **Clean-up:** pass the scope's `CoroutineScope`, and each scoped class with a `close()`, to the `ViewModel`
  constructor, as `ChatViewModel` does. Clearing the ViewModel then cancels the one and closes the others. Koin drops
  its scope at the same time, but doesn't call `close()` on what is in it.
- **At start:** each app's `startKoin` has to call `scopePerViewModel()` (`ui/di/UiModule.kt`), which makes Koin open a
  scope for each ViewModel. `GlorianaApplication` and desktop's `main` do. Without the call, opening the screen throws
  `NoDefinitionFoundException`.
- **What `verify()` misses:** it ignores scopes and never runs `startKoin`. It passes a `single` that takes a scoped
  class, which fails when Koin builds it, and it can't tell that `scopePerViewModel()` is missing.

In a test, get such a ViewModel with `LiveLibrary.viewModel` (`ui/testing/LiveLibrary.kt`), which opens the scope and
closes it with the ViewModel. `koin.get<ChatViewModel>()` throws `NoDefinitionFoundException`, though it works for a
ViewModel defined outside a scope. A test that starts its own `koinApplication` and gets the ViewModel through
`koinViewModel()` has to call `scopePerViewModel()` there too.

If the ViewModel or a scoped class takes a `SavedStateHandle`, as `ShownChat` does, pass one to `LiveLibrary.viewModel`.
`koinViewModel()` supplies it, but `LiveLibrary.viewModel` doesn't, and building the ViewModel fails without it:

```kotlin
library.viewModel<ChatViewModel> { parametersOf(SavedStateHandle()) }
```

## Storage

The library is one Room database, `GlorianaDatabase` in `sharedLogic`'s `storage` package, on the bundled SQLite
driver in WAL mode. Each platform's Koin module binds the database its builder makes (`androidGlorianaDatabase`,
`desktopGlorianaDatabase`). Both pass Room's generated `GlorianaDatabase_Impl` as the factory, so nothing finds it by
reflection and the desktop release's ProGuard keeps it. For the database, `desktopApp/proguard-rules.pro` keeps only
what the bundled driver's native code reaches by name: its native methods, and the `SQLiteException(String)`
constructor it throws. `DatabaseOpenedAtStart` opens the database at start on the app-wide `ApplicationScope`
(`logic.app`); start-up work that must follow it awaits its `opened`. `opened` is an `async` and reports no failure
itself: work that awaits it in a `launch` on the scope, such as `KeptLorebooksAtStart`, passes the failure to the
scope's `onFailure`. In the app that is `stopApp`: on Android the default crash handler, on desktop the stack trace and
exit code 1. The file is `library.db`:

- Android: the app's files directory, `/data/data/dev.marzahn.gloriana/files/library.db`
  (`dev.marzahn.gloriana.debug` for the debug build).
- Desktop: `Gloriana` for release builds or `Gloriana Debug` for debug runs, under the OS application-data
  directory: `~/Library/Application Support/` on macOS, `%APPDATA%` (or `~/AppData/Roaming`) on Windows,
  `$XDG_DATA_HOME` (or `~/.local/share`) on Linux. A variable that isn't an absolute path is ignored.

Context logs are in a second Room database, `ContextLogDatabase` (`logic.contextlog`), in `logs.db` beside `library.db`.

Files a row points to (avatars, a Character Card's assets) are in `assets/<first two hex digits>/<SHA-256>` beside
`library.db`. `AssetStore` writes a file to `assets/staging` while hashing it, syncs it, and renames it into place only
after the import has read the whole file, so a stored file is never partial and is never changed; rows hold the hash.

Storage conventions:

- **IDs and timestamps.** Use `IdFactory` for UUIDv7 ids and store them as 16-byte BLOBs. `PersonaDao` uses the
  timestamp prefix for recency and breaks ties by `nameSortKey`, name and full id. For rows with `updatedAt`, use
  `UpdatedAtClock.updatedAt(previous)` to take the larger of the current time and the previous value plus one.
  To record `deletedAt` too, read `now()` once and pass it to `updatedAt(previous, now)`.
- **Transactions.** Group writes that must succeed together in one `immediateTransaction` on the writer connection.
  `BulkBatchWriter` commits each batch separately, so earlier batches can survive a failed import.
- **Tombstones.** In the delete transaction, pass `Tombstones.record` an `EntityType` and one or more row keys, or
  write the tombstones in a DAO query with `INSERT_TOMBSTONES` and `OR_RENEW_TOMBSTONES`.
  Include join rows, with their ids in column order. Recording the same key again updates its tombstone.
  When undoing a deletion, drop its tombstones with `Tombstones.drop` in the transaction that restores the rows.
- **Keep a feature's entities and DAOs in its package** (`dev.marzahn.gloriana.logic.<feature>`); use its repositories
  and domain types from other code, so a feature can change its tables without touching another feature's code. Outside
  the feature, list them only in `GlorianaDatabase` in `logic.storage`. Bind a DAO that Koin injects in its feature's
  own module. `FeatureBoundaryTest` (Konsist) fails on code that names another feature's entity or DAO type, or that
  calls or references the database function returning its DAO (`database.folderDao()`, `GlorianaDatabase::folderDao`).
  It misses an entity or DAO that a feature's own function hands out, when the calling code doesn't name the type:
  return domain types from the functions other features call. It also misses SQL that names another feature's table, as
  `CharacterDao` does with chat's `messages`: before you change a table, search for its name and its constant
  (`MESSAGES_TABLE`).
- **Every schema change is a migration with its test.** Bump `DATABASE_VERSION`, keep the exported schema in
  `sharedLogic/schemas`, add the migration to `migrations`, and test it with `MigrationHarness`: `createAt` the
  previous version and write rows, then `migrateToLatest` and read them back through the DAOs. Never
  `fallbackToDestructiveMigration`: without a migration Room refuses to open the database, and the file stays as it
  was (`GlorianaDatabaseTest` checks this for a file from a newer version). For `logs.db`, bump `CONTEXT_LOG_VERSION`,
  add the migration in `buildContextLogDatabase` and test it with Room's `MigrationTestHelper`, as
  `AddAuthorsMigrationTest` does; `MigrationHarness` opens `library.db` only.

## Strings

Put UI strings, including accessibility labels, in `sharedUI/src/commonMain/composeResources`. Use plural resources
for plurals and placeholders for arguments. Never join pieces of translated text in code.
The strings Android itself shows, the launcher label and the background-work notification channel's name, are
Android resources in `androidApp/src/main/res/values/strings.xml`; `LauncherLabelTest` keeps the label equal to the
Compose `app_name`.

## Look

The default theme uses [Elizabeth Design](https://github.com/dev-marzahn/elizabeth-design), pinned to a release tag in
`build-logic/elizabeth.version`. `check` and `fastCheck` compare the generated `ElizabethTokens.kt`, Android launch
colours, static fonts and licences with the pin, through `:sharedUI:compareElizabeth`. That task fetches the release from
GitHub, so it needs a network connection unless Gradle has the result for the same files and pin. To compare without
Gradle, run this from the repo root:

```sh
bash build-logic/elizabeth.sh
```

`build-logic/elizabeth.files` lists the files to compare and update, each as its path in Elizabeth Design and its path
here. Add a line there for a new font or licence.

To update the pin and those files together, pass a release tag (`v<major>.<minor>.<patch>`):

```sh
bash build-logic/elizabeth.sh v100.0.0
```

Review the diff, update [third-party notices](THIRD_PARTY_NOTICES.md) if versions changed, and commit the files
together. Normal builds use the checked-in files. Don't edit `ElizabethTokens.kt`: change the source upstream or adjust
how `ui/theme/` maps it.

- **Tokens only.** Never hardcode colours, font sizes, radii, spacing, sizes, shadows, state alphas or animation
  durations in screens; read them from `GlorianaTheme` (`ui/theme/`). The `detektRules` checks ([Checks](#checks))
  enforce colours, font sizes and animation durations outside `ui/theme/` and tests.
- **Wrappers and shared states.** Use the wrappers in `ui/components/` instead of raw Material components in screens.
  Material ripple is off; `GlorianaTheme` sets the shared indication, and the wrappers supply token colours, focus
  outlines and shared interaction states. For custom interactive controls, use the shared helpers in
  `ui/theme/GlorianaIndication.kt`, `ui/components/Tappable.kt` and `ui/components/ControlFrame.kt` so hover, focus,
  press, disabled and reduced-motion states match the rest of the app.
- **Buttons.** Keep the default `kind` and `size` unless a case here fits or the screen's design names another kind.
  - **A label:** `GlorianaButton` (`Secondary`, `S`). `Primary` is a view's one main action (`SaveButton` on a
    `DetailPage`), `Ghost` Cancel or a minor action, `Danger` confirms a destructive step, `DangerTonal` one the user
    can undo. Use `XS` under a message or to fold text, `Shortcut` for chips that insert text or a long field's Preview.
  - **A busy button with an `icon`:** pass `running = true` and keep the label. A dot replaces the icon, the button
    ignores taps, and screen readers hear "In progress".
  - **A busy button without an icon:** change its label to what runs ("Deleting…"), since it has no place for the dot,
    and disable it. `GlorianaConfirmation` (`ui/components/Sheets.kt`) does both for its confirm button while you pass
    it a `busyLabel`. Pass `null` when nothing runs.
  - **Only an icon:** `GlorianaIconButton`, `GlorianaIconToggle` for on and off, `EditPencil` to edit a row's item. All
    bring a tooltip. `Outlined` suits one over the chat or beside a `Primary` button. Use `ButtonSize.XS.minHeight` as
    `size` to clear a search or slider, in the shortcut bar and under a message. The icon's size follows from `size`:
    pass `iconSize` to `GlorianaIconButton` only where the design gives the icon another size.
  - **Back:** `BackButton`, or on a `DetailPage` the `PageBack` you pass it. The label is the name of the page it leads
    to ("Settings"), without "Back to" or "From": the button itself tells screen readers "Back to Settings".
  - **Add:** `AddRow`, `M` after a page's list, `S` in a panel or form, `AddRowSize.forDensity` if a pane shows it too.
- **Panels and setting rows.** Build a page's section with `Panel` (`ui/components/Panels.kt`): it draws the heading,
  the frame, the padding of each of its `rows` and the dividers between them. Don't put a panel inside another.
  - **A section that folds:** `FoldablePanel` with a `PanelFold`. Keep `unfolded` in the page and flip it in `onToggle`.
    The panel animates the rows and tells screen readers whether it is expanded or collapsed.
  - **Rows the page lays out itself, such as reorderable ones:** `PanelHeading` over a `PanelFrame`. The frame adds no
    padding or dividers: put a `RowDivider` between the rows and pad each with `Modifier.panelRowPadding()`, except
    `SwitchRow` and rows with `tappablePanelRow`, which pad themselves.
  - **A small heading over a group of rows:** `GroupLabel`. Pass as `inset` the space before the rows' own content:
    `density.rowInset` over `ListRow`s, `topLevelListInset` over picker rows, `GlorianaTheme.spacing.s16` over a panel.
  - **A setting with a switch:** `SwitchRow` (`ui/components/SettingRows.kt`). The whole row toggles, shows hover, focus
    and press, and is one item for screen readers. For another layout, use `PanelSwitch` and place the `switch` it gives
    its content.
  - **A setting with a number field:** `SettingRow` with the field as `control`. Pass the error to both, and set
    the field's width with `Modifier.widthForTextSize(width)` so that large text fits. The row puts the field under the
    title and hint when there is too little room beside them.
  - **A row that opens something:** `Modifier.tappablePanelRow(onClick)` (`ui/components/Tappable.kt`).
  - **Padding:** `SwitchRow` and `tappablePanelRow` pad themselves. If you wrap one in another layout inside a `Panel`,
    put `Modifier.padsItselfInPanel()` on the outermost one, or the row is padded twice. `PanelSwitch` adds no padding:
    in a `Panel`, pass it `Modifier.padsItselfInPanel()` and put `Modifier.panelRowPadding()` on its content, so that
    the whole row toggles up to its edges.
- **Lists.** Build a list's rows with `ListRow` (`ui/components/ListRow.kt`). Pass `ListDensity.Pane` as `density` in a
  list pane, `Screen` elsewhere, and the same `density` to the parts below that take one.
  - **A row that can be selected:** pass `RowSelection.Selected` or `Unselected` as `selection`. The row draws the fill,
    edge, start mark and name colour. It tells screen readers whether it is selected only if it has an `onClick`.
  - **Text under the name:** a `RowLine` as `line` or `thirdLine`. `RowLine.Running` is for work in progress: it draws
    the running mark and fades in and out. Outside a `ListRow`, use `RunningLine`, or `RunningDot` for the mark alone.
  - **A row that lights up once for a live change:** pass a count as `liveChanges`, which only the `ListRow` with an
    `AnnotatedString` name takes, and add one for each change. The count a row first appears with doesn't light it up,
    and with reduced motion no change does. Count only while the list is on screen, as `ChatsScreen` does.
  - **A tag beside the name:** in `nameMark`, `DefaultMark` for "Default", `FadingMark` for one that comes and goes,
    `Mark` for a fixed one. Pass the first two their condition as `show` instead of using an `if`, so that they fade.
  - **The picture at the start:** as `avatar`, `RowTile` for an icon, `ChatAvatar` for a chat, `Avatar` for a Persona.
    Size the last two with `AvatarSize.ListPane` in a pane, else `AvatarSize.List`: `Avatar` takes it as `size`,
    `ChatAvatar` its `side`. For a Character, use `CharacterPicture`, and size and clip it yourself.
    `Avatar` and `CharacterPicture` fade a loaded image in, and without one draw the name's first letter or an icon.
  - **The end of a row that opens a page:** `density.chevron()` as `trailing`, which is `null` in a pane. In a row that
    isn't a `ListRow`, use `RowChevron`.
  - **The add row:** `AddRow`, sized as under **Buttons**. In a `LazyColumn`, give it and the rows
    `Modifier.listMotion(this)` and each item its own `key`, so that they fade and move when the list changes.
    `ReorderRow.modifier` includes `listMotion`.
  - **A picker:** `SearchablePickerList` with a `PickerRowFrame` for each row (both in `ui/picker/`). Pass whether the
    row is the picked one as `current`: the frame then draws the fill, edge and name colour of a selected `ListRow`, and
    a check at the end unless you pass another `trailing`.
- **Switches, checkboxes and radios with a label.** Wrap the label and its control in a row from
  `ui/components/GlorianaSelection.kt`: `SelectableRow` for one of several options, `ToggleableRow` for on or off. The
  row makes the label and control one click target and one item for screen readers. `SelectableRow` calls `onSelect` and
  has the radio button role. `ToggleableRow` calls `onChange` with the new value and takes its `role`: `Role.Switch` or
  `Role.Checkbox`.
  - Inside the row, use `GlorianaRadioButton` with `onClick = null`, or `GlorianaSwitch` or `GlorianaCheckbox` with
    `onCheckedChange = null`, so that only the row handles clicks.
  - Pass the control the `MutableInteractionSource` that the row gives its content, as `interactionSource`. The control
    then shows hover, focus and press for the whole row, and the row itself draws none. In a panel, `SwitchRow` and
    `PanelSwitch` do the reverse: the row shows them, and the switch is passed `drawsStates = false`.
  - If the choice can be disabled, pass `enabled` to both the row and the control.
  - For a radio with a title and a line of text under it, use `GlorianaRadioRow` (`ui/components/ChoiceSheet.kt`), a
    ready-made `SelectableRow`. It can't be disabled.
  - Put the `SelectableRow`s or `GlorianaRadioRow`s of one choice in a container with `Modifier.selectableGroup()`, so
    that screen readers treat them as one group. For a sheet that picks one of several options, use `SingleChoiceSheet`
    (`ui/components/ChoiceSheet.kt`), which supplies the group and its `GlorianaRadioRow`s.
  - If clicking the row does something else, such as open the item, don't use `ToggleableRow`. Give `GlorianaSwitch`
    its own `onCheckedChange`, and a `label` for screen readers.
- **Filter chips.** Pick the chip by what a tap does. Both are in `ui/components/GlorianaFilterChip.kt`. Set `selected`
  to true while the chip's filter is on, and to false on a chip that sets no filter, such as Library's sort chip. A
  selected chip shows `selectedLeadingIcon` instead of `leadingIcon`, so pass the filled icon there.
  - **Turns a filter on or off:** `GlorianaFilterChip`. `onClick` gets no value, so flip the filter there. Screen
    readers get a checkbox, checked while `selected` is true.
  - **Opens a menu or picker:** `GlorianaPickerChip`, with a `FilterChipPicker(open, onOpen)` as `picker`. For `open`,
    pass the state that shows the menu or picker, and set that state to true in `onOpen`. The chip draws an arrow,
    turned over while `open` is true. Screen readers get a button that is expanded or collapsed.
  - **Clears its filter too:** pass `GlorianaPickerChip` a `FilterChipClear(description, onClick)` as `clear` while the
    filter is on, and `null` while it is off. The clear button takes the arrow's place, and screen readers read its
    `description`.
- **Text fields.** Pick the field by what the user enters:
  - **Text:** `GlorianaTextField`, with the page's `String`. If the page also needs the selection, pass the `FieldText`
    that `rememberFieldText` (`ui/components/FieldText.kt`) makes from a `TextFieldValue`.
  - **Long text that needs a preview or the macro row and picker:** `LongTextField`
    (`ui/characters/fields/LongTextField.kt`), always inside a `LabelledField`, which shows the preview button above the
    field. `LongTextField` takes a `label` too, which names the field and its preview button for screen readers. On a
    `DetailPage` the macro row docks at the bottom while the field has focus; `FieldMacros.None` leaves it out.
  - **A key, custom header value or passphrase:** `SecretField` (`ui/connections/PassphraseParts.kt`). It sets `hidden`
    until the user shows the value; a hidden value can't be copied or cut, and screen readers get bullets.
  - **One of a list of options:** `GlorianaDropdownField` (`ui/components/GlorianaMenus.kt`). Its `label` names an
    option, not the field.
  - **A search:** `SearchField`, whose `placeholder` says what it searches. Where the screen focuses it on `/`, pass
    `shortcutHint = searchShortcutHint()`, which shows the key in the empty field on expanded windows. Elsewhere leave
    `shortcutHint` out.
  - **A number in a range:** `GlorianaSlider`. It takes its label as `name`, and its own `hint` (`null` for none) and
    `error`, so it needs no `LabelledField`. `scale` sets the range and step, `rangeText` tells screen readers the
    range, and `shown` formats a number for the ends of the track, the bubble over the handle and screen readers. The
    user can move the handle or type the amount in the slider's own field; `amountModifier` applies to that field.
    - **What you pass:** a `SliderAmount` (`ui/components/SliderAmount.kt`). `text` is what the field shows while it has
      focus. Without focus, the field draws a negative number with a minus sign (`−1.5` for `-1.5`) and cuts text that
      doesn't fit with an ellipsis. Both affect only the drawing: `text` stays as you passed it. `value` is the number
      in `text`, also when it is outside the range, and `null` when there is none. With `SliderStep.Whole`, pass `null`
      for a number with decimals (`1.5`) too: the slider checks only the range. `lastValid` is the last `value` within
      the range: the handle stays there while `value` is `null`. Where the slider can be unset, pass `null` as
      `lastValid` once `text` is empty, or the slider doesn't show as unset. `unit` is drawn after the amount.
      `canUnset = false` is for an amount that must be set: it removes the Unset button, and `onChange` never gets
      `null`.
    - **When the user types:** `onType` gets the field's text on every edit, also when it is empty, no number or outside
      the range. Store it unchanged and pass it back as `text`. When the user leaves the field after typing and
      `value` is within the range, `onChange` gets `value`, so the page can tidy the text (`1.50` to `1.5`). It gets no
      call when `value` is `null` or outside the range, or when `text` isn't what the user typed.
    - **When the user moves or clears the slider:** `onChange` gets the new number, or `null` when they clear it with
      the Unset button, Delete or Backspace on the track, or the screen reader action. Set `text` from it: the number
      as text, or empty for `null`. The number is always a `Double`: with `SliderStep.Whole`, write it without decimals
      (`50`, not `50.0`). A move to the number `value` already holds makes no call. Emptying the field by hand calls
      `onType("")` instead.
    - **`error`:** pass it whenever `text` is not acceptable. The slider hides it from the first edit until the user
      leaves the field or moves or clears the slider.
- **Field labels.** Wrap a text field or select in `LabelledField` (`ui/components/GlorianaTextField.kt`) and pass the
  label, hint and error there: `GlorianaTextField` and `GlorianaDropdownField` have no parameter for the field's label.
  The `GlorianaTextField` inside, also when another field wraps it, picks the label up and draws it within its frame.
  Pass the error to the field too, for its error colours. For an optional field, pass `optional = true`, which adds the
  translated marker to the label, and leave the marker out of the label's own string. Around a control without a
  `GlorianaTextField`, such as a segmented control, the label sits above. Wrap a number field in a `LabelledField` with
  `labelPlace = LabelPlace.Above`: number fields are narrow, and a label inside one is cut when it doesn't fit. A number
  field in a `SettingRow` (`ui/components/SettingRows.kt`) needs no `LabelledField`: the row shows the label, hint and
  error. When you build a group of text fields, wrap it in a `LabelledField` with `labelPlace = LabelPlace.Above` too,
  or each field in it shows the group's label. `TagsField` and `PronounFields` do this themselves, so don't wrap them
  in another one.
  - **Above the keyboard:** `LabelledField`, `SettingRow` and `GlorianaSlider` keep the `GlorianaTextField` being typed
    in above the keyboard, with its label and its hint or error. If these don't fit together, only the caret's line
    stays in view, as it always does for a `LongTextField` on a `DetailPage`.
  - **`Modifier.keptInViewWhileTypedIn()`** (`ui/components/FieldInView.kt`) does the same for a field outside those
    three: add it to the container that holds the field and its hint or error. If a group has several rows of fields and
    the fields have no `LabelledField` or `SettingRow` of their own, as in `PronounFields`, add it to each row, around
    the row's labels, fields and hints, even when a `LabelledField` wraps the whole group. A field uses the nearest one
    around it, so its row comes into view rather than the whole group.
- **Key hints.** Draw a keyboard key with `Kbd` (`ui/components/Kbd.kt`): `Kbd("/")` for a key that reads as written,
  `Kbd(Kbd.Modifier(symbol, spokenName))` for a symbol that screen readers need a name for.
- **Width classes.** Drive responsive layout, navigation chrome, sheets and desktop pointer density from
  `ui/theme/WidthClass.kt` rather than raw window-width checks.
- **Screens and navigation.** Build top-level screens with `ui/navigation/TopLevelScreen.kt`, navigate through
  `ui/navigation/ShellNavigator.kt`, and build detail pages with `ui/components/DetailPage.kt`. Format keys, values or
  addresses inside copy in monospace through `ui/components/CodeInCopy.kt`. Pushed screens pop on system Back and
  Escape; Back on a destination root goes to Chats, and Escape on a root does nothing. Background work from a top-level
  list that opens a page or acts on the shell must run only while that destination's root is on screen
  (`ui/navigation/WhileRootShown.kt`, `ui/navigation/PageOpener.kt`).
- **Unsaved changes.** Hold a page's edited draft in `ui/state/UnsavedCopy.kt` (fed every stored emission from the row
  collector) and register dirty state through `ui/navigation/UnsavedPages.kt` so navigation and desktop quit prompt once
  before discarding edits.
- **Fonts and icons.** Put static TTF files in `sharedUI/src/commonMain/composeResources/font`, vector drawables in
  `composeResources/drawable` and licences in `composeResources/files/licenses`. See the
  [third-party notices](THIRD_PARTY_NOTICES.md) for the bundled assets.

## Logs, keys and chats

Never log an API key, custom header value or message text, put one in an error message, or send one anywhere but the
host the user set up for it. A log line can't be taken back once it is in a crash report or a shared bug report.
The `checkNoHttpLogging` task (part of `check`, from `gloriana.no-http-logging`) refuses Ktor's and OkHttp's HTTP
loggers on each app's shipped runtime classpath, and `NoHttpLoggingTest` refuses their imports in production sources.
`KeysAtRestTest` saves a Connection with a marker key and header value through `ConnectionRepository`, searches
every file the app writes, with the database open, in UTF-8 and UTF-16, and the test's standard output, standard error
and `java.util.logging` output for the markers, then deletes the Connection and checks that no ciphertext of it opens.
`KeysAtRestDeviceTest` does the same in the Android app's data directory and its logcat; it repeats the JVM test's
small search helpers, since an Android test can't use the JVM test sources.

When an unexpected failure becomes a fallback, keep its cause with a helper from `logic.app`. The helper records the
failure in the problem log (logcat on Android, standard error on desktop), so don't log it again at the call site:

- For a suspending call, use `failingAs(fallback) { … }`. Pass `storageFull = …` too if a full storage needs its own
  result.
- For a call that doesn't suspend, use `fallingBackTo(fallback) { … }`. Unlike the other helpers, it also catches an
  `Error`, such as a missing native library.
- For a flow, use `.fallingBackTo(fallback)` instead of `.catch { emit(fallback) }`.
- If the result depends on the exception, use `failingAs(recordingCause { cause -> … }) { … }`. `failingAs` records
  nothing for a handler passed without `recordingCause`: that handler must record an unexpected cause or pass it on.

An expected failure, such as text that doesn't parse or a host that can't be reached, is an answer: handle it by its
exception type or with a parser that returns null, and record nothing.

The problem log writes only the types and stack traces of an exception, its causes and its suppressed exceptions. It
leaves out their messages, which can quote chat text or a key, whether a helper makes the entry or you write it
directly. Where no helper fits, call `FallbackLog.record(cause)`, or `ProblemLog.record(message, cause)` to give the
entry its own text. That text is written as it is: put any detail the entry needs there in fixed words, as
`RegexFailureReason.fixedWords` does, never an exception's message, chat text, a key or a custom header value.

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
  values `findings` lists as missing. `prepare(KeysOpening.IfPassphraseProtected)` opens only a passphrase
  keyset (no keychain is asked) and leaves a device keyset closed; the keys gate calls it at launch and asks for the
  passphrase whenever the keys are passphrase-protected. `prepare(KeysOpening.IfStored)` checks for a Connection data key or a
  Janitor session key. If either exists or the check fails, the vault tries to open the stored keyset.
- At start (`DataKeysSweptAtStart`, through `prepare(KeysOpening.IfPassphraseProtected)`) the vault removes every data
  key whose Connection `StoredConnections` (bound in `connectionsModule`) doesn't list, so a crash between a delete and
  its `erase` still erases the key. The same sweep deletes a stored JanitorAI session whose key file is gone. If the ids
  or the files can't be read or written, the sweep fails nothing and runs again at the next `prepare`, `seal`, `open`,
  `erase` or JanitorAI session call, until the first `seal` or JanitorAI session save of the run, after which it waits
  for the next start. Neither `erase` nor the sweep opens the keyset; `erase` answers `KeyFileResult.Unavailable` when
  the file can't be written. Distinguish `OpenResult.Missing` from `OpenResult.Blocked` and check `why` for `Locked`,
  `Unreadable` or `Unavailable`.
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
  passphrase again before the next launch. If the stored keyset file is missing or damaged, it also answers
  `NotAvailable` and keeps the vault as it was. If reading the file fails, it answers `NotAvailable` too, but the vault
  closes and needs the passphrase again. `reset` (a forgotten or damaged passphrase) and `replaceDeviceKeyset` (Start
  over) erase every data key first, then write the new keyset; the rows keep their ciphertext, which then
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

- `ConnectionDraft.check` (`logic.connection`) is the one check of a form, for the save and the probe: its `Ready`
  result holds the normalised fields and the `SecretSources`, where each key or header value comes from (typed, or a
  stored secret and its slot). The save also passes it a taken name to refuse, and refuses a stored secret that turns
  out to be missing when it moves it to another slot. Only the save calls `KeyVault.sealConnection`, which turns the
  sources into the `Connection` to store: a stored secret already in its slot stays as it is, and any other value is
  sealed for its slot. A request's secret values are opened in one place, `openSecrets`, from sources, mapping a
  missing value or a blocked vault to its `ModelApiError`; `Connection.secretSources()` gives a saved Connection's.
- Each API format is one `FormatAdapter`: its path and model list target, its own headers, its key header, the
  request body (the Connection's custom body JSON merged over it with `mergedWith`) and the readers for a stream and a
  whole reply. A `StreamReader` keeps its own `ReplyState` and decides the final events, also when a stream ends early
  (`ended`). Custom headers come after the adapter's and replace one of the same name. Whether a reply streams is
  `ConnectionFields.streamValue`, the merged body's `stream`; the draft check refuses one that isn't a JSON boolean.
- `Sampler`, `SamplerRange` and each `ApiFormat`'s `samplerRanges` (`logic.connection`) are the one sampler model:
  the save checks and `mergeSamplers` both use them. For supported samplers, a Connection value takes
  precedence over an in-range global value. The Preset sampler offer uses `sentValue` for this choice. Check the
  final body too: each adapter merges custom JSON after `samplers.putInto`, so it can override the choice.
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
- Build every HTTP client, for models or anything else, on `httpEngine` (`logic.network`). When Android refuses a name
  lookup, as it does in an app without network permission, a plain OkHttp client crashes the app; `httpEngine` turns
  the refusal into an unknown host. `SharedHttpEngineTest` fails on production code outside `logic.network` that
  imports Ktor's OkHttp engine or `OkHttpClient`.
- Read a body that isn't an event stream with `readAtMost` (`logic.files`), never without a limit. It rethrows the
  cause of a connection that broke off, so a partial body is `Unreachable` or `Timeout` and never taken as whole. A
  whole reply or model list over 16 MiB (`WHOLE_REPLY_MAX_BYTES`) is a `HostError`.
- Every host body that becomes an error (`KeyRejected`, `RateLimited`, `HostError`) goes through `Scrubber.errorBody`
  where the error is made: `HostCalls` for a status, a streaming request answered without an event stream or a reply
  over the limit, the `StreamReader` for an error in the stream, `ModelReplies` for an error in a 200 body,
  `modelListOf` for a 200 body that isn't a model list. A successful reply is never scrubbed, since a short key would
  cut into its JSON.
- The scrubber masks the key and every custom header value the request sends. It also masks the part after the scheme
  on its own: after any scheme in `Authorization`, and after `Bearer`, `Basic` or `Token` (in any letter case) in
  other headers. A value of 8 characters or more is masked anywhere, also inside a longer word. A shorter one is masked
  only where no letter or digit is directly beside it, so a value of `off` leaves “office” alone. JSON escapes and
  percent-encoding count as the characters they stand for, in a value and beside it. A header the format always
  sends, such as `anthropic-version`, is masked only when a custom header replaces it.
- An error body is cut to its first 8,192 characters (`ERROR_BODY_MAX_CHARACTERS`), and a value that runs across the
  cut is still masked. `hostMessage`, the host's own words, is found in the unmasked body and then masked, so a value
  that matches a field name or a number in the JSON can't hide it. A cut body has no `hostMessage`.
- A stream stops being read at its format's last event (once `StreamReader.over` is set), so nothing a host sends or fails after
  it reaches the caller.
- Plain `http` reaches private-network addresses only. The plain client never uses a proxy (`Proxy.NO_PROXY` and
  sockets made with it, since a bare `Socket` still asks the system for a SOCKS proxy), refuses an address literal
  that isn't private, and resolves names through `PrivateAddressesOnly`, which refuses a name unless every address
  is private; OkHttp connects only to the addresses it returns. Android's network security config permits
  cleartext and trusts system CAs only, so this check is the rule. Desktop sets `java.net.useSystemProxies` in `main`
  before Koin starts, so `https` requests take the system proxy.
- In tests that send a request, run the adapters against the stub host in-process (`startStubHost`), never a mock
  engine.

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

**While you work, run `./gradlew affectedCheck`.** It compares your checkout with the point where your branch left
`origin`'s default branch, uncommitted and untracked files included. Then it:

- compiles every module, device tests included, except [the walk](#the-walk) and the app's `src/release` and
  `src/smoke`;
- runs typed detekt on the Kotlin files you changed;
- runs every [fast test](#test-tiers) your change can reach, and reports
  [how long the tests of your latest runs took](https://github.com/dev-marzahn/conventions/blob/108.1.0/docs/quality.md#the-p90-of-the-test-time).

After a change to a build file, it runs every fast test. The conventions explain
[what a pass guarantees](https://github.com/dev-marzahn/conventions/blob/108.1.0/docs/quality.md#what-a-pass-guarantees)
and [what it can't see](https://github.com/dev-marzahn/conventions/blob/108.1.0/docs/quality.md#what-it-cant-see).

**A pull request adds the rest of `./gradlew fastCheck`:** all fast tests, typed detekt on whole modules, copy-paste
detection, `checkNoHttpLogging`, `checkScreenTestsAreHeavy` (see [Test tiers](#test-tiers)), the Konsist architecture
tests (`:sharedLogic:archTest`), `:build-logic:check` and the comparison with [Elizabeth Design](#look)
(`:sharedUI:compareElizabeth`). It also [builds the release variant and counts the changed lines](#pull-requests).
To see what `fastCheck` reports before you push, run it yourself. `./gradlew check` runs the same checks, but its tests
have no [time limit](#test-tiers).

**Typed detekt is split by variant.** `check` and `fastCheck` run it on the Android app's debug variant and its unit
tests, the Android code of `sharedLogic` and `sharedUI`, and the JVM code of every [module](#modules): main, tests, the
benchmark and Compose's `dev` compilations. `./gradlew detektNonDebug` runs it on the modules' other variants: the
app's release and smoke variants, [the walk](#the-walk) and the device tests of `androidApp`, `sharedLogic` and
`sharedUI`. A pull request's [release build](#pull-requests) runs `detektNonDebug`, so run it yourself after changing a
device test, the walk or `androidApp/src/smoke`. No task runs detekt on `build-logic`, which is a separate build.

**Android Lint runs separately.** Run `./gradlew lint` from the repo root to check your changes locally.
`affectedCheck`, `fastCheck` and `check` don't run Lint. A pull request's [release build](#pull-requests) runs it on
`androidApp` alone, so a finding in `sharedLogic` or `sharedUI` otherwise shows only in the nightly.

- detekt runs the shared conventions rules plus the Compose rules, layered with `config/detekt/detekt.yml`, where the
  project differs: Material 2 is refused, since the app is Material 3 only; `TooManyFunctions` skips Room's `@Dao` and
  `@Database` classes, `logicTesting` and the test source sets the file lists; and a `CompositionLocal` must be on the
  file's allowlist. Existing detekt findings are recorded per module and source set in
  `<module>/detekt-baseline-*.xml`.
- **A function may take 5 parameters and a constructor 6** (`LongParameterList`), in tests too. One over the limit is
  missing a class that owns some of its work. Find the part of the work that uses only some of the parameters, and move
  it into a class of its own together with them.
  - **Example:** `ChatSummaryStatus` (`ui/chats/`) works out what a chat shows about its Summary, and
    `ChatSummaryActions` carries out what the user taps there. They share one dependency, `SummaryWarningDismissals`.
    A single class for both jobs would need 7.
  - **A class that only carries dependencies isn't the fix.** The work stays where it was and needs as much as before.
  - **Values that only make sense together** can become a type. If a type already holds them, move the function there.
  - The rule skips [composables](https://github.com/dev-marzahn/conventions/blob/108.1.0/docs/quality.md#compose-rules),
    overrides and the constructors of data classes.
- A `LaunchedEffect` that calls nothing suspending fails typed detekt (`UnnecessaryLaunchedEffect`). Use a `SideEffect`
  with keys instead. It runs before layout, so for work that needs the content laid out, such as a focus request, use
  `Modifier.focusOnceLaidOut` or `Modifier.onceLaidOut` (`ui/components/OnceLaidOut.kt`).
- For the project's own `@Serializable` classes, pass `serializer<X>()` everywhere, never `X.serializer()`. detekt runs
  no compiler plugins, so it can't resolve the `X.serializer()` generated for a class it is analysing. In code that uses
  it, a rule that needs types can miss a finding or report a wrong one, such as `RedundantSuspendModifier` or
  `UnsafeCast`. `encodeToString(value)` and `decodeFromString<X>(text)` need no serializer at all. Library serializers
  such as `String.serializer()` do resolve. The module that calls `serializer<X>()`, `encodeToString(value)` or
  `decodeFromString<X>(text)` must apply the Kotlin serialization plugin itself, even if `X` comes from a module that
  does: look for `alias(conventions.plugins.kotlin.serialization)` in its `build.gradle.kts`. Without the plugin the
  call still compiles, but it looks up the serializer by reflection at run time. In a release build, that lookup depends
  on the shrinker's keep rules. Unit tests run on unshrunk code, so they pass either way.
- Typed detekt prints "compiler errors found during analysis" for the main code of `sharedLogic` and `sharedUI`. These
  errors come from `expect`/`actual` pairs, which detekt wrongly rejects
  ([detekt#9602](https://github.com/detekt/detekt/issues/9602)). `affectedCheck` can also print the line for correct
  code in any module, because it analyses the changed files alone.
- A test that asserts on time it measured (`MeasuredTimeAssertion`) or waits on the real clock (`RealTimeWait`) fails
  typed detekt: in `check` and `fastCheck` for a module's JVM test, in `detektNonDebug` for a device test. Assert what
  the code did, and wait for a signal such as a `Flow`, a latch or Compose's `waitUntil`, or use virtual time in
  `runTest`. A timeout that only stops a hung test passes. The rules don't cover `build-logic`'s tests and miss some
  cases elsewhere, such as a `delay` in a suspending helper, so keep those out yourself. The conventions list
  [what each rule reports](https://github.com/dev-marzahn/conventions/blob/108.1.0/docs/rules.md#conventions--measuredtimeassertion).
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
  generated sources. The app also skips `ChromeOsAbiSupport`, which asks for an `x86_64` build: the
  [ABI list](#releases) has one.
- Lint checks shipped Android code only: the Android target of `sharedLogic` and `sharedUI`, with the common code
  they share with desktop, and the app. It skips the desktop target and test sources.

To run one fast test, name it on the module's plain test task, such as
`./gradlew :sharedUI:jvmTest --tests '*TagVocabularyTest'`. That task fails with "No tests found" for a name that
matches only heavy tests: name those on `heavyTest`. In `sharedUI`, `heavyTest` also starts `jvmJcefTest` and `heavyWindowTest`,
so leave them out:

```sh
./gradlew :sharedUI:heavyTest --tests '*TopLevelScreenTest' -x jvmJcefTest -x heavyWindowTest
```

**`heavyTest` passes without running anything if the name matches no heavy test.** Check that the test is in the
report before you take the pass for a result.

`./gradlew heavyTest` runs the whole heavy tier. It opens [windows on your screen](#desktop-window-tests) and needs a
display. The Konsist architecture rules read every module's sources, so they run in their own task,
`:sharedLogic:archTest`: a change in `sharedUI` or an app doesn't rerun `:sharedLogic:jvmTest`.

Set `BUILD_SLOT_CPUS` to the build's CPU budget (default 2). `gloriana.test-jvm` caps parallel test forks at half that
budget, rounded up. `jvmJcefTest` and `heavyWindowTest` use one fork each.

To run the instrumented tests for `androidApp`, `sharedLogic` and `sharedUI`, connect an Android device or
start an emulator, then run `./gradlew deviceTest` from the repo root. Each device test carries a 90-second
`AndroidJUnitRunner` timeout (`timeout_msec=90000`), and `build-logic` adds a watchdog that dumps device state and
fails a device-test task still running after 10 minutes. The stack traces of failed tests are in the module's
`build/reports/androidTests/connected/` (HTML) and `build/outputs/androidTest-results/connected/` (XML).

The nightly runs the device tests on emulators with API 26 and API 37. If a device test, a heavy JVM test,
`detektNonDebug` or Android Lint fails there, nothing is published, and the commit can't be [released](#releases) until
a nightly passes on it. The run's summary names each failed test, with its exception type and a line of the test class
if the report has them. For the stack trace, run the test on your machine. The conventions show
[what the summary looks like](https://github.com/dev-marzahn/conventions/blob/108.1.0/docs/workflows.md#failed-and-skipped-tests).

### Test tiers

JVM tests are split into two tiers:

- **Fast tier** (unannotated tests): for unit and in-process tests. Keep out any test that needs a browser (JCEF),
  Compose UI rendering, an emulator, Docker, a real network or `xvfb`.
- **Heavy tier** (annotated tests): for end-to-end (live JCEF), Compose UI, screenshot and any other slow test.

Mark a heavy test class or function with an annotation from `dev.marzahn.gloriana.logic.testing` naming its kind:

- `@HeavyE2e` for end-to-end and live-browser tests (live JCEF tests also carry `@Tag(JCEF_LIVE_TAG)` so they run in
  the isolated `jvmJcefTest` JVM).
- `@HeavyUi` for Compose UI tests (`runComposeUiTest`, `ImageComposeScene`). A test that opens a real window needs a
  second mark, see [Desktop window tests](#desktop-window-tests).
- `@HeavyScreenshot` for screenshot capture and pixel-comparison tests.
- `@HeavySlow` for other slow tests.

Each annotation applies the JUnit tag `heavy` and its kind tag (`e2e`, `ui`, `screenshot` or `slow`). `fastTest`,
`affectedTest` (the tests of `affectedCheck`) and each module's plain test task, such as `jvmTest`, exclude `heavy`;
`heavyTest` includes only `heavy`. In `sharedUI`, two tags keep a test out of all of these. Each has a task of its own,
which `:sharedUI:heavyTest` starts when it ends:

| Task | Tests |
| --- | --- |
| `:sharedUI:jvmJcefTest` | `@Tag(JCEF_LIVE_TAG)` |
| `:sharedUI:heavyWindowTest` | `@Tag(DESKTOP_WINDOW_TAG)` |

**On your machine, a fast test that takes over 10 seconds fails `fastCheck` and `affectedCheck`.** The limit is off on
CI and in the plain test tasks. It counts elapsed time, so a test close to it can fail while the machine is busy. Make
the test faster, raise its limit with
[`@TimeLimit`](https://github.com/dev-marzahn/conventions/blob/108.1.0/docs/quality.md#the-time-limit-on-fast-tests), or
mark it heavy if it isn't worth running on every pull request.

`./gradlew checkScreenTestsAreHeavy` (part of `check` and `fastCheck`) fails on a JVM test that draws Compose UI but
would run in the fast tier. It names each test and the line that draws. Add `@HeavyUi` to the test function, or to its
class if every test in it draws; any other annotation above also passes. The check follows a test's calls through the
project's code, set-up functions and shared helpers included, to a Compose entry point such as `runComposeUiTest`,
`ImageComposeScene` or `ComposeWindow`. `build-logic/src/main/kotlin/DrawingCode.kt` lists the entry points: add any
missing one there. A call to an interface or an overridable method counts as drawing if any implementation in the
project draws, so the check can report a test that doesn't draw.

Nothing checks the other annotations. Add them yourself to end-to-end, live-browser, slow and other heavy tests that
don't draw Compose UI. Also annotate any test that draws only through reflection or a JUnit extension, which the check
can't see.

#### Desktop window tests

Put a test that opens a desktop window in `sharedUI`, open the window with `withDesktopWindow`
(`ui/testing/DesktopWindow.kt`) and mark the test or its class with `@Tag(DESKTOP_WINDOW_TAG)` beside `@HeavyUi`.
Without the tag, the test runs in `:sharedUI:heavyTest`, where it fails because that task is headless. `check`,
`fastCheck` and a pull request run no heavy test, so they don't catch a missing tag.

`./gradlew :sharedUI:heavyWindowTest` runs these tests alone, and `./gradlew heavyTest` runs them with the rest of the
heavy tier. Both open real windows on your screen and fail without a display. Some of the tests press keys and fail if
their window doesn't get the keyboard focus, so leave the windows alone while they run. On Linux without a display,
run the command under `xvfb-run`, as CI does.

### The walk

The walk opens the [smoke build](#the-smoke-build) on an empty library and checks that the welcome screen shows. Then
it opens the invented library and goes through the main screens. `AppWalk.kt` in `smoke-test` lists its steps, and
`AppOnScreen.kt` does the waiting and tapping. The `smoke` job of `canary.yml` and `nightly.yml` runs it on API 37
before they [publish](#ci).

**No pull request check runs the walk.** It finds things by their labels and by the invented library's names and counts,
such as "5 entries · 5 on". If you change one that it uses, change `AppWalk.kt` in the same pull request. Otherwise the
walk fails on `main`, and canary and nightly publish nothing until it is fixed. To run it in CI before you merge,
[start the nightly on your branch](#canary-and-nightly).

`affectedCheck` and `fastCheck` don't compile the walk; `./gradlew :smoke-test:compileSmokeSources` does. To run the
walk on a connected device or emulator, use `./gradlew :smoke-test:connectedSmokeAndroidTest`. It installs the smoke
build and clears its data, so uninstall a release build first. When the run ends, passed or failed, Gradle
uninstalls the app, including a smoke build you installed by hand. Animations are off during the run.

If the job fails, the run's summary says what failed, with the stack trace of a crash. The logs and the R8 mapping are
in the run's artifact, `smoke-canary-api-37.0` or `smoke-nightly-api-37.0`. The conventions explain
[how to read the crash and find the commit](https://github.com/dev-marzahn/conventions/blob/108.1.0/docs/workflows.md#when-the-smoke-job-fails)
and [how a smoke build and its walk are set up](https://github.com/dev-marzahn/conventions/blob/108.1.0/docs/plugins.md#the-smoke-build).

## CI

GitHub Actions runs the workflows in `.github/workflows`:

| Workflow | Trigger | Checks and output |
| --- | --- | --- |
| `check.yml` | Pull requests, the merge queue and pushes to `main` | `fastCheck` |
| `size.yml` | Pull requests, also when a label changes, and the merge queue | The [size count](#pull-requests) |
| `release-build.yml` | Pull requests and the merge queue | The [release build](#pull-requests) |
| `canary.yml` | Pushes to `main` | [The walk](#the-walk), the signed APKs and the [desktop installers](#packaging), published as the rolling `canary` prerelease without waiting for a nightly |
| `nightly.yml` | Daily at 02:15 UTC or manual dispatch | Heavy tests under `xvfb`, Android Lint, `detektNonDebug` and emulator device tests. If they pass, the walk, random events, the signed APKs and the desktop installers, published as the rolling `nightly` prerelease |
| `promote.yml` | Manual dispatch on `main` | Check that a nightly passed on the commit, build the signed APKs and desktop installers from it again with the release's version, wait for one review and publish the [release](#releases). Runs no tests |
| `retry.yml` | The end of a canary or nightly | Rerun its failed jobs if [none of them got a runner](#canary-and-nightly) |
| `drift.yml` | Daily at 02:45 UTC or manual dispatch | Shared conventions drift check: fails if the oldest `dev-marzahn/conventions` pin has been superseded for longer than [its limit](https://github.com/dev-marzahn/conventions/blob/108.1.0/docs/keeping-up.md#the-drift-check), if a pin isn't a release, or if nothing is pinned |

Keep the drift check in its own workflow. A pin gets too old as time passes, so in `check.yml` the check would fail
pull requests that never touched it. In `nightly.yml` it would fail the whole run, so the heavy tests would run again
each night, even on a commit they already passed on, and the commit couldn't be released.

Every job in `.github/workflows` calls a shared workflow from `dev-marzahn/conventions`. When you update them, keep the
`uses:` tags, the [Gradle versions](#versions) and the links to the conventions' docs in this file on the same release.

The shared workflows and the Elizabeth Design fetch (`build-logic/elizabeth.version`) are pinned to release tags whose
repos lock them against moving. Renovate proposes dependency and workflow updates via `renovate.json`.

### Pull requests

`main` requires three checks, and a pull request reaches it through the merge queue, which needs the same three on the
commit it is about to merge:

| Check | What it does |
| --- | --- |
| `check / Run fastCheck` | Runs [`fastCheck`](#checks). |
| `pr-size / Count changed lines` | Fails over 1,500 changed lines. The queue skips the count, which passes there. |
| `release / Build the release variant` | Builds the release APKs with a throwaway key: R8, Android Lint on `androidApp` and the signing. Then runs `detektNonDebug`. |

**Pull requests run no heavy tests, no device tests, no Lint on `sharedLogic` and `sharedUI`, no walk, and build no
installers.** Those run on `main`: the walk and the packaging in the canary, all of them in the nightly. If your change
could break one, run it yourself before you merge.

**A failed fast test that your change can't reach doesn't fail the check.** The check opens an issue labelled
`flaky-test` for the test's class, and failures in that class don't count until the issue is closed. On a pull request
from a fork, the check can't open issues, so every failed test fails it. The conventions list
[when a failure counts](https://github.com/dev-marzahn/conventions/blob/108.1.0/docs/workflows.md#flaky-tests).

**The size count adds up added and deleted lines, docs and config included.** It leaves out test folders,
lockfiles, and folders named `golden`, `snapshots` or `generated`
([the full list](https://github.com/dev-marzahn/conventions/blob/108.1.0/docs/workflows.md#pull-request-size)).
[The walk](#the-walk) counts, and so do generated files elsewhere, such as `ElizabethTokens.kt` and the Room schemas.
Over the limit, split the pull request. Use the `oversize` label only for a mechanical change, such as a rename, a move
or a generated migration, and say why in the description.

### Canary and nightly

The scheduled nightly skips a commit that a nightly already passed on. To rebuild the same commit, start the nightly by
hand on `main`.

**You can start the nightly on a branch to test it before you merge**, with
`gh workflow run nightly.yml --ref <branch>`. It runs the heavy tests, Lint, `detektNonDebug` and the device tests, and
if they pass, [the walk](#the-walk) and the desktop installers. The run always ends red and publishes nothing, because
only `main` can use the signing key for the APKs. Look at the other jobs for your result. Your run shares one queue with
the nightlies of `main`: while it runs, the scheduled nightly waits, and starting another nightly on any branch cancels
the waiting one.

**Canary and nightly publish only after [the walk](#the-walk) has passed on the shrunk app.** Nightly then also sends
the app random events. If a step fails, or the app crashes or stops responding, nothing is published and the channel
stays on its last published build.

**Canary builds the newest `main`, not every push.** While one canary runs, one more can wait. A newer push replaces
the waiting canary and never cancels the running one.

**A green canary or nightly may have published nothing.** The channel then stays as it is, for one of these reasons:

- **The files under `.github/workflows` changed on `main` during the run.** GitHub refuses a release of the older
  commit, also when you rerun it. The newer commit's run publishes instead: for a canary, the one its push started; for
  a nightly, the next scheduled one or one you start by hand. If the workflows change in the last seconds of publishing,
  the run can fail instead, and
  [the channel can lose its release](https://github.com/dev-marzahn/conventions/blob/108.1.0/docs/workflows.md#a-workflow-change-in-the-last-seconds)
  until its next run.
- **The channel is already on a newer commit**, for example because you reran an old run.
- **A signing secret is missing** from the GitHub environment `signing`. The run warns about it and builds no APK.
  After you set the secret, start the nightly by hand on `main`. The scheduled one skips a commit whose nightly ended
  green, even without APKs, and you can't promote that commit until a nightly publishes it.

In the first two cases, a notice on the run's page starts with "No canary published from" or "No nightly published
from".

**To retry a failed canary, nightly or promotion, use "Re-run failed jobs".** The jobs that passed keep their results. If
a canary or nightly failed with `Stable version changed since the build; rebuild before publishing`, use "Re-run all
jobs" instead: a release came out during the run, so the APKs and installers have to be built again with a new version.

**If GitHub finds no runner for a job of a canary or nightly, `retry.yml` reruns the failed jobs** and those that depend
on them, up to three attempts in all. It does so only if every failed job lacked a runner and no newer run of the
workflow exists
([the exact conditions](https://github.com/dev-marzahn/conventions/blob/108.1.0/docs/workflows.md#when-github-has-no-runner)).
Rerun a promotion yourself.

### Packaging

Canary, nightly and promotion build the packages with these Gradle tasks:

| Package | Task |
| --- | --- |
| APKs | `:androidApp:assembleRelease` |
| AppImage | `:desktopApp:createReleaseDistributable` builds the app, and the shared workflow packs it |
| msi | `:desktopApp:packageReleaseLzxMsi`, which compresses better than Compose's `packageReleaseMsi`. Windows only |
| deb | `:desktopApp:packageReleaseDeb`. Linux only |

The desktop tasks fail if the packaged app lacks its JCEF library. `packageReleaseLzxMsi` also unpacks the msi and
fails if a file differs from the packaged app.

**If an installer fails a check, nothing is published.** The
[shared workflow](https://github.com/dev-marzahn/conventions/blob/108.1.0/docs/workflows.md#desktop-installers) checks
the finished installers in a canary, a nightly and a promotion:

- **Size:** each installer may have at most 300 MB (`max-installer-mb`).
- **First screen:** the workflow starts the app from every installer, and the app has to draw its first screen.

The conventions explain
[what is checked in each installer](https://github.com/dev-marzahn/conventions/blob/108.1.0/docs/workflows.md#what-is-checked-in-each-installer),
including what the checks miss, and
[what to do when an installer fails a check](https://github.com/dev-marzahn/conventions/blob/108.1.0/docs/workflows.md#when-an-installer-fails-a-check).

Each prerelease and release also has `SHA256SUMS`, and git-cliff writes its notes from the commits, as `cliff.toml`
says. The files of a promoted release also have [attestations](README.md#check-a-download).
