# Prompt goldens

Use [PromptGoldenTest](../../sharedLogic/src/jvmTest/kotlin/dev/marzahn/gloriana/logic/generation/PromptGoldenTest.kt)
to compare Gloriana's requests with the expected requests in each [case folder](../../sharedLogic/src/jvmTest/resources/promptGoldens/).

## Capture requests

From the repository root, pass the names of the cases to capture, or no names to capture every case except the
Gloriana-only ones:

```sh
tools/prompt-goldens/capture.sh lorebook-budget
tools/prompt-goldens/capture.sh
```

Playwright drives SillyTavern's UI and answers its model requests with a local stub. The script writes the requests
to the case's `golden.json`.

A case is Gloriana-only when its `case.json` has `summaryEntry` or a step with `snippets`: the script can't capture
these from SillyTavern. It skips the case, even when you name it, and prints a line with the case's name and the
reason. Edit the `golden.json` of a Gloriana-only case by hand.

## Shared capture runner

For prompt and rendering captures, use a POSIX shell and Docker with Compose. Allow network access for image pulls
and the npm install in the Playwright container. Run one capture script at a time: the [runner](../sillytavern-capture/run.sh)
tears down the Compose project and starts fresh SillyTavern and Playwright containers for each item.

Find the image digests in [compose.yaml](../sillytavern-capture/compose.yaml) and the Playwright package version
in [package.json](../sillytavern-capture/package.json). Review the golden diff after each capture.

## A case

Each case folder holds a `case.json`. The cases share [preset.json](../../sharedLogic/src/jvmTest/resources/promptGoldens/preset.json),
Gloriana's shipped Preset with its default top-level Wrapper prompts written out.

| Field | Meaning |
| --- | --- |
| `format` | `openai` or `claude`, the chat completion source |
| `contextTokens`, `replyTokens` | the context size and reply length, when the case needs them |
| `characters` | `name`, `description`, `greeting` and `exampleMessages`; the first Character owns the chats |
| `chats` | how many chats to create, 1 when left out |
| `lorebooks` | `name`, `attach` and `book`, a Lorebook in SillyTavern's file format |
| `steps` | `action` (`send` with `text`, `swipe`, `continue` or `impersonate`) and an optional `chat` index, default 0 |
| `summaryEntry` | Gloriana-only: the text of a Summary entry the test adds to the Preset before the chat history |
| `snippets` in a step | Gloriana-only: the Snippets the test saves to the step's chat before the action |

Set `attach` to `global`, `persona`, `character:<name>` or `chat:<index>`. A Character's first Lorebook is its
primary one; the rest are additional ones.

Each entry in `snippets` has a `text`, a `layer` (default 0) and an optional `stale` (default false):

- A Layer 0 Snippet needs `firstPosition` and `lastPosition`, the first and last message it covers. Position 0 is
  the chat's first message.
- A Snippet in a deeper Layer takes `sources`, the indexes of the Snippets it summarizes. The index counts from 0
  over all the Snippets the case has saved so far, earlier steps included.

Each step sends one request. For `openai`, the capture keeps the request's `messages`. For `claude`, it keeps
`system` and the messages, joining each message's text blocks with a blank line.
