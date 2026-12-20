# Import and search fixtures

From the repository root, generate a bundle of synthetic data for import and search tests.
**Choose a disposable output directory.** The generator deletes it and everything in it before writing the bundle.

```sh
node tools/import-search-fixtures/generate.mjs --out /tmp/gloriana-fixtures
```

The generator copies two directories from [the test resources](../../sharedLogic/src/jvmTest/resources/importSearchFixtures/):

- `sillytavern-data/`: a SillyTavern data directory with Characters, chats, groups, Lorebooks, Presets, avatars,
  themes, settings and dummy secrets.
- `tavo-exports/`: a Character Card PNG, Lorebook, Preset and regex JSON files, plus `other-theme.json` to test
  skipping a theme during import.

It copies the manifests below and builds the remaining files from them:

| Input | Output beside the manifest |
| --- | --- |
| `search-corpus/manifest.json` | `characters.zip`, `sillytavern-data/`, `chats.json` |
| `bulk-500/manifest.json` | `bulk-500-characters.zip` |

Use `expectedQueries` in the search manifest to check your results.

To rebuild the **checked-in** `sillytavern-data/` and `tavo-exports/` directories from the generator sources,
run the command below. It deletes and recreates both directories and leaves the search and bulk manifests alone.

```sh
node tools/import-search-fixtures/generate.mjs --update-committed
```
