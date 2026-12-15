package dev.marzahn.gloriana.ui.lorebooks.entry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.lorebook.EntryTrigger
import dev.marzahn.gloriana.logic.lorebook.pickedTriggers
import dev.marzahn.gloriana.logic.lorebook.withTriggers
import dev.marzahn.gloriana.logic.lorebook.KeyLogic
import dev.marzahn.gloriana.logic.lorebook.ScanSource
import dev.marzahn.gloriana.ui.components.GlorianaDropdownField
import dev.marzahn.gloriana.ui.components.GlorianaSlider
import dev.marzahn.gloriana.ui.components.GlorianaTextField
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.Panel
import dev.marzahn.gloriana.ui.components.PanelFrame
import dev.marzahn.gloriana.ui.components.SliderScale
import dev.marzahn.gloriana.ui.components.SliderStep
import dev.marzahn.gloriana.ui.components.TagVocabulary
import dev.marzahn.gloriana.ui.components.TagsField
import dev.marzahn.gloriana.ui.components.tappable
import dev.marzahn.gloriana.ui.lorebooks.KnownTags
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.ic_casino
import dev.marzahn.gloriana.ui.resources.ic_cycle
import dev.marzahn.gloriana.ui.resources.ic_expand_less_20
import dev.marzahn.gloriana.ui.resources.ic_expand_more_20
import dev.marzahn.gloriana.ui.resources.ic_filter_alt
import dev.marzahn.gloriana.ui.resources.ic_inventory_2
import dev.marzahn.gloriana.ui.resources.ic_manage_search
import dev.marzahn.gloriana.ui.resources.ic_workspaces
import dev.marzahn.gloriana.ui.resources.lorebook_entry_add_group
import dev.marzahn.gloriana.ui.resources.lorebook_entry_add_key
import dev.marzahn.gloriana.ui.resources.lorebook_entry_also_search
import dev.marzahn.gloriana.ui.resources.lorebook_entry_automation_id
import dev.marzahn.gloriana.ui.resources.lorebook_entry_automation_id_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_case_sensitive
import dev.marzahn.gloriana.ui.resources.lorebook_entry_chance
import dev.marzahn.gloriana.ui.resources.lorebook_entry_chance_budget
import dev.marzahn.gloriana.ui.resources.lorebook_entry_chance_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_chance_range
import dev.marzahn.gloriana.ui.resources.lorebook_entry_chance_value
import dev.marzahn.gloriana.ui.resources.lorebook_entry_character_tags
import dev.marzahn.gloriana.ui.resources.lorebook_entry_character_tags_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_character_tags_unknown
import dev.marzahn.gloriana.ui.resources.lorebook_entry_collapsed
import dev.marzahn.gloriana.ui.resources.lorebook_entry_default
import dev.marzahn.gloriana.ui.resources.lorebook_entry_delay_recursion
import dev.marzahn.gloriana.ui.resources.lorebook_entry_delay_recursion_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_expanded
import dev.marzahn.gloriana.ui.resources.lorebook_entry_filter_nothing_matches
import dev.marzahn.gloriana.ui.resources.lorebook_entry_filters
import dev.marzahn.gloriana.ui.resources.lorebook_entry_finds_none
import dev.marzahn.gloriana.ui.resources.lorebook_entry_finds_none_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_from_sillytavern
import dev.marzahn.gloriana.ui.resources.lorebook_entry_group_scoring
import dev.marzahn.gloriana.ui.resources.lorebook_entry_group_scoring_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_groups
import dev.marzahn.gloriana.ui.resources.lorebook_entry_groups_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_ignore_budget
import dev.marzahn.gloriana.ui.resources.lorebook_entry_ignore_budget_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_inclusion_group
import dev.marzahn.gloriana.ui.resources.lorebook_entry_leave_out
import dev.marzahn.gloriana.ui.resources.lorebook_entry_leave_out_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_logic
import dev.marzahn.gloriana.ui.resources.lorebook_entry_logic_and_all
import dev.marzahn.gloriana.ui.resources.lorebook_entry_logic_and_all_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_logic_and_any
import dev.marzahn.gloriana.ui.resources.lorebook_entry_logic_and_any_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_logic_not_all
import dev.marzahn.gloriana.ui.resources.lorebook_entry_logic_not_all_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_logic_not_any
import dev.marzahn.gloriana.ui.resources.lorebook_entry_logic_not_any_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_matching
import dev.marzahn.gloriana.ui.resources.lorebook_entry_more_settings
import dev.marzahn.gloriana.ui.resources.lorebook_entry_more_settings_detail
import dev.marzahn.gloriana.ui.resources.lorebook_entry_msgs
import dev.marzahn.gloriana.ui.resources.lorebook_entry_not_found
import dev.marzahn.gloriana.ui.resources.lorebook_entry_not_found_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_off
import dev.marzahn.gloriana.ui.resources.lorebook_entry_prioritise
import dev.marzahn.gloriana.ui.resources.lorebook_entry_prioritise_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_recursion
import dev.marzahn.gloriana.ui.resources.lorebook_entry_scan_character_description
import dev.marzahn.gloriana.ui.resources.lorebook_entry_scan_character_note
import dev.marzahn.gloriana.ui.resources.lorebook_entry_scan_character_personality
import dev.marzahn.gloriana.ui.resources.lorebook_entry_scan_creator_notes
import dev.marzahn.gloriana.ui.resources.lorebook_entry_scan_depth
import dev.marzahn.gloriana.ui.resources.lorebook_entry_scan_depth_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_scan_persona_description
import dev.marzahn.gloriana.ui.resources.lorebook_entry_scan_scenario
import dev.marzahn.gloriana.ui.resources.lorebook_entry_secondary_keys
import dev.marzahn.gloriana.ui.resources.lorebook_entry_sent_on
import dev.marzahn.gloriana.ui.resources.lorebook_entry_sent_on_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_trigger_continue
import dev.marzahn.gloriana.ui.resources.lorebook_entry_trigger_impersonate
import dev.marzahn.gloriana.ui.resources.lorebook_entry_trigger_normal
import dev.marzahn.gloriana.ui.resources.lorebook_entry_trigger_quiet
import dev.marzahn.gloriana.ui.resources.lorebook_entry_trigger_regenerate
import dev.marzahn.gloriana.ui.resources.lorebook_entry_trigger_swipe
import dev.marzahn.gloriana.ui.resources.lorebook_entry_use_chance
import dev.marzahn.gloriana.ui.resources.lorebook_entry_use_chance_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_vectorized
import dev.marzahn.gloriana.ui.resources.lorebook_entry_vectorized_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_weight
import dev.marzahn.gloriana.ui.resources.lorebook_entry_weight_hint
import dev.marzahn.gloriana.ui.resources.lorebook_entry_whole_words
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

