package dev.marzahn.gloriana.logic.debug

import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import org.koin.core.module.Module
import org.koin.dsl.binds
import org.koin.dsl.module
import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties

private const val HOOKS_DIRECTORY = "debug"
private const val HOOKS_FILE = "hooks.properties"
private const val FAULT_PREFIX = "fault."
private const val ON = "on"
private const val KILLED_BY_FAULT_POINT = 1

enum class FaultAction(val key: String) {
  Fail("fail"),
  Kill("kill"),
}

sealed interface DebugHooks : Faults, DebugSwitches

fun DebugHooks(library: LibraryDirectory, build: DebuggableBuild): DebugHooks =
  if (build.isDebuggable()) FileDebugHooks(library.path().resolve(HOOKS_DIRECTORY)) else NoOpDebugHooks

internal data class DebugHooksConfig(
  val faults: Map<String, FaultAction>,
  val switches: Set<String>,
  val settings: Map<String, String>,
) {
  companion object {
    val Empty = DebugHooksConfig(emptyMap(), emptySet(), emptyMap())

    fun parse(properties: Properties): DebugHooksConfig {
      val faults = mutableMapOf<String, FaultAction>()
      val switches = mutableSetOf<String>()
      val settings = mutableMapOf<String, String>()
      for (name in properties.stringPropertyNames()) {
        val value = properties.getProperty(name)?.trim().orEmpty()
        if (name.startsWith(FAULT_PREFIX)) {
          val action = FaultAction.entries.firstOrNull { it.key == value }
          if (action != null) faults[name.removePrefix(FAULT_PREFIX)] = action
        } else {
          if (value == ON) switches += name
          if (value.isNotEmpty()) settings[name] = value
        }
      }
      return DebugHooksConfig(faults, switches, settings)
    }
  }
}

private object NoOpDebugHooks : DebugHooks {
  override fun reached(point: FaultPoint) = Unit

  override fun isOn(switch: DebugSwitch) = false

  override fun string(setting: DebugSetting): String? = null

  override fun take(signal: DebugSignal) = false
}

private class FileDebugHooks(private val directory: Path) : DebugHooks {
  override fun reached(point: FaultPoint) {
    when (currentConfig().faults[point.key]) {
      FaultAction.Fail -> throw FaultInjected(point)
      FaultAction.Kill -> Runtime.getRuntime().halt(KILLED_BY_FAULT_POINT)
      null -> Unit
    }
  }

  override fun isOn(switch: DebugSwitch): Boolean = switch.key in currentConfig().switches

  override fun string(setting: DebugSetting): String? = currentConfig().settings[setting.key]

  override fun take(signal: DebugSignal): Boolean = Files.deleteIfExists(directory.resolve(signal.fileName))

  private fun currentConfig(): DebugHooksConfig {
    val file = directory.resolve(HOOKS_FILE)
    return if (!Files.isRegularFile(file)) {
      DebugHooksConfig.Empty
    } else {
      DebugHooksConfig.parse(Properties().apply { Files.newInputStream(file).use(::load) })
    }
  }
}

internal actual val debugModule: Module = module {
  single<DebugHooks> { DebugHooks(get(), get()) } binds arrayOf(Faults::class, DebugSwitches::class)
  single(createdAtStart = true) { RenderingFixturesAtStart(get(), get(), get(), get(), get()) }
}
