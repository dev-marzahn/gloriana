# Rendering fixtures

Use the [shared capture runner](../prompt-goldens/README.md#shared-capture-runner) to record how SillyTavern
renders a Character's greeting. From the repository root, pass [fixture folder](../../sharedLogic/src/jvmSharedMain/resources/renderingFixtures/)
names to select fixtures, or omit the names to capture them all:

```sh
tools/rendering-fixtures/capture.sh native-html-css
tools/rendering-fixtures/capture.sh
```

For each fixture, the [capture script](capture.mjs) imports the Character Card from `fixture.json` through
`/api/characters/import` and runs the fixture's regex scripts on the greeting. For greetings containing `<%`,
SillyTavern also needs network access to install ST-Prompt-Template from GitHub. See the capture script for the
extension tag and the SHA-256 digest it checks against the downloaded bundle.

Each run overwrites `golden.json` beside the input. Compare the greeting HTML and visible text, regex results
and any EJS error with the output you expect.
