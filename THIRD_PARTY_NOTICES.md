# Third-party notices

The filenames below link to the licence texts bundled with Gloriana, in two folders:

- [`sharedUI/src/commonMain/composeResources/files/licenses/`](sharedUI/src/commonMain/composeResources/files/licenses/)
  ships in the Android and desktop apps (fonts, icons, Apache 2.0, and libraries marked `Android, desktop`).
- [`sharedUI/src/jvmMain/composeResources/files/licenses/`](sharedUI/src/jvmMain/composeResources/files/licenses/)
  ships in the desktop apps only (libraries marked `desktop` or `Windows`, and every file under Desktop runtimes).

## Fonts and icons

| Work | Licence | Licence text |
| --- | --- | --- |
| Literata | SIL Open Font License 1.1 | [`Literata-OFL.txt`](sharedUI/src/commonMain/composeResources/files/licenses/Literata-OFL.txt) |
| Inter | SIL Open Font License 1.1 | [`Inter-LICENSE.txt`](sharedUI/src/commonMain/composeResources/files/licenses/Inter-LICENSE.txt) |
| JetBrains Mono | SIL Open Font License 1.1 | [`JetBrainsMono-OFL.txt`](sharedUI/src/commonMain/composeResources/files/licenses/JetBrainsMono-OFL.txt) |
| Material Symbols | Apache License 2.0 | [`MaterialSymbols-LICENSE.txt`](sharedUI/src/commonMain/composeResources/files/licenses/MaterialSymbols-LICENSE.txt) |

## Apache License 2.0

[Apache-2.0.txt](sharedUI/src/commonMain/composeResources/files/licenses/Apache-2.0.txt) covers these libraries:

| Apps | Libraries |
| --- | --- |
| Android and desktop | Kotlin standard library, kotlinx.coroutines (including the SLF4J integration), kotlinx.serialization, kotlinx-io, kotlinx-datetime |
| Android and desktop | Compose Multiplatform, Material 3, AndroidX (including Lifecycle, Navigation 3, Paging, Room and SQLite), Koin, Stately |
| Android and desktop | Coil, JetBrains Markdown, Fleeksoft IO and Charset |
| Android and desktop | Ktor, OkHttp, Okio, urlencoder, Gson, kaml, snakeyaml-engine-kmp |
| Android and desktop | Tink, JSpecify, JetBrains annotations, Error Prone annotations, JSR 305 annotations |
| Android and desktop | quickjs-kt and EJS |
| Android | Accompanist Drawable Painter, Guava ListenableFuture, AndroidX Activity, WebKit and Graphics Path |
| Desktop | JNA and JNA Platform (used under Apache-2.0), HKDF, Skiko, JetBrains Runtime API, kotlinx-atomicfu, SwiftShader |

