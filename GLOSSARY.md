# Gloriana

[Gloriana](README.md) terms for the library, chats and model requests.

## Language

**Character**:
An AI-played identity with a description, personality and greeting that the user chats with.
_Avoid_: Bot, card

**Character Card**:
The file format a Character is imported from or exported to.
_Avoid_: Card (alone), bot file

**Persona**:
The identity the user plays as in a chat.
_Avoid_: User profile, user character

**Persona Label**:
A name for a Persona that only the user sees, never sent to the model.
_Avoid_: Display name, nickname

**Persona Note**:
A description of a Persona that only the user sees, to tell Personas apart.
_Avoid_: Helper description

**Lorebook**:
A collection of entries that can add details to the prompt, for example when a keyword appears in the chat.
_Avoid_: World Info, world book

## Memory

**Verbatim Window**:
The recent part of a chat that the Summary doesn't cover. The prompt draws on individual messages here.
_Avoid_: History limit, context window

**Snippet**:
A summary of a batch of messages or of a set of older Snippets.
_Avoid_: Summary (for one piece), memory entry

**Layer**:
The depth of a Snippet: Layer 0 summarises messages, each deeper Layer summarises Snippets of the Layer above.
_Avoid_: Level, tier

**Summary**:
A block of Snippets from across Layers that covers older chat history. The model sees it only if the Preset
includes it in the prompt.
_Avoid_: Memory, long-term memory

**Stale Snippet**:
A Snippet whose source messages or Snippets changed, or whose messages the user recalled.

## Chats

**Swipe**:
An alternative message at the same point in a chat, sibling to the one shown.
_Avoid_: Alternate, reroll

**Fork**:
A new, independent chat that starts as a copy of an existing chat up to a chosen message.
_Avoid_: Branch, copy, clone

**Hidden Message**:
A message the user keeps in the chat but excludes from prompt history and from the input to new Snippets.
_Avoid_: Ghosted message, excluded message

## Prompts

**Preset**:
An ordered set of prompt entries that decides how a prompt is assembled.
_Avoid_: Prompt template, jailbreak

**Group**:
A named header among a Preset's entries that organises the list only: it sends nothing, and an entry belongs to
the nearest Group above it, if any.
_Avoid_: Folder, section, group header

**Wrapper prompt**:
A Preset's text that wraps one piece of the prompt, such as the Persona's description or the scenario, or stands
in for a step like Impersonate or Continue.
_Avoid_: Utility prompt, format string

## Connections

**Connection**:
A saved way to reach a model: its API format, base URL, model, sampler settings and optional key.
_Avoid_: API, provider, endpoint

**Connection template**:
A starting point for a new Connection that fills in its API format and base URL for a known host.
_Avoid_: Template (alone, which means a macro or EJS template), provider preset

**Passphrase**:
The words the user sets to protect the stored keys where the device has no keychain, asked for at each launch.
_Avoid_: Password, master password

**Start over**:
The recovery option when the keychain can't unlock saved secrets. It erases Connection keys and header values
and signs the user out of JanitorAI.
_Avoid_: Reset (for Passphrase recovery), wipe

## Library organisation

**Tag**:
One of the labels a user can give a Character, Persona, Lorebook or Preset to filter the library.

**Folder**:
A container for one kind of library item. Folders can nest, and an item can belong to at most one Folder.
_Avoid_: Category, Group
