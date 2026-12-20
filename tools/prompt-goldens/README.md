# Prompt goldens

Use [PromptGoldenTest](../../sharedLogic/src/jvmTest/kotlin/dev/marzahn/gloriana/logic/generation/PromptGoldenTest.kt)
to compare Gloriana's requests with the expected requests in each [case folder](../../sharedLogic/src/jvmTest/resources/promptGoldens/).

## Capture requests

From the repository root, pass the names of the cases to capture. Playwright drives SillyTavern's UI and answers
its model requests with a local stub. Each capture overwrites the case's `golden.json`.

```sh
tools/prompt-goldens/capture.sh lorebook-budget
```

**Keep the Summary goldens out of a refresh.** The Gloriana test reads `summaryEntry` and each step's `snippets`.
The SillyTavern capture ignores both. With no arguments the runner selects every case, including those with
Gloriana-specific expectations:

```sh
tools/prompt-goldens/capture.sh
```

## Shared capture runner

For prompt and rendering captures, use a POSIX shell and Docker with Compose. Allow network access for image pulls
and the npm install in the Playwright container. Run one capture script at a time: the [runner](../sillytavern-capture/run.sh)
tears down the Compose project and starts fresh SillyTavern and Playwright containers for each item.

Find the image digests in [compose.yaml](../sillytavern-capture/compose.yaml) and the Playwright package version
in [package.json](../sillytavern-capture/package.json). Review the golden diff after each capture.

## A case

Each case folder holds a `case.json`. The cases share [preset.json](../../sharedLogic/src/jvmTest/resources/promptGoldens/preset.json),
Gloriana's shipped preset with its default Wrapper prompts written out.

| Field | Meaning |
| --- | --- |
| `format` | `openai` or `claude`, the chat completion source |
| `contextTokens`, `replyTokens` | the context size and reply length, when the case needs them |
| `characters` | `name`, `description`, `greeting` and `exampleMessages`; the first Character owns the chats |
| `chats` | how many chats to create, 1 when left out |
| `lorebooks` | `name`, `attach` and `book`, a Lorebook in SillyTavern's file format |
| `steps` | `action` (`send` with `text`, `swipe`, `continue` or `impersonate`) and an optional `chat` index, default 0 |

Set `attach` to `global`, `persona`, `character:<name>` or `chat:<index>`. A Character's first Lorebook is its
primary one; the rest are additional ones.

Each step sends one request. For `openai`, the capture keeps the request's `messages`. For `claude`, it keeps
`system` and the messages, joining each message's text blocks with a blank line.
