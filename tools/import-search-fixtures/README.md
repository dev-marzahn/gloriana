# Import and search fixtures

Deterministic, synthetic fixtures for import and search tests and manual verification.
All text is generated; no real chat content or personal data is included.

## Committed root

`sharedLogic/src/jvmTest/resources/importSearchFixtures/` holds the committed fixtures and manifests:

- `sillytavern-data/`: a SillyTavern 1.19.1 data directory with `characters/`, `worlds/`, `OpenAI Settings/`,
  `User Avatars/`, `chats/`, `group chats/`, `groups/`, `themes/`, `settings.json`, `secrets.json`, and `manifest.json`.
- `tavo-exports/`: per-item exports (Character Card PNG, Lorebook JSON, Preset JSON, Regex JSON, and a synthetic
  Tavo theme JSON `other-theme.json` carrying `tavoThemeVersion`, `themeName` and `accentHex` to exercise skipping
  non-library per-item exports alongside SillyTavern's `main_text_color`/`blur_tint_color` theme JSONs) with
  `manifest.json`.
- `search-corpus/manifest.json`: declarative specification of 1,010 Character Cards (including CJK names and embedded
  Lorebooks), 30 Personas, 30 Lorebooks, 208 Chats (with and without Summaries), nested Folders, Tags, favourites, and
  expected query results.
- `bulk-500/manifest.json`: specification of the 500-card bulk import zip.

## Generating the full bundle on disk

```sh
node tools/import-search-fixtures/generate.mjs --out /tmp/gloriana-fixtures
```

This writes the SillyTavern data directory, Tavo exports, `search-corpus/characters.zip`,
`search-corpus/sillytavern-data/`, `search-corpus/chats.json`, `search-corpus/manifest.json`, and
`bulk-500/bulk-500-characters.zip`.

To regenerate the committed SillyTavern and Tavo fixture files under `sharedLogic/src/jvmTest/resources/importSearchFixtures/` (`search-corpus/manifest.json` and `bulk-500/manifest.json` are the committed sources the script reads):

```sh
node tools/import-search-fixtures/generate.mjs --update-committed
```
