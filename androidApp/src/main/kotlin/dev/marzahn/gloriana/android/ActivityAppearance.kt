package dev.marzahn.gloriana.android

import android.app.UiModeManager
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.edit
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.WindowCompat
import dev.marzahn.gloriana.logic.settings.Appearance
import dev.marzahn.gloriana.logic.settings.Appearances
import dev.marzahn.gloriana.ui.theme.DarkLookColors
import dev.marzahn.gloriana.ui.theme.LightLookColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.koin.core.context.GlobalContext

private const val PREFERENCES = "appearance"
private const val KEY_CHOICE = "choice"
private const val LIGHT_NAVIGATION_BAR_SCRIM_ALPHA = 0.9f
private const val DARK_NAVIGATION_BAR_SCRIM_ALPHA = 0.5f

internal val LightNavigationBarScrim: Int =
  LightLookColors.canvas.copy(alpha = LIGHT_NAVIGATION_BAR_SCRIM_ALPHA).toArgb()

internal val DarkNavigationBarScrim: Int =
  DarkLookColors.canvas.copy(alpha = DARK_NAVIGATION_BAR_SCRIM_ALPHA).toArgb()

internal fun isNightModeBits(uiMode: Int): Boolean =
  uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

internal fun withNightModeBits(uiMode: Int, dark: Boolean): Int {
  val night = if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
  return (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
}

internal val Configuration.isNightMode: Boolean
  get() = isNightModeBits(uiMode)

internal fun Configuration.withNightMode(dark: Boolean): Configuration = apply {
  uiMode = withNightModeBits(uiMode, dark)
}

@RequiresApi(Build.VERSION_CODES.S)
internal fun Appearance.toApplicationNightMode(): Int = when (this) {
  Appearance.SystemDefault -> UiModeManager.MODE_NIGHT_AUTO
  Appearance.Light -> UiModeManager.MODE_NIGHT_NO
  Appearance.Dark -> UiModeManager.MODE_NIGHT_YES
}

internal object OpeningAppearanceStore {
  fun read(context: Context): Appearance? = read(preferences(context))

  fun read(preferences: SharedPreferences): Appearance? {
    val stored = preferences.getString(KEY_CHOICE, null) ?: return null
    return Appearance.entries.firstOrNull { it.name == stored }
  }

  fun readOrSeed(context: Context, seed: () -> Appearance?): Appearance =
    readOrSeed(preferences(context), seed)

  fun readOrSeed(preferences: SharedPreferences, seed: () -> Appearance?): Appearance =
    read(preferences) ?: seed()?.also { write(preferences, it) } ?: Appearance.Default

  fun write(context: Context, choice: Appearance) = write(preferences(context), choice)

  fun write(preferences: SharedPreferences, choice: Appearance) {
    if (preferences.getString(KEY_CHOICE, null) == choice.name) return
    preferences.edit { putString(KEY_CHOICE, choice.name) }
  }

  private fun preferences(context: Context): SharedPreferences =
    context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
}

internal fun reconcilePersistedAppearance(
  choices: Flow<Appearance>,
  scope: CoroutineScope,
  onChoice: (Appearance) -> Unit,
) {
  scope.launch {
    choices
      .catch { return@catch }
      .collect(onChoice)
  }
}

internal fun reconcilePersistedAppearance(
  context: Context,
  appearances: Appearances,
  scope: CoroutineScope,
) {
  reconcilePersistedAppearance(appearances.choice, scope) { choice ->
    OpeningAppearanceStore.write(context, choice)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      context.getSystemService(UiModeManager::class.java)?.setApplicationNightMode(choice.toApplicationNightMode())
    }
  }
}

private fun seedOpeningAppearance(): Appearance? {
  val appearances = GlobalContext.getOrNull()?.getOrNull<Appearances>() ?: return null
  return runBlocking(Dispatchers.IO) { appearances.current() }
}

internal sealed class ActivityAppearance {
  var choice: Appearance = Appearance.Default
    private set

  var systemDark: Boolean by mutableStateOf(false)
    private set

  private var appliedDark: Boolean? = null

  open fun attachBaseContext(base: Context): Configuration? {
    choice = OpeningAppearanceStore.readOrSeed(base, ::seedOpeningAppearance)
    systemDark = base.resources.configuration.isNightMode
    return null
  }

  fun onCreate(activity: ComponentActivity) {
    val dark = choice.isDark(systemDark)
    activity.enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
      navigationBarStyle = SystemBarStyle.auto(LightNavigationBarScrim, DarkNavigationBarScrim) { dark },
    )
    render(activity, choice, dark)
  }

  fun onConfigurationChanged(activity: ComponentActivity, newConfig: Configuration) {
    systemDark = newConfig.isNightMode
    render(activity, choice, choice.isDark(systemDark))
  }

  fun apply(activity: ComponentActivity, choice: Appearance, dark: Boolean) {
    if (this.choice == choice && appliedDark == dark) return
    OpeningAppearanceStore.write(activity, choice)
    render(activity, choice, dark)
  }

  private fun render(activity: ComponentActivity, choice: Appearance, dark: Boolean) {
    this.choice = choice
    appliedDark = dark
    applyPlatformMode(activity, choice, dark)
    val color = activity.getColor(if (dark) R.color.canvas_dark else R.color.canvas_light)
    activity.window.setBackgroundDrawable(color.toDrawable())
    applyBarAppearance(activity, dark)
  }

  protected abstract fun applyPlatformMode(activity: ComponentActivity, choice: Appearance, dark: Boolean)

  protected open fun applyBarAppearance(activity: ComponentActivity, dark: Boolean) {
    val lightBars = !dark
    WindowCompat.getInsetsController(activity.window, activity.window.decorView).run {
      isAppearanceLightStatusBars = lightBars
      isAppearanceLightNavigationBars = lightBars
    }
  }

  companion object {
    fun forDevice(): ActivityAppearance =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Api31ActivityAppearance() else PreApi31ActivityAppearance()
  }
}

@RequiresApi(Build.VERSION_CODES.S)
private class Api31ActivityAppearance : ActivityAppearance() {
  private var appliedNightMode: Int? = null

  override fun applyPlatformMode(activity: ComponentActivity, choice: Appearance, dark: Boolean) {
    val mode = choice.toApplicationNightMode()
    if (appliedNightMode == mode) return
    appliedNightMode = mode
    activity.getSystemService(UiModeManager::class.java)?.setApplicationNightMode(mode)
  }
}

private class PreApi31ActivityAppearance : ActivityAppearance() {
  override fun attachBaseContext(base: Context): Configuration {
    super.attachBaseContext(base)
    val dark = choice.isDark(systemDark)
    return Configuration().apply { uiMode = base.resources.configuration.uiMode }.withNightMode(dark)
  }

  override fun applyPlatformMode(activity: ComponentActivity, choice: Appearance, dark: Boolean) {
    if (activity.resources.configuration.isNightMode == dark) return
    val updated = Configuration(activity.resources.configuration).withNightMode(dark)
    @Suppress("DEPRECATION")
    activity.resources.updateConfiguration(updated, activity.resources.displayMetrics)
  }

  @Suppress("DEPRECATION")
  override fun applyBarAppearance(activity: ComponentActivity, dark: Boolean) {
    super.applyBarAppearance(activity, dark)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
      activity.window.navigationBarColor = if (dark) DarkNavigationBarScrim else LightNavigationBarScrim
    }
  }
}
