package dev.marzahn.gloriana.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.connection.ApiFormat
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionFields
import dev.marzahn.gloriana.logic.connection.SecretsState
import dev.marzahn.gloriana.logic.connection.SummariesOnDelete
import dev.marzahn.gloriana.logic.settings.Appearance
import dev.marzahn.gloriana.logic.settings.JavaScriptLevel
import dev.marzahn.gloriana.logic.settings.StartTab
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.components.ListDensity
import dev.marzahn.gloriana.ui.components.RowLine
import dev.marzahn.gloriana.ui.lists.RowsShown
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.LocalWorkbenchPanes
import dev.marzahn.gloriana.ui.navigation.WorkbenchPanes
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.add
import dev.marzahn.gloriana.ui.resources.create
import dev.marzahn.gloriana.ui.resources.create_connection
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.ic_tune_20
import dev.marzahn.gloriana.ui.resources.model_settings
import dev.marzahn.gloriana.ui.resources.model_settings_row
import dev.marzahn.gloriana.ui.testing.WithoutSystemBars
import dev.marzahn.gloriana.ui.testing.hasUnheardCopy
import dev.marzahn.gloriana.ui.testing.rememberUnstoredMoves
import dev.marzahn.gloriana.ui.testing.text
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class SettingsRowEndsTest {
  @Test
  fun settingsHasNoTitleLevelCreateOnPhoneOrWorkbench() = runComposeUiTest {
    val state = SettingsState(connections = ConnectionsList.Loaded(listOf(sampleConnection())))
    val actions = SettingsActions(
      onOpen = {},
      onCreate = {},
      onIntent = {},
      onPickTavoBackup = {},
      onPickSillyTavern = {},
    )
    var workbench by mutableStateOf(false)
    setContent {
      val width = if (workbench) WidthClass.of(1000.dp) else WidthClass.of(360.dp)
      GlorianaTheme(width) {
        WithoutSystemBars {
          val navigator = rememberShellNavigator(Destination.Settings)
          CompositionLocalProvider(
            LocalShellNavigator provides navigator,
            LocalWorkbenchPanes provides if (workbench) WorkbenchPanes(emptyList()) else null,
          ) {
            SettingsContent(state, actions, selected = null, RowsShown.None, rememberUnstoredMoves())
          }
        }
      }
    }

    val createConnection = text(Res.string.create_connection)
    val createMatcher = (hasText(createConnection) or hasContentDescription(createConnection)) and hasClickAction()
    val titleBottom = onNodeWithText(text(Res.string.destination_settings)).getBoundsInRoot().bottom

    onAllNodes(createMatcher).assertCountEquals(1)
    assertTrue(onNode(createMatcher).assertIsDisplayed().getBoundsInRoot().top >= titleBottom)
    onAllNodes(hasText(text(Res.string.create)) or hasUnheardCopy(text(Res.string.create))).assertCountEquals(0)
    onAllNodes(hasText(text(Res.string.add)) or hasUnheardCopy(text(Res.string.add))).assertCountEquals(0)

    runOnIdle { workbench = true }
    waitForIdle()

    val workbenchTitleBottom = onNodeWithText(text(Res.string.destination_settings)).getBoundsInRoot().bottom
    onAllNodes(createMatcher).assertCountEquals(1)
    assertTrue(onNode(createMatcher).assertIsDisplayed().getBoundsInRoot().top >= workbenchTitleBottom)
    onAllNodes(hasText(text(Res.string.create)) or hasUnheardCopy(text(Res.string.create))).assertCountEquals(0)
    onAllNodes(hasText(text(Res.string.add)) or hasUnheardCopy(text(Res.string.add))).assertCountEquals(0)
  }

  @Test
  fun emptySettingsPrimaryReadsCreateAConnection() = runComposeUiTest {
    val state = SettingsState(connections = ConnectionsList.Loaded(emptyList()))
    val actions = SettingsActions(
      onOpen = {},
      onCreate = {},
      onIntent = {},
      onPickTavoBackup = {},
      onPickSillyTavern = {},
    )
    setContent {
      GlorianaTheme(WidthClass.of(360.dp)) {
        val navigator = rememberShellNavigator(Destination.Settings)
        CompositionLocalProvider(LocalShellNavigator provides navigator) {
          SettingsContent(state, actions, selected = null, RowsShown.None, rememberUnstoredMoves())
        }
      }
    }

    onAllNodes(hasText(text(Res.string.create)) or hasUnheardCopy(text(Res.string.create))).assertCountEquals(0)
    onNodeWithText(text(Res.string.create_connection)).assertIsDisplayed()
  }

  @Test
  fun choiceRowsEndWithDropDownOnPhoneAndInListPane() = runComposeUiTest {
    var density by mutableStateOf(ListDensity.Screen)
    setContent {
      GlorianaTheme(WidthClass.of(360.dp)) {
        Column {
          StartTabRow(StartTab.LastTabUsed, density, onOpen = {})
          AppearanceRow(Appearance.SystemDefault, density, onOpen = {})
          JavaScriptLevelRow(JavaScriptLevel.Off, density, onOpen = {})
        }
      }
    }

    onAllNodesWithTag(SETTINGS_DROPDOWN_TAG, useUnmergedTree = true).assertCountEquals(3)
    onAllNodesWithTag(SETTINGS_CHEVRON_TAG, useUnmergedTree = true).assertCountEquals(0)

    runOnIdle { density = ListDensity.Pane }
    waitForIdle()

    onAllNodesWithTag(SETTINGS_DROPDOWN_TAG, useUnmergedTree = true).assertCountEquals(3)
    onAllNodesWithTag(SETTINGS_CHEVRON_TAG, useUnmergedTree = true).assertCountEquals(0)
  }

  @Test
  fun destinationRowsEndWithChevronOnPhoneAndDropItInListPane() = runComposeUiTest {
    var density by mutableStateOf(ListDensity.Screen)
    setContent {
      GlorianaTheme(WidthClass.of(360.dp)) {
        Column {
          DestinationRow(
            name = text(Res.string.model_settings),
            line = RowLine.Explanation(text(Res.string.model_settings_row)),
            icon = Res.drawable.ic_tune_20,
            selected = false,
            density = density,
            onClick = {},
          )
          ShortcutButtonsRow(count = 2, selected = false, density = density, onOpen = {})
        }
      }
    }

    onAllNodesWithTag(SETTINGS_CHEVRON_TAG, useUnmergedTree = true).assertCountEquals(2)

    runOnIdle { density = ListDensity.Pane }
    waitForIdle()

    onAllNodesWithTag(SETTINGS_CHEVRON_TAG, useUnmergedTree = true).assertCountEquals(0)
  }

  @Test
  fun tavoImportRowEndsWithChevronOnPhoneAndInListPaneIncludingWhenDisabled() = runComposeUiTest {
    var density by mutableStateOf(ListDensity.Screen)
    var status by mutableStateOf<ImportRowState>(ImportRowState.Idle)
    setContent {
      GlorianaTheme(WidthClass.of(360.dp)) {
        Column {
          TavoImportRow(status = status, selected = false, density = density, onPick = {}, onOpen = {})
          SillyTavernImportRow(status = status, selected = false, density = density, onPick = {}, onOpen = {})
        }
      }
    }

    onAllNodesWithTag(SETTINGS_CHEVRON_TAG, useUnmergedTree = true).assertCountEquals(2)

    runOnIdle { density = ListDensity.Pane }
    waitForIdle()
    onAllNodesWithTag(SETTINGS_CHEVRON_TAG, useUnmergedTree = true).assertCountEquals(2)

    runOnIdle { status = ImportRowState.Disabled }
    waitForIdle()
    onAllNodesWithTag(SETTINGS_CHEVRON_TAG, useUnmergedTree = true).assertCountEquals(2)
  }

  private fun sampleConnection(): ConnectionRowState {
    val id = Uuid.random()
    return ConnectionRowState(
      connection = Connection(
        id = id,
        fields = ConnectionFields(
          name = "Anthropic",
          format = ApiFormat.AnthropicMessages,
          baseUrl = "https://api.anthropic.com",
          model = "claude-sonnet-4-5",
        ),
        key = null,
        headers = emptyList(),
      ),
      isDefault = true,
      showDefaultMark = true,
      secrets = SecretsState.Usable,
      summaries = SummariesOnDelete.Unaffected,
    )
  }
}
