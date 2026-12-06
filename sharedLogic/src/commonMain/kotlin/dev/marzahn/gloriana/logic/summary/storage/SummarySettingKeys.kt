package dev.marzahn.gloriana.logic.summary.storage

import dev.marzahn.gloriana.logic.settings.LibrarySetting
import kotlinx.serialization.builtins.serializer
import kotlin.uuid.Uuid

internal val SummaryVerbatimMessagesSetting = LibrarySetting("summaryVerbatimMessages", Int.serializer())
internal val SummaryVerbatimTokensSetting = LibrarySetting("summaryVerbatimTokens", Int.serializer())
internal val SummarySnippetMessagesSetting = LibrarySetting("summarySnippetMessages", Int.serializer())
internal val SummaryLayerSizeSetting = LibrarySetting("summaryLayerSize", Int.serializer())
internal val SummaryPromotedSetting = LibrarySetting("summaryPromoted", Int.serializer())
internal val SummaryLayersSetting = LibrarySetting("summaryLayers", Int.serializer())
internal val SummaryPromptSetting = LibrarySetting("summaryPrompt", String.serializer())
internal val SummaryConnectionSetting = LibrarySetting("summaryConnection", Uuid.serializer())
