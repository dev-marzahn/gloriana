package dev.marzahn.gloriana.logic.debug

interface DebugSwitch {
  val key: String
}

interface DebugSetting {
  val key: String
}

interface DebugSignal {
  val fileName: String
}

interface DebugSwitches {
  fun isOn(switch: DebugSwitch): Boolean

  fun string(setting: DebugSetting): String? = null

  fun take(signal: DebugSignal): Boolean

  companion object {
    val None = object : DebugSwitches {
      override fun isOn(switch: DebugSwitch) = false

      override fun take(signal: DebugSignal) = false
    }
  }
}
