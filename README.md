# Gloriana

Local-first roleplay chats with AI models, using your own keys. Pick a Character and a Persona and play out an
ongoing story, with no account. Your library and chats stay on your device.

Gloriana runs on Android 8 and later, and on Windows, macOS and Linux.

<p>
  <img src="docs/screenshots/chats.png" alt="The chat list" width="24%">
  <img src="docs/screenshots/chat.png" alt="A chat" width="24%">
  <img src="docs/screenshots/characters.png" alt="The Character library" width="24%">
  <img src="docs/screenshots/character.png" alt="A Character's page" width="24%">
</p>

## Features

- **Your own Connections.** Reach OpenAI-compatible, Anthropic and Google Gemini hosts, each Connection with its own
  key, model and sampler settings.
- **Characters, Personas, Lorebooks and Presets.** Build a library, tag it, and import or export it in SillyTavern
  formats: Character Cards v1 to v3 as PNG, JSON or CHARX, Lorebooks, Presets, and chats as JSONL. A Tavo backup
  comes over from Settings.
- **Long stories.** The latest messages stay in the Verbatim Window, while a layered Summary condenses older ones
  into Snippets.
- **Chat tools.** Swipes, Fork, Hidden Messages, editing, Continue, Impersonate, regex scripts, and a context log
  of every prompt sent.

## Install

Download from [GitHub Releases](https://github.com/dev-marzahn/gloriana/releases/latest).

### Android

There is one APK per processor type:

| File | For |
| --- | --- |
| `…-arm64-v8a.apk` | Almost every phone and tablet from the last several years. Start here. |
| `…-armeabi-v7a.apk` | Older 32-bit phones. |
| `…-x86_64.apk` | Emulators and some Chromebooks. |

If the arm64 APK won't install, the phone wants the 32-bit one. Your browser or file manager asks you to allow
installing apps from it the first time.

### Desktop

| File | For |
| --- | --- |
| `…-macos-arm64.dmg` | Macs with Apple silicon (M1 and later) |
| `…-macos-x64.dmg` | Intel Macs |
| `…-windows-x64.msi` | Windows |
| `…-linux-x64.AppImage`, `…-linux-x64.deb` | Linux |

The desktop installers are not signed, so the system warns before the first launch:

- **macOS** says it can't check the app for malicious software and won't open it. Try to open Gloriana once, then
  go to System Settings → Privacy & Security and choose **Open Anyway**.
- **Windows** SmartScreen shows "Windows protected your PC". Choose **More info**, then **Run anyway**.

Checking the download (below) is how you know the file is the one published here.

### Check a download

Each release has a `SHA256SUMS` file. Put it in the same folder as your download and run:

- Linux: `sha256sum --ignore-missing -c SHA256SUMS`
- macOS: `shasum -a 256 --ignore-missing -c SHA256SUMS`
- Windows (PowerShell): `Get-FileHash .\gloriana-<version>-windows-x64.msi`, and compare the hash with the file's
  line in `SHA256SUMS`.

Your file should read `OK`, or its hash should match.

## Privacy

- **Chats** are sent only to the Connections you set up. There is no Gloriana server and no account.
- **Keys** are encrypted on your device and sent only to the host they belong to. Where the device has no keychain,
  a Passphrase protects them. No key or message text is ever written to a log.
- **Images** in cards, greetings and messages load from their hosts, and only from secure public addresses, after
  you turn on **Load images** in Settings. Until then each one is a placeholder.
- **Backups:** Android's cloud backup and device-to-device transfer leave Gloriana's data out. Your library and
  chats leave the device in a backup only when you export them.

## Building and contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) to build from source, run the checks and find your way around the code.

## License

Gloriana is free software under the GNU General Public License, version 3 or (at your option) any later version. See [LICENSE](LICENSE).
