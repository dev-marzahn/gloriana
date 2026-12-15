package dev.marzahn.gloriana.android

import android.app.UiModeManager
import android.content.SharedPreferences
import android.content.res.Configuration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import dev.marzahn.gloriana.logic.settings.Appearance
import dev.marzahn.gloriana.ui.theme.DarkLookColors
import dev.marzahn.gloriana.ui.theme.LightLookColors
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.w3c.dom.Element
import java.io.File
import java.io.IOException
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val RGB_MASK = 0xFFFFFF
private const val HEX_DIGITS = 6

@OptIn(ExperimentalCoroutinesApi::class)
class ActivityAppearanceTest {
  @Test
  fun nightModeBitsPreserveOtherUiModeFlags() {
    val base = Configuration.UI_MODE_TYPE_NORMAL or Configuration.UI_MODE_NIGHT_NO
    val dark = withNightModeBits(base, dark = true)
    assertTrue(isNightModeBits(dark))
    assertEquals(Configuration.UI_MODE_TYPE_NORMAL, dark and Configuration.UI_MODE_TYPE_MASK)

    val light = withNightModeBits(dark, dark = false)
    assertFalse(isNightModeBits(light))
    assertEquals(Configuration.UI_MODE_TYPE_NORMAL, light and Configuration.UI_MODE_TYPE_MASK)
  }

  @Test
  fun eachAppearanceMapsToItsApplicationNightMode() {
    assertEquals(UiModeManager.MODE_NIGHT_AUTO, Appearance.SystemDefault.toApplicationNightMode())
    assertEquals(UiModeManager.MODE_NIGHT_NO, Appearance.Light.toApplicationNightMode())
    assertEquals(UiModeManager.MODE_NIGHT_YES, Appearance.Dark.toApplicationNightMode())
  }

  @Test
  fun androidCanvasColorResourcesMatchGlorianaThemeCanvasColors() {
    val colors = readColorResources(checkNotNull(System.getProperty("gloriana.androidColors")))
    assertEquals(LightLookColors.canvas.toHexRgb(), colors["canvas_light"]?.uppercase())
    assertEquals(DarkLookColors.canvas.toHexRgb(), colors["canvas_dark"]?.uppercase())
  }

  @Test
  fun openingAppearanceStoreSeedsWhenEmptyAndSkipsUnchangedWrites() {
    val preferences = InMemorySharedPreferences()
    assertNull(OpeningAppearanceStore.read(preferences))

    var seedCalls = 0
    val seeded = OpeningAppearanceStore.readOrSeed(preferences) {
      seedCalls += 1
      Appearance.Dark
    }
    assertEquals(Appearance.Dark, seeded)
    assertEquals(1, seedCalls)
    assertEquals(1, preferences.writes)
    assertEquals(Appearance.Dark, OpeningAppearanceStore.read(preferences))

    val cached = OpeningAppearanceStore.readOrSeed(preferences) {
      seedCalls += 1
      Appearance.Light
    }
    assertEquals(Appearance.Dark, cached)
    assertEquals(1, seedCalls)

    OpeningAppearanceStore.write(preferences, Appearance.Dark)
    assertEquals(1, preferences.writes)

    OpeningAppearanceStore.write(preferences, Appearance.Light)
    assertEquals(2, preferences.writes)
    assertEquals(Appearance.Light, OpeningAppearanceStore.read(preferences))
  }

  @Test
  fun openingAppearanceStoreFallsBackToDefaultWithoutCachingWhenSeedUnavailable() {
    val preferences = InMemorySharedPreferences()
    val choice = OpeningAppearanceStore.readOrSeed(preferences) { null }
    assertEquals(Appearance.Default, choice)
    assertEquals(0, preferences.writes)
    assertNull(OpeningAppearanceStore.read(preferences))
  }

  @Test
  fun reconcilePersistedAppearanceKeepsCachedChoiceOnReadFailure() = runTest {
    val preferences = InMemorySharedPreferences()
    OpeningAppearanceStore.write(preferences, Appearance.Dark)
    val failingChoices = flow<Appearance> { throw IOException("storage offline") }

    reconcilePersistedAppearance(failingChoices, backgroundScope) { choice ->
      OpeningAppearanceStore.write(preferences, choice)
    }
    runCurrent()

    assertEquals(Appearance.Dark, OpeningAppearanceStore.read(preferences))
    assertEquals(1, preferences.writes)
  }

  @Test
  fun reconcilePersistedAppearanceUpdatesRestoredChoiceAndSkipsUnchanged() = runTest {
    val preferences = InMemorySharedPreferences()
    OpeningAppearanceStore.write(preferences, Appearance.Dark)
    val choices = MutableSharedFlow<Appearance>()

    reconcilePersistedAppearance(choices, backgroundScope) { choice ->
      OpeningAppearanceStore.write(preferences, choice)
    }
    runCurrent()

    choices.emit(Appearance.Dark)
    runCurrent()
    assertEquals(1, preferences.writes)

    choices.emit(Appearance.Light)
    runCurrent()
    assertEquals(2, preferences.writes)
    assertEquals(Appearance.Light, OpeningAppearanceStore.read(preferences))
  }

  private fun readColorResources(path: String): Map<String, String> {
    val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(path))
    val nodes = document.getElementsByTagName("color")
    return buildMap {
      for (index in 0 until nodes.length) {
        val element = nodes.item(index) as Element
        put(element.getAttribute("name"), element.textContent.trim())
      }
    }
  }

  private fun Color.toHexRgb(): String =
    "#%0${HEX_DIGITS}X".format(toArgb() and RGB_MASK)
}

private class InMemorySharedPreferences : SharedPreferences {
  private val values = mutableMapOf<String, Any?>()
  var writes: Int = 0
    private set

  override fun getAll(): MutableMap<String, *> = values.toMutableMap()

  override fun getString(key: String?, defValue: String?): String? = values[key] as? String ?: defValue

  override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues

  override fun getInt(key: String?, defValue: Int): Int = values[key] as? Int ?: defValue

  override fun getLong(key: String?, defValue: Long): Long = values[key] as? Long ?: defValue

  override fun getFloat(key: String?, defValue: Float): Float = values[key] as? Float ?: defValue

  override fun getBoolean(key: String?, defValue: Boolean): Boolean = values[key] as? Boolean ?: defValue

  override fun contains(key: String?): Boolean = values.containsKey(key)

  override fun edit(): SharedPreferences.Editor = Editor()

  override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) =
    Unit

  override fun unregisterOnSharedPreferenceChangeListener(
    listener: SharedPreferences.OnSharedPreferenceChangeListener?,
  ) = Unit

  private inner class Editor : SharedPreferences.Editor {
    private val pending = mutableMapOf<String, Any?>()
    private var clearRequested = false

    override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
      if (key != null) pending[key] = value
    }

    override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = this

    override fun putInt(key: String?, value: Int): SharedPreferences.Editor = this

    override fun putLong(key: String?, value: Long): SharedPreferences.Editor = this

    override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = this

    override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = this

    override fun remove(key: String?): SharedPreferences.Editor = apply {
      if (key != null) pending[key] = null
    }

    override fun clear(): SharedPreferences.Editor = apply { clearRequested = true }

    override fun commit(): Boolean {
      apply()
      return true
    }

    override fun apply() {
      if (clearRequested) values.clear()
      pending.forEach { (key, value) ->
        if (value == null) values.remove(key) else values[key] = value
      }
      writes += 1
    }
  }
}