private val FoldIcon = 20.dp
private val FoldTarget = 48.dp
private const val CHANCE_MOST = 100.0
private val ChanceScale = SliderScale(0.0..CHANCE_MOST, SliderStep.Whole)

private val EntryTrigger.label: StringResource
  get() = when (this) {
    EntryTrigger.Normal -> Res.string.lorebook_entry_trigger_normal
    EntryTrigger.Swipe -> Res.string.lorebook_entry_trigger_swipe
    EntryTrigger.Continue -> Res.string.lorebook_entry_trigger_continue
    EntryTrigger.Impersonate -> Res.string.lorebook_entry_trigger_impersonate
    EntryTrigger.Regenerate -> Res.string.lorebook_entry_trigger_regenerate
    EntryTrigger.Quiet -> Res.string.lorebook_entry_trigger_quiet
  }

private val ScanSource.label: StringResource
  get() = when (this) {
    ScanSource.PersonaDescription -> Res.string.lorebook_entry_scan_persona_description
    ScanSource.CharacterDescription -> Res.string.lorebook_entry_scan_character_description
    ScanSource.CharacterPersonality -> Res.string.lorebook_entry_scan_character_personality
    ScanSource.Scenario -> Res.string.lorebook_entry_scan_scenario
    ScanSource.CharacterDepthPrompt -> Res.string.lorebook_entry_scan_character_note
    ScanSource.CreatorNotes -> Res.string.lorebook_entry_scan_creator_notes
  }