The bundled SQLite engine is in the [public domain](https://www.sqlite.org/copyright.html).

## Other library licences

| Library | Licence | Licence text | Apps |
| --- | --- | --- | --- |
| Ksoup | MIT | [`ksoup-LICENSE.txt`](sharedUI/src/commonMain/composeResources/files/licenses/ksoup-LICENSE.txt) | Android, desktop |
| Protocol Buffers (part of Tink on Android) | BSD 3-Clause | [`protobuf-LICENSE.txt`](sharedUI/src/commonMain/composeResources/files/licenses/protobuf-LICENSE.txt) | Android, desktop |
| Bouncy Castle | Bouncy Castle Licence (MIT) | [`BouncyCastle-LICENSE.txt`](sharedUI/src/commonMain/composeResources/files/licenses/BouncyCastle-LICENSE.txt) | Android, desktop |
| SLF4J API | MIT | [`slf4j-LICENSE.txt`](sharedUI/src/commonMain/composeResources/files/licenses/slf4j-LICENSE.txt) | Android, desktop |
| JTokkit | MIT | [`jtokkit-LICENSE.txt`](sharedUI/src/commonMain/composeResources/files/licenses/jtokkit-LICENSE.txt) | Android, desktop |
| QuickJS (part of quickjs-kt) | MIT | [`QuickJS-LICENSE.txt`](sharedUI/src/commonMain/composeResources/files/licenses/QuickJS-LICENSE.txt) | Android, desktop |
| c-vector (part of quickjs-kt) | MIT | [`c-vector-LICENSE.txt`](sharedUI/src/commonMain/composeResources/files/licenses/c-vector-LICENSE.txt) | Android, desktop |
| Public Suffix List (part of OkHttp) | MPL-2.0 | [`PublicSuffixList-MPL-2.0.txt`](sharedUI/src/commonMain/composeResources/files/licenses/PublicSuffixList-MPL-2.0.txt) | Android, desktop |
| java-keyring | BSD 3-Clause | [`java-keyring-LICENSE.txt`](sharedUI/src/jvmMain/composeResources/files/licenses/java-keyring-LICENSE.txt) | desktop |
| jkeychain | BSD 2-Clause | [`jkeychain-LICENSE.txt`](sharedUI/src/jvmMain/composeResources/files/licenses/jkeychain-LICENSE.txt) | desktop |
| secret-service | MIT | [`secret-service-LICENSE.txt`](sharedUI/src/jvmMain/composeResources/files/licenses/secret-service-LICENSE.txt) | desktop |
| dbus-java | MIT | [`dbus-java-LICENSE.txt`](sharedUI/src/jvmMain/composeResources/files/licenses/dbus-java-LICENSE.txt) | desktop |
| winpthreads (part of quickjs-kt on Windows) | MIT and BSD 3-Clause | [`winpthreads-LICENSE.txt`](sharedUI/src/jvmMain/composeResources/files/licenses/winpthreads-LICENSE.txt) | Windows |
| Skia (part of Skiko) | BSD 3-Clause | [`Skia-LICENSE.txt`](sharedUI/src/jvmMain/composeResources/files/licenses/Skia-LICENSE.txt) | desktop |
| libffi (part of JNA) | MIT | [`libffi-LICENSE.txt`](sharedUI/src/jvmMain/composeResources/files/licenses/libffi-LICENSE.txt) | desktop |

## Desktop runtimes

The desktop packages include JetBrains Runtime with JCEF, which embeds the Chromium Embedded Framework (CEF) and
Chromium.

| Component | Licence | Licence text |
| --- | --- | --- |
| JCEF | BSD 3-Clause | [`JCEF-LICENSE.txt`](sharedUI/src/jvmMain/composeResources/files/licenses/JCEF-LICENSE.txt) |
| CEF | BSD 3-Clause | [`CEF-LICENSE.txt`](sharedUI/src/jvmMain/composeResources/files/licenses/CEF-LICENSE.txt) |
| Chromium | BSD 3-Clause | [`Chromium-LICENSE.txt`](sharedUI/src/jvmMain/composeResources/files/licenses/Chromium-LICENSE.txt) |

JetBrains Runtime's OpenJDK licences and their third-party notices ship in the runtime's `legal/` folder:
`Gloriana.app/Contents/runtime/Contents/Home/legal/` on macOS, `lib/runtime/legal/` in the `.deb`,
`usr/lib/runtime/legal/` in the AppImage and `runtime/legal/` in the Windows install.

The notices for the libraries built into Chromium ship in CEF's `resources.pak`, the page Chromium shows at
`chrome://credits`: `Gloriana.app/Contents/runtime/Contents/Frameworks/cef_server.app/Contents/Frameworks/Chromium Embedded Framework.framework/Resources/resources.pak`
on macOS, `lib/runtime/lib/resources.pak` in the `.deb`, `usr/lib/runtime/lib/resources.pak` in the AppImage and
`runtime/bin/resources.pak` in the Windows install.

### FFmpeg

The CEF library in every desktop package statically links FFmpeg, licensed under LGPL-2.1 or later. Its licence text
ships in `resources.pak`, under `ffmpeg` on the `chrome://credits` page.

The CEF library is CEF `150.0.14-g7c1aa68`, built from
[CEF commit `7c1aa68`](https://github.com/chromiumembedded/cef/tree/7c1aa68455db1f1fad159c2b83070ad318212b3d) and
[Chromium `150.0.7871.129`](https://chromium.googlesource.com/chromium/src/+/refs/tags/150.0.7871.129). Its FFmpeg is
[Chromium's FFmpeg at `ad41607`](https://chromium.googlesource.com/chromium/third_party/ffmpeg.git/+/ad41607c61898cf7150e0fb20fe4bbabd44922a3),
the revision that Chromium's [`DEPS`](https://chromium.googlesource.com/chromium/src/+/refs/tags/150.0.7871.129/DEPS)
pins.

**Written offer for FFmpeg.** For at least three years after we last distribute a Gloriana desktop package, we will
give anyone who asks the complete corresponding source code of the FFmpeg it contains, as the GNU Lesser General Public
License 2.1 defines it, and the rest of the CEF library as source code, object code or both, with the data and utility
programs needed to relink the library with a modified FFmpeg, for no more than the cost of making and sending the copy.
To ask, open an issue in [Gloriana's issue tracker](https://github.com/dev-marzahn/gloriana/issues) naming the Gloriana
version and the desktop package.

### AppImage runtime

The Linux AppImage starts through the AppImage Type 2 runtime `20251108`. The table lists the runtime and the
libraries it statically links.

| Component | Licence | Licence text |
| --- | --- | --- |
| AppImage Type 2 runtime | MIT | [`AppImage-type2-runtime-LICENSE.txt`](sharedUI/src/jvmMain/composeResources/files/licenses/AppImage-type2-runtime-LICENSE.txt) |
| musl libc | MIT | [`musl-LICENSE.txt`](sharedUI/src/jvmMain/composeResources/files/licenses/musl-LICENSE.txt) |
| libfuse | LGPL-2.1 | [`libfuse-LGPL-2.1.txt`](sharedUI/src/jvmMain/composeResources/files/licenses/libfuse-LGPL-2.1.txt) |
| squashfuse | BSD 2-Clause | [`squashfuse-LICENSE.txt`](sharedUI/src/jvmMain/composeResources/files/licenses/squashfuse-LICENSE.txt) |
| libzstd | BSD 3-Clause | [`zstd-LICENSE.txt`](sharedUI/src/jvmMain/composeResources/files/licenses/zstd-LICENSE.txt) |
| zlib | zlib | [`zlib-LICENSE.txt`](sharedUI/src/jvmMain/composeResources/files/licenses/zlib-LICENSE.txt) |

The runtime is the unmodified `runtime-x86_64` from the upstream
[`20251108` release](https://github.com/AppImage/type2-runtime/releases/tag/20251108). Its libfuse is
[libfuse `fuse-3.15.0`](https://github.com/libfuse/libfuse/releases/tag/fuse-3.15.0) with the
[`mount.c` patch](https://github.com/AppImage/type2-runtime/blob/20251108/patches/libfuse/mount.c.diff), built by
[`install-dependencies.sh`](https://github.com/AppImage/type2-runtime/blob/20251108/scripts/common/install-dependencies.sh)
from the [runtime's tagged source](https://github.com/AppImage/type2-runtime/tree/20251108).

**Written offer for libfuse.** For at least three years after we last distribute a Gloriana AppImage, we will give
anyone who asks the complete corresponding source code of the libfuse it contains and of the AppImage runtime it is
linked into, as the GNU Lesser General Public License 2.1 defines it, for no more than the cost of making and sending
the copy. To ask, open an issue in
[Gloriana's issue tracker](https://github.com/dev-marzahn/gloriana/issues) naming the Gloriana version.
