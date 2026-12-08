# Rendering fixtures

Gloriana's Advanced Rendering and regex scripts follow SillyTavern. The rendering fixtures in
`sharedLogic/src/jvmSharedMain/resources/renderingFixtures/` pair each fixture Character Card and regex script with
SillyTavern's captured output at the pinned release. This folder holds the script that captures those outputs via the
shared runner in `tools/sillytavern-capture`.

## Run it

```sh
tools/rendering-fixtures/capture.sh                   # every fixture
tools/rendering-fixtures/capture.sh native-html-css   # named fixtures only
```

It needs Docker and nothing else on the host. Each fixture starts a fresh SillyTavern container and a Playwright
container, imports the fixture's Character Card through SillyTavern's `/api/characters/import` endpoint, installs
`ST-Prompt-Template` for EJS fixtures, captures the rendered message HTML, visible text, EJS error (when broken) and
regex outputs, and writes `sharedLogic/src/jvmSharedMain/resources/renderingFixtures/<fixture>/golden.json`. Running it
again against the same release rewrites every golden with no diff.

## The pinned releases

| Component | Version | Digest / Commit |
| --- | --- | --- |
| `ghcr.io/sillytavern/sillytavern` | 1.19.1 | `sha256:660d1a23c70517fa6d5b9b76f4456ee11f002cd911007d838569e4a771a096bc` |
| `mcr.microsoft.com/playwright` | v1.55.0-noble | `sha256:b27e719ecbfef153e13fd24e8341736733bf2658b229677eb21ff57ff5d7fb29` |
| `zonde306/ST-Prompt-Template` | 1.16 | `191ba3bbe0cf47771c3fd2632a9e45730ef92121` |

The Playwright container installs `playwright@1.55.0` from the npm registry via `tools/sillytavern-capture`. Moving to a
new SillyTavern release means changing its digest in `tools/sillytavern-capture/compose.yaml` and this table, then
running the script and reviewing the golden diff.