private val alsoSearchOrder = listOf(
  ScanSource.PersonaDescription,
  ScanSource.CharacterDescription,
  ScanSource.CharacterPersonality,
  ScanSource.Scenario,
  ScanSource.CharacterDepthPrompt,
  ScanSource.CreatorNotes,
)

private val logicOrder = listOf(KeyLogic.AndAny, KeyLogic.AndAll, KeyLogic.NotAny, KeyLogic.NotAll)

private val KeyLogic.label: StringResource
  get() = when (this) {
    KeyLogic.AndAny -> Res.string.lorebook_entry_logic_and_any
    KeyLogic.AndAll -> Res.string.lorebook_entry_logic_and_all
    KeyLogic.NotAny -> Res.string.lorebook_entry_logic_not_any
    KeyLogic.NotAll -> Res.string.lorebook_entry_logic_not_all
  }

private val KeyLogic.hint: StringResource
  get() = when (this) {
    KeyLogic.AndAny -> Res.string.lorebook_entry_logic_and_any_hint
    KeyLogic.AndAll -> Res.string.lorebook_entry_logic_and_all_hint
    KeyLogic.NotAny -> Res.string.lorebook_entry_logic_not_any_hint
    KeyLogic.NotAll -> Res.string.lorebook_entry_logic_not_all_hint
  }

@Composable
internal fun MoreSettingsFold(unfolded: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
  val colors = GlorianaTheme.colors
  val state = stringResource(if (unfolded) Res.string.lorebook_entry_expanded else Res.string.lorebook_entry_collapsed)
  PanelFrame(modifier) {
    Row(
      Modifier
        .fillMaxWidth()
        .heightIn(min = FoldTarget)
        .tappable(GlorianaTheme.shapes.panel, onClick = onToggle)
        .semantics { stateDescription = state }
        .padding(horizontal = GlorianaTheme.spacing.s16, vertical = GlorianaTheme.spacing.s12),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s12),
    ) {
      Icon(
        painterResource(if (unfolded) Res.drawable.ic_expand_less_20 else Res.drawable.ic_expand_more_20),
        null,
        Modifier.size(FoldIcon),
        tint = colors.textSubtle,
      )
      Column {
        Text(
          stringResource(Res.string.lorebook_entry_more_settings),
          style = GlorianaTheme.type.material.titleMedium,
          color = colors.text,
        )
        Text(
          stringResource(Res.string.lorebook_entry_more_settings_detail),
          style = GlorianaTheme.type.material.bodySmall,
          color = colors.textSubtle,
        )
      }
    }
  }
}

@Composable
internal fun OtherSettings(
  input: EntryInput,
  characters: FilterCharacters,
  knownTags: KnownTags,
) {
  Column(verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s24)) {
    MatchingPanel(input)
    ChancePanel(input)
    RecursionPanel(input)
    InclusionGroupPanel(input)
    TimingPanel(input)
    FiltersPanel(input, characters, knownTags)
    FromSillyTavernPanel(input)
  }
}

@Composable
private fun MatchingPanel(input: EntryInput) {
  val fields = input.fields
  Panel(
    Res.drawable.ic_manage_search,
    stringResource(Res.string.lorebook_entry_matching),
    listOf(
      {
        ChipField(
          ChipFieldText(
            stringResource(Res.string.lorebook_entry_secondary_keys),
            stringResource(Res.string.lorebook_entry_add_key),
            hint = null,
            optional = true,
          ),
          fields.secondaryKeys,
          { keys -> input.edit { copy(secondaryKeys = keys) } },
        )
      },
      { KeyLogicField(input) },
      { ScanDepthField(input) },
      {
        TriState(stringResource(Res.string.lorebook_entry_case_sensitive), fields.caseSensitive, { on ->
          input.edit { copy(caseSensitive = on) }
        })
      },
      {
        TriState(stringResource(Res.string.lorebook_entry_whole_words), fields.matchWholeWords, { on ->
          input.edit { copy(matchWholeWords = on) }
        })
      },
      {
        CheckboxRows(
          stringResource(Res.string.lorebook_entry_also_search),
          alsoSearchOrder.map { CheckOption(it, stringResource(it.label)) },
          fields.alsoScans,
          { sources -> input.edit { copy(alsoScans = sources) } },
        )
      },
    ),
  )
}

