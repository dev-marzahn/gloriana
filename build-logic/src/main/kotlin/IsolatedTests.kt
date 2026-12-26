internal enum class IsolatedTests(val taskName: String, val tag: String) {
  JcefLive(taskName = "jvmJcefTest", tag = "jcef-live"),
  DesktopWindow(taskName = "heavyWindowTest", tag = "desktop-window"),
}
