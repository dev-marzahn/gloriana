# Gloriana

Roleplay with AI models using your own API keys. Pick a [Character and a Persona](GLOSSARY.md#language)
and play out an ongoing story. You don't need a Gloriana account.

Gloriana runs on Android 8 and later, and on Windows, macOS and Linux.

<p>
  <img src="docs/screenshots/chats.png" alt="The chat list" width="24%">
  <img src="docs/screenshots/chat.png" alt="A chat" width="24%">
  <img src="docs/screenshots/characters.png" alt="The Character library" width="24%">
  <img src="docs/screenshots/character.png" alt="A Character's page" width="24%">
</p>

## Features

- **Connections.** Choose a host that supports Anthropic Messages, OpenAI Chat Completions or OpenAI Responses.
  Set the model and sampler settings for each Connection.
- **Library.** Organise Characters, Personas, Lorebooks and Presets with tags and folders. In Settings, choose
  **Import from SillyTavern** or **Import a Tavo backup**.
- **Files.** Import Character Cards (v1 to v3) from PNG, JSON or CHARX files. Export a Character as PNG or JSON.
  You can also import and export Lorebooks, Presets and JSONL chats.
- **Long stories.** Review the [Summary](GLOSSARY.md#memory) and edit individual Snippets.
- **Chat tools.** Swipe between replies, fork a chat, edit or hide messages, and run regex scripts.
  Use **Continue** to extend a reply or **Write for me** to draft your turn. Open **Context logs** to see
  what went into recent requests.

## Install

Download from [GitHub Releases](https://github.com/dev-marzahn/gloriana/releases/latest).

### Android

There is one APK per processor type:

| File | For |
| --- | --- |
| `…-arm64-v8a.apk` | Almost every phone and tablet from the last several years. Start here. |
| `…-armeabi-v7a.apk` | Older 32-bit phones. |
| `…-x86_64.apk` | Emulators and some Chromebooks. |

Open the APK. If Android asks, allow your browser or file manager to install apps from this source.

### Desktop

| File | For |
| --- | --- |
| `…-macos-arm64.dmg` | Macs with Apple silicon (M1 and later) |
| `…-macos-x64.dmg` | Intel Macs |
| `…-windows-x64.msi` | Windows |
| `…-linux-x64.AppImage`, `…-linux-x64.deb` | Linux |

The desktop installers are unsigned. [Check your download](#check-a-download) before opening it.

- **macOS:** If macOS blocks Gloriana because it can't verify the developer, go to System Settings →
  Privacy & Security and choose **Open Anyway**.
- **Windows:** If SmartScreen shows “Windows protected your PC”, choose **More info**, then **Run anyway**.

### Check a download

Save `SHA256SUMS` from the same release alongside your download. In that folder, run:

- Linux: `sha256sum --ignore-missing -c SHA256SUMS`
- macOS: `shasum -a 256 --ignore-missing -c SHA256SUMS`
- Windows (PowerShell): `Get-FileHash .\gloriana-*-windows-x64.msi -Algorithm SHA256`

On Linux and macOS, look for `OK` next to your filename. On Windows, compare the hash with the line for
that filename in `SHA256SUMS`, ignoring letter case.

For a stable release after 100.2.0, you can also check that this project's release workflow published the file. Install
the [GitHub CLI](https://cli.github.com), log in with `gh auth login`, and run this with your filename for `<file>`:

```sh
gh attestation verify <file> --repo dev-marzahn/gloriana --signer-repo dev-marzahn/conventions
```

The command fails for 100.2.0, earlier releases and the canary and nightly prereleases: their files have no attestation.

## Privacy

- **Chats.** Gloriana stores your library and chats on your device. Requests go to the Connections you set up
  and can include messages, summaries and details from your library.
- **Keys.** Gloriana encrypts API keys on your device and sends each key to its Connection's host.
  On devices without a keychain, you set a [Passphrase](GLOSSARY.md#connections).
- **Images.** You see placeholders for remote images in cards, greetings and messages until you turn on
  **Load images** in Settings. Gloriana then contacts the image hosts over HTTPS at public addresses.
- **Backups.** Gloriana excludes its data from Android cloud backups and device-to-device transfers.

## Building and contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) to build from source, run the checks and find your way around the code.

## License

Gloriana is free software under the [GNU General Public License](LICENSE), version 3 or (at your option) any
later version. See [third-party notices](THIRD_PARTY_NOTICES.md) for bundled libraries, fonts and icons.
