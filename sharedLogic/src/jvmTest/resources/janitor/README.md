# JanitorAI test fixtures

[JanitorClientTest](../../kotlin/dev/marzahn/gloriana/logic/janitor/JanitorClientTest.kt) compares Gloriana's
Character Card JSON with userscript exports in Character Card v2 format. Match each expected export here to its
input in the [stub host resources](../../../../../stubHost/src/main/resources/janitor/):

| Expected export | API response |
| --- | --- |
| `userscript_export_public_custom_tags.json` | `card_public_custom_tags.json` |
| `userscript_export_public_with_definition.json` | `card_public_with_definition.json` |

For the attached Lorebook test, pair `script_lorebook_private_code.json` here with `script_lorebook_public.json`
from the stub host. Check that the imported Character has just the public book.

Both cards share an ID. The [JanitorAI stub](../../../../../stubHost/README.md#janitorai-stub) serves
`card_public_custom_tags.json` for that ID. `JanitorClientTest` uses `LocalHttpStubServer` to serve
`card_public_with_definition.json` instead.