@Composable
private fun KeyLogicField(input: EntryInput) {
  LabelledField(
    stringResource(Res.string.lorebook_entry_logic),
    hint = AnnotatedString(stringResource(input.fields.keyLogic.hint)),
  ) {
    GlorianaDropdownField(
      selected = input.fields.keyLogic,
      options = logicOrder,
      label = { stringResource(it.label) },
      onSelect = { logic -> input.edit { copy(keyLogic = logic) } },
      placeholder = "",
    )
  }
}

@Composable
private fun ScanDepthField(input: EntryInput) {
  NumberField(
    NumberFieldText(
      stringResource(Res.string.lorebook_entry_scan_depth),
      stringResource(Res.string.lorebook_entry_scan_depth_hint),
      placeholder = stringResource(Res.string.lorebook_entry_default),
      suffix = stringResource(Res.string.lorebook_entry_msgs),
      optional = true,
    ),
    input.numbers.scanDepth,
    input,
  )
}

@Composable
private fun ChancePanel(input: EntryInput) {
  val fields = input.fields
  Panel(
    Res.drawable.ic_casino,
    stringResource(Res.string.lorebook_entry_chance_budget),
    listOf(
      {
        SwitchRow(
          stringResource(Res.string.lorebook_entry_use_chance),
          stringResource(Res.string.lorebook_entry_use_chance_hint),
          fields.useProbability,
        ) { on -> input.edit { copy(useProbability = on) } }
      },
      {
        GlorianaSlider(
          name = stringResource(Res.string.lorebook_entry_chance),
          hint = stringResource(Res.string.lorebook_entry_chance_hint),
          value = fields.probability.toDouble(),
          scale = ChanceScale,
          rangeText = stringResource(Res.string.lorebook_entry_chance_range),
          shown = { chance -> stringResource(Res.string.lorebook_entry_chance_value, chance.roundToInt()) },
          onChange = { chance -> chance?.let { input.edit { copy(probability = it.roundToInt()) } } },
          enabled = fields.useProbability,
        )
      },
      {
        SwitchRow(
          stringResource(Res.string.lorebook_entry_ignore_budget),
          stringResource(Res.string.lorebook_entry_ignore_budget_hint),
          fields.ignoreBudget,
        ) { on -> input.edit { copy(ignoreBudget = on) } }
      },
    ),
  )
}

@Composable
private fun RecursionPanel(input: EntryInput) {
  val fields = input.fields
  Panel(
    Res.drawable.ic_cycle,
    stringResource(Res.string.lorebook_entry_recursion),
    listOf(
      {
        SwitchRow(
          stringResource(Res.string.lorebook_entry_not_found),
          stringResource(Res.string.lorebook_entry_not_found_hint),
          fields.excludeRecursion,
        ) { on -> input.edit { copy(excludeRecursion = on) } }
      },
      {
        SwitchRow(
          stringResource(Res.string.lorebook_entry_finds_none),
          stringResource(Res.string.lorebook_entry_finds_none_hint),
          fields.preventRecursion,
        ) { on -> input.edit { copy(preventRecursion = on) } }
      },
      {
        NumberField(
          NumberFieldText(
            stringResource(Res.string.lorebook_entry_delay_recursion),
            stringResource(Res.string.lorebook_entry_delay_recursion_hint),
            placeholder = stringResource(Res.string.lorebook_entry_off),
            optional = true,
          ),
          input.numbers.delayUntilRecursion,
          input,
        )
      },
    ),
  )
}

