# Third-party notices

The filenames below refer to the [licence texts bundled with Gloriana](sharedUI/src/commonMain/composeResources/files/licenses/).

## Fonts and icons

| Work | Licence | Licence text |
| --- | --- | --- |
| Literata | SIL Open Font License 1.1 | `Literata-OFL.txt` |
| Inter | SIL Open Font License 1.1 | `Inter-LICENSE.txt` |
| JetBrains Mono | SIL Open Font License 1.1 | `JetBrainsMono-OFL.txt` |
| Material Symbols | Apache License 2.0 | `MaterialSymbols-LICENSE.txt` |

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
| Android | Accompanist Drawable Painter, Guava ListenableFuture, AndroidX Activity and WebKit |
| Desktop | JNA and JNA Platform, HKDF, Skiko, JetBrains Runtime API, kotlinx-atomicfu |

The bundled SQLite engine is in the [public domain](https://www.sqlite.org/copyright.html).

## Desktop runtimes

The desktop packages include JetBrains Runtime with JCEF. The Linux AppImage also includes the AppImage Type 2 runtime.
Its [licence file](https://github.com/AppImage/type2-runtime/blob/20251108/LICENSE) gives the MIT terms for the runtime
and lists separate terms for the libraries linked into it.

## Other library licences

| Library | Licence | Licence text | Apps |
| --- | --- | --- | --- |
| Protocol Buffers (part of Tink on Android) | BSD 3-Clause | `protobuf-LICENSE.txt` | Android, desktop |
| Bouncy Castle | Bouncy Castle Licence (MIT) | `BouncyCastle-LICENSE.txt` | Android, desktop |
| java-keyring | BSD 3-Clause | `java-keyring-LICENSE.txt` | desktop |
| jkeychain | BSD 2-Clause | `jkeychain-LICENSE.txt` | desktop |
| secret-service | MIT | `secret-service-LICENSE.txt` | desktop |
| dbus-java | MIT | `dbus-java-LICENSE.txt` | desktop |
| SLF4J API | MIT | `slf4j-LICENSE.txt` | Android, desktop |
| JTokkit | MIT | `jtokkit-LICENSE.txt` | Android, desktop |
| QuickJS (part of quickjs-kt) | MIT | `QuickJS-LICENSE.txt` | Android, desktop |
| c-vector (part of quickjs-kt) | MIT | `c-vector-LICENSE.txt` | Android, desktop |
| winpthreads (part of quickjs-kt on Windows) | MIT and BSD 3-Clause | `winpthreads-LICENSE.txt` | Windows |
| Ksoup | MIT | [Upstream licence](https://github.com/fleeksoft/ksoup/blob/0.2.6/LICENSE) | Android, desktop |

### Ksoup

Copyright (c) 2009-2025 Jonathan Hedley <https://jsoup.org/>

Ksoup port Copyright (c) 2023–2025 FLEEK SOFT

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notices and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED “AS IS”, WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO
THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT,
TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
