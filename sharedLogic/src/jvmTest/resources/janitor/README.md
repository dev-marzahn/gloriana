# JanitorAI test fixtures

## Userscript export fixtures

Produced with the MIT-licensed SleazyFork userscript `537206-janitorai-saucepan-character-card-scraper` v1.1.3 (`buildCardJson`, CCv2 `spec_version: "2.0"`):

- `userscript_export_public_custom_tags.json`: output of v1.1.3 `buildCardJson` on the live signed-out `GET /hampter/characters/77c2b246-7751-4fc0-a990-e86d43ed11ca` capture (`card_public_custom_tags.json`, recorded 2026-12-13, card "Giovanni Moretti || Single father ").
- `userscript_export_public_with_definition.json`: output of v1.1.3 `buildCardJson` on `card_public_with_definition.json` (synthetic signed-in variant of card `77c2b246-7751-4fc0-a990-e86d43ed11ca` with populated definition fields and attribution footers, since signed-out requests redact definition fields).

## Recorded and synthetic API fixtures

- Shared fixtures served by `stubHost` and loaded from its test classpath dependency live in `stubHost/src/main/resources/janitor/`: `list_popular_page1.json`, `list_following_page1.json`, `list_following_page2.json`, `list_following_empty.json`, `card_public_sfw.json`, `card_public_custom_tags.json`, `card_hidden_def.json`, `card_public_with_definition.json`, `card_public_with_lorebook.json`, `script_lorebook_public.json`.
- Test-only fixture kept here: `script_lorebook_private_code.json`.
