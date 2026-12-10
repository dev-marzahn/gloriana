# Prompt goldens

Gloriana's prompt assembly follows SillyTavern. The prompt golden tests in `sharedLogic/src/jvmTest` compare
Gloriana's requests with requests that SillyTavern itself sent for the same setup. This folder holds the script that
captures those requests.

## Run it

```sh
tools/prompt-goldens/capture.sh                  # every case
tools/prompt-goldens/capture.sh lorebook-budget  # named cases only
```

It needs Docker and nothing else on the host. Each case starts a fresh SillyTavern container and a Playwright
container, drives SillyTavern's own UI code to build the case, and writes the requests it sends to
`sharedLogic/src/jvmTest/resources/promptGoldens/<case>/golden.json`. The Playwright container answers those requests
as a stub host, so nothing leaves the machine. Running it again against the same release rewrites every golden with no
diff.

## The pinned release

| Image | Version | Digest |
| --- | --- | --- |
| `ghcr.io/sillytavern/sillytavern` | 1.19.1 | `sha256:660d1a23c70517fa6d5b9b76f4456ee11f002cd911007d838569e4a771a096bc` |
| `mcr.microsoft.com/playwright` | v1.55.0-noble | `sha256:b27e719ecbfef153e13fd24e8341736733bf2658b229677eb21ff57ff5d7fb29` |

The Playwright container installs `playwright@1.55.0` from the npm registry via `tools/sillytavern-capture`. Moving to a
new SillyTavern release means changing its digest in `tools/sillytavern-capture/compose.yaml` and this table, then
running the script and reviewing the golden diff.

## A case

Each case folder holds a `case.json`. All cases share `promptGoldens/preset.json`, Gloriana's shipped preset with
the prompts SillyTavern keeps outside a preset written out at Gloriana's defaults.

| Field | Meaning |
| --- | --- |
| `format` | `openai` or `claude`, the chat completion source |
| `contextTokens`, `replyTokens` | the context size and the reply length, when the case needs them |
| `characters` | `name`, `description`, `greeting`; the first one is the chat's Character |
| `chats` | how many chats the first Character has, 1 when left out |
| `lorebooks` | `name`, `attach` and `book`, a Lorebook in SillyTavern's file format |
| `steps` | `send` with `text`, `swipe`, `continue` or `impersonate`, each with an optional `chat` index |

`attach` is `global`, `persona`, `character:<name>` or `chat:<index>`. A Character's first Lorebook is its primary
one; the rest are its additional ones.

Every step sends one request. The golden holds one entry per step: the request's `messages` for `openai`, and for
`claude` its `system` text and messages with their text blocks joined by a blank line.
