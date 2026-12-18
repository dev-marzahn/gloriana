package dev.marzahn.gloriana.logic.writing.storage

import dev.marzahn.gloriana.logic.settings.LibrarySetting
import kotlinx.serialization.builtins.serializer
import kotlin.uuid.Uuid

internal val WritingPromptSetting = LibrarySetting("writingPrompt", String.serializer())
internal val WritingConnectionSetting = LibrarySetting("writingConnection", Uuid.serializer())
