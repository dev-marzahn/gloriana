# The stub host

Use dummy keys and synthetic messages. Anyone who can reach the host can read request headers and bodies at
[`/record`](#the-record).

## Running it

From the repository root, choose one command: start on a free port, start on port 8787 with short pauses and a
named record file, or print the options and defaults.

```sh
./gradlew :stubHost:run
./gradlew :stubHost:run --args="--port 8787 --record /tmp/record.jsonl --delay-ms 50 --slow-ms 10"
./gradlew :stubHost:run --args="--help"
```

Look for the listening address and record path in the startup output. The host binds to `127.0.0.1`.
From the Android emulator, use `10.0.2.2` in place of `127.0.0.1`.

## Base URLs and modes

For a normal reply on port 8787, set the Connection's base URL to `http://127.0.0.1:8787/normal/v1`.
The client appends the format's path and sends a POST:

| Format | Path | Key |
| --- | --- | --- |
| Anthropic Messages | `{base}/messages` | `x-api-key` |
| OpenAI Chat Completions | `{base}/chat/completions` | `Authorization: Bearer` |
| OpenAI Responses | `{base}/responses` | `Authorization: Bearer` |

Change the segment before `v1` to pick a mode. Add a label before the mode to distinguish Connections in the
record, for example `/chat/normal/v1` and `/summary/normal/v1`. Avoid the [JanitorAI routes](#janitorai-stub).

| Mode | Answers |
| --- | --- |
| `normal` | a short reply |
| `reasoning` | a reply with a reasoning block: Anthropic thinking (signed), Chat Completions `reasoning_content`, a Responses reasoning summary |
| `status` | a reply holding `<details><summary>Status</summary>…</details>` |
| `refusal` | the format's own refusal: Anthropic `stop_reason: "refusal"`, a Chat Completions `refusal` message, a Responses `refusal` content part |
| `delay`, `delay-<ms>` | the normal reply after a pause before anything is sent: `--delay-ms`, or the length in the name (`delay-2000`) |
| `slow`, `slow-<ms>` | the normal reply, streamed with a pause between events: `--slow-ms`, or the length in the name |
| `401`, `403`, `429`, `500` | that status with the format's own error body; `429` also sends `Retry-After: 1` |
| `key-echo`, `key-echo-429` | 401 (or 429) with an error body that repeats the request's key, or says none was sent, and its [custom header values](#key-echo) |
| `length` | a short reply stopped at the token limit: Anthropic `max_tokens`, Chat Completions `length`, Responses `incomplete` with `max_output_tokens` |
| `cut-off` | streamed: the normal reply's text, then the stream closes without its closing events; whole: the normal reply |
| `stall` | the normal reply, streamed with a `--delay-ms` pause halfway through its events |
| `linger` | the normal streamed reply with a `--delay-ms` pause after the last event |
| `bad-type` | the normal reply under a malformed `Content-Type` |
| `redirect` | 307 to the same path in `normal` mode |
| `stream-error` | streamed: the normal reply's text, then the format's error in the stream (Anthropic `error`, a Chat Completions `error` chunk with no `[DONE]`, Responses `response.failed`); whole: `500` |
| `empty-list` | the normal reply; its model list is empty |
| `no-list` | the normal reply; its model list answers 404 in the format's error shape |

Send a JSON object with a `model` string. Set `stream` to `true` for a stream, or omit it for a whole reply
(`false` and `null` work too). For a usage chunk in a normal Chat Completions stream, set
`stream_options.include_usage` to `true`.

A missing `model` or invalid `stream` value gives a 400. An unknown mode or wrong method on a generation path
gives a 404. Both errors use the requested format.

### Key echo

Besides the key, the key echo modes repeat the value of every header except the ones an HTTP client sets itself:
`Accept`, `Accept-Charset`, `Accept-Encoding`, `Connection`, `Content-Length`, `Content-Type`, `Host`,
`Transfer-Encoding` and `User-Agent`. An answer in the Anthropic format leaves out `anthropic-version` too. To
check that a custom header's value is masked, send it under any other name.

## The model list

Use `GET {base}/models` to list `stub-model-large` and `stub-model-small`. Include the `anthropic-version`
header for an Anthropic model page or omit it for an OpenAI list. A request with a bearer token and no `x-api-key`
gets the OpenAI list even with that header.

The list follows the failure, key echo, delay and redirect modes above. `stream-error` gives a 500. Apart from
`empty-list` and `no-list`, the remaining modes return the normal list.

## JanitorAI stub

In a debuggable build, set `janitor.api.baseUrl` and `janitor.avatar.baseUrl` in `debug/hooks.properties` under
the library directory. Use `http://127.0.0.1:8787/janitor/normal` and change the last segment to select a mode:

| Mode | Answers |
| --- | --- |
| `normal` | Popular page 1, Following pages 1 and 2, card and script details, chat probes, PNG avatars and sign-in pages |
| `following-empty` | As above, with an empty Following list |
| `500` | HTTP 500 JSON error on all routes under this prefix |
| `html-check` | HTTP 403 HTML check page on all routes under this prefix |
| `401` | HTTP 401 JSON error on all routes under this prefix |

On `/hampter/characters`, send `Authorization: Bearer dummy` for `following=true`, `page` above 1 or a `search`
parameter. Pages beyond the [fixtures](src/main/resources/janitor/) have no results. Chat probes under
`/hampter/chats` and `/generateAlpha` need a bearer token too.

For the sign-in WebView, use the origin without a prefix so the login path is `/login`. The host serves `/login`,
`/home`, `/generateAlpha`, `/hampter/...` and `/bot-avatars/...` at the root in `normal` mode.

## The record

Each request except `/record` adds a JSON line to the file. `GET /record` serves the same lines as
`application/x-ndjson`. With the host running on port 8787, send a marker and find it in the record:

```sh
curl -s -H 'x-api-key: MARKER-1' -d '{"model":"stub-model-small"}' http://127.0.0.1:8787/summary/normal/v1/messages
curl -s http://127.0.0.1:8787/record | grep MARKER-
```

Look for `receivedAt`, `method`, `path`, `query` (the text after `?` or an empty string), `headers` (lowercase
names with lists of values) and `body` (parsed JSON, raw text for non-JSON, or `null` for an empty body).

A record file named with `--record` is appended to, never cleared, so it also holds earlier runs' requests. Use a new
file, or the default temporary one, for a search that must see only this run.

## In a test

Call the suspending [startStubHost](src/main/kotlin/dev/marzahn/gloriana/stubhost/RunningStubHost.kt) with a
record file path to start the host on a free port in the test JVM. Use the returned host's `baseUrl` or
`janitorBaseUrl` with a mode name, read the record with `recorded` and stop the host with `close`.

To check the modes, JanitorAI routes, records, model lists and launch options from the repository root:

```sh
./gradlew :stubHost:test --tests '*EveryModeTest' --tests '*JanitorStubTest' --tests '*RequestRecordTest' --tests '*ModelListTest' --tests '*LaunchOptionsTest'
```
