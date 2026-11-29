package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_hub
import dev.marzahn.gloriana.ui.resources.ic_person
import dev.marzahn.gloriana.ui.resources.ic_view_list
import dev.marzahn.gloriana.ui.resources.picker_all_connections
import dev.marzahn.gloriana.ui.resources.picker_all_personas
import dev.marzahn.gloriana.ui.resources.picker_all_presets
import dev.marzahn.gloriana.ui.resources.picker_connection
import dev.marzahn.gloriana.ui.resources.picker_no_connections_match
import dev.marzahn.gloriana.ui.resources.picker_no_personas_match
import dev.marzahn.gloriana.ui.resources.picker_no_presets_match
import dev.marzahn.gloriana.ui.resources.picker_persona
import dev.marzahn.gloriana.ui.resources.picker_preset
import dev.marzahn.gloriana.ui.resources.picker_search_connections
import dev.marzahn.gloriana.ui.resources.picker_search_personas
import dev.marzahn.gloriana.ui.resources.picker_search_presets
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource

enum class PickerKind(
  val title: StringResource,
  val search: PluralStringResource,
  val all: StringResource,
  val noMatch: StringResource,
  val icon: DrawableResource,
) {
  Persona(
    Res.string.picker_persona,
    Res.plurals.picker_search_personas,
    Res.string.picker_all_personas,
    Res.string.picker_no_personas_match,
    Res.drawable.ic_person,
  ),
  Preset(
    Res.string.picker_preset,
    Res.plurals.picker_search_presets,
    Res.string.picker_all_presets,
    Res.string.picker_no_presets_match,
    Res.drawable.ic_view_list,
  ),
  Connection(
    Res.string.picker_connection,
    Res.plurals.picker_search_connections,
    Res.string.picker_all_connections,
    Res.string.picker_no_connections_match,
    Res.drawable.ic_hub,
  ),
}
