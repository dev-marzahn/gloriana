package dev.marzahn.gloriana.ui.janitor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.Dp
import dev.marzahn.gloriana.logic.debug.DebugSetting
import dev.marzahn.gloriana.logic.debug.DebugSignal
import dev.marzahn.gloriana.logic.debug.DebugSwitch
import dev.marzahn.gloriana.logic.debug.DebugSwitches
import dev.marzahn.gloriana.logic.janitor.JanitorDebugSetting
import dev.marzahn.gloriana.logic.janitor.JanitorList
import dev.marzahn.gloriana.logic.janitor.JanitorSession
import dev.marzahn.gloriana.logic.janitor.JanitorSessionLookup
import dev.marzahn.gloriana.logic.janitor.JanitorSessionProvider
import dev.marzahn.gloriana.logic.testing.RecordedHttpRequest
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.core.module.Module
import org.koin.dsl.module

internal const val JANITOR_TEST_WAIT_MILLIS = 5_000L
internal const val JANITOR_TEST_VALID_EXPIRES_AT = 4_102_444_800L
internal val JANITOR_TEST_SIGNED_IN =
  JanitorSessionLookup.SignedIn(JanitorSession("tok", JANITOR_TEST_VALID_EXPIRES_AT))

internal fun janitorTestModule(
  apiBaseUrl: String,
  session: JanitorSessionLookup = JANITOR_TEST_SIGNED_IN,
): Module = module {
  single<DebugSwitches> {
    object : DebugSwitches {
      override fun isOn(switch: DebugSwitch): Boolean = false
      override fun take(signal: DebugSignal): Boolean = false
      override fun string(setting: DebugSetting): String? = when (setting) {
        JanitorDebugSetting.ApiBaseUrl, JanitorDebugSetting.AvatarBaseUrl -> apiBaseUrl
        else -> null
      }
    }
  }
  single<JanitorSessionProvider> { JanitorSessionProvider { session } }
}

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
internal fun ComposeUiTest.showJanitorLibrary(
  library: LiveLibrary,
  width: Dp,
  height: Dp,
): ShellNavigator {
  lateinit var navigator: ShellNavigator
  setContent {
    library.Show {
      navigator = rememberShellNavigator(Destination.Library)
      Box(Modifier.size(width, height)) {
        GlorianaApp(
          koinEntryProvider(),
          escapeKey = EscapeKey(),
          navigator = navigator,
          messages = library.koin.get(),
        )
      }
    }
  }
  waitForIdle()
  return navigator
}

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.waitForJanitorText(text: String) {
  waitUntil(timeoutMillis = JANITOR_TEST_WAIT_MILLIS) {
    onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
  }
}

internal fun janitorRequestList(req: RecordedHttpRequest): JanitorList {
  val query = req.query.orEmpty()
  return when {
    query.contains("following=true") -> JanitorList.Following
    query.contains("sort=trending24") -> JanitorList.Trending24h
    query.contains("sort=trending") -> JanitorList.TrendingWeek
    query.contains("sort=popular") -> JanitorList.Popular
    query.contains("sort=latest") -> JanitorList.ExploreAll
    else -> JanitorList.Trending24h
  }
}

internal fun janitorPageJson(page: Int, size: Int, filteredTotal: Int, items: List<String>): String =
  """{"data":[${items.joinToString(",")}],"page":$page,"size":$size,"total":$filteredTotal,""" +
    """"filtered_total":$filteredTotal,"pagination_limit":10000,"total_relation":"eq"}"""

internal fun janitorCardJson(
  id: String,
  name: String,
  creator: String,
  description: String,
  tags: List<String>,
): String {
  val tagsJson = tags.joinToString(",") { """{"name":"$it"}""" }
  return """{"id":"$id","name":"$name","creator_id":"u1","creator_name":"$creator",""" +
    """"description":"$description","tags":[$tagsJson],"custom_tags":[]}"""
}