@Composable
private fun InclusionGroupPanel(input: EntryInput) {
  val fields = input.fields
  Panel(
    Res.drawable.ic_workspaces,
    stringResource(Res.string.lorebook_entry_inclusion_group),
    listOf(
      {
        ChipField(
          ChipFieldText(
            stringResource(Res.string.lorebook_entry_groups),
            stringResource(Res.string.lorebook_entry_add_group),
            stringResource(Res.string.lorebook_entry_groups_hint),
            optional = true,
          ),
          fields.groups,
          { groups -> input.edit { withGroups(groups) } },
        )
      },
      {
        SwitchRow(
          stringResource(Res.string.lorebook_entry_prioritise),
          stringResource(Res.string.lorebook_entry_prioritise_hint),
          fields.groupOverride,
        ) { on -> input.edit { copy(groupOverride = on) } }
      },
      {
        NumberField(
          NumberFieldText(
            stringResource(Res.string.lorebook_entry_weight),
            stringResource(Res.string.lorebook_entry_weight_hint),
          ),
          input.numbers.weight,
          input,
        )
      },
      {
        TriState(
          stringResource(Res.string.lorebook_entry_group_scoring),
          fields.useGroupScoring,
          { on -> input.edit { copy(useGroupScoring = on) } },
          hint = stringResource(Res.string.lorebook_entry_group_scoring_hint),
        )
      },
    ),
  )
}

@Composable
private fun FiltersPanel(
  input: EntryInput,
  characters: FilterCharacters,
  knownTags: KnownTags,
) {
  val fields = input.fields
  val filter = fields.characterFilter
  val loadedTags = (knownTags as? KnownTags.Loaded)?.tags
  val unknownMessage = stringResource(Res.string.lorebook_entry_character_tags_unknown)
  val vocabulary = remember(loadedTags, unknownMessage) {
    TagVocabulary.LibraryOnly(loadedTags = loadedTags, unknownTagMessage = unknownMessage)
  }
  val liveCharacterIds = remember(characters) {
    (characters as? FilterCharacters.Read)?.characters?.mapTo(hashSetOf()) { it.id }
  }
  val nothingMatches = filter.hasNothingToMatch(liveCharacterIds, vocabulary.knownKeys)
  val tagsHint = when {
    nothingMatches -> stringResource(Res.string.lorebook_entry_filter_nothing_matches)
    filter.exclude -> stringResource(Res.string.lorebook_entry_leave_out_hint)
    else -> stringResource(Res.string.lorebook_entry_character_tags_hint)
  }
  Panel(
    Res.drawable.ic_filter_alt,
    stringResource(Res.string.lorebook_entry_filters),
    listOf(
      { CharacterFilterField(input, characters) },
      {
        SwitchRow(
          stringResource(Res.string.lorebook_entry_leave_out),
          stringResource(Res.string.lorebook_entry_leave_out_hint),
          filter.exclude,
        ) { on -> input.edit { copy(characterFilter = characterFilter.withExclude(on)) } }
      },
      {
        TagsField(
          label = stringResource(Res.string.lorebook_entry_character_tags),
          tags = filter.tags,
          vocabulary = vocabulary,
          onChange = { tags -> input.edit { copy(characterFilter = characterFilter.withTags(tags)) } },
          hint = tagsHint,
        )
      },
      {
        CheckboxRows(
          stringResource(Res.string.lorebook_entry_sent_on),
          EntryTrigger.entries.map { CheckOption(it, stringResource(it.label)) },
          fields.pickedTriggers,
          { picked -> input.edit { withTriggers(picked) } },
          hint = stringResource(Res.string.lorebook_entry_sent_on_hint),
          optional = true,
        )
      },
    ),
  )
}

@Composable
private fun FromSillyTavernPanel(input: EntryInput) {
  val fields = input.fields
  Panel(
    Res.drawable.ic_inventory_2,
    stringResource(Res.string.lorebook_entry_from_sillytavern),
    listOf(
      {
        LabelledField(
          stringResource(Res.string.lorebook_entry_automation_id),
          hint = AnnotatedString(stringResource(Res.string.lorebook_entry_automation_id_hint)),
          optional = true,
        ) {
          GlorianaTextField(
            fields.automationId,
            { id -> input.edit { copy(automationId = id) } },
            Modifier.fillMaxWidth(),
          )
        }
      },
      {
        SwitchRow(
          stringResource(Res.string.lorebook_entry_vectorized),
          stringResource(Res.string.lorebook_entry_vectorized_hint),
          fields.vectorized,
        ) { on -> input.edit { copy(vectorized = on) } }
      },
    ),
  )
}
