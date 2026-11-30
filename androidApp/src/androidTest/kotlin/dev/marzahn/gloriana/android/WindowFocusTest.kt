package dev.marzahn.gloriana.android

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain

private const val FIELD = "field"

class WindowFocusTest {
  private val compose = createAndroidComposeRule<MainActivity>()

  @get:Rule
  val rules: RuleChain = RuleChain.outerRule(InTouchMode()).around(TextFieldOnEveryStart()).around(compose)

  @Test
  fun aRecreatedWindowLeavesItsTextFieldUnfocusedUntilTapped() {
    compose.onNodeWithTag(FIELD).assertIsNotFocused()
    compose.activityRule.scenario.recreate()
    compose.onNodeWithTag(FIELD).assertIsNotFocused()
    compose.onNodeWithTag(FIELD).performClick()
    compose.onNodeWithTag(FIELD).assertIsFocused()
  }
}

private class InTouchMode : ExternalResource() {
  override fun before() = InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
}

private class TextFieldOnEveryStart : ExternalResource() {
  private val showField = ActivityLifecycleCallback { activity, stage ->
    if (stage == Stage.STARTED) {
      (activity as ComponentActivity).setContent { BasicTextField(rememberTextFieldState(), Modifier.testTag(FIELD)) }
    }
  }

  override fun before() = ActivityLifecycleMonitorRegistry.getInstance().addLifecycleCallback(showField)

  override fun after() = ActivityLifecycleMonitorRegistry.getInstance().removeLifecycleCallback(showField)
}
