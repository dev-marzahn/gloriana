package dev.marzahn.gloriana.desktop.janitor

import java.io.File
import java.lang.management.ManagementFactory

internal object DesktopJanitorSignInLaunch {
  const val HELPER_MAIN_CLASS: String = "dev.marzahn.gloriana.desktop.janitor.DesktopJanitorSignInHelperMainKt"
  const val WINDOW_WIDTH: Int = 520
  const val WINDOW_HEIGHT: Int = 680

  fun extractJcefJvmArgs(
    parentJvmArgs: List<String> = ManagementFactory.getRuntimeMXBean().inputArguments,
  ): List<String> {
    val args = buildList {
      var index = 0
      while (index < parentJvmArgs.size) {
        val arg = parentJvmArgs[index]
        when {
          arg.startsWith("--add-modules=") || arg.startsWith("--enable-native-access=") -> add(arg)
          (arg == "--add-modules" || arg == "--enable-native-access") && index + 1 < parentJvmArgs.size -> {
            add(arg)
            add(parentJvmArgs[++index])
          }
        }
        index++
      }
    }
    check(args.any { it == "--add-modules" || it.startsWith("--add-modules=") }) {
      "Parent JVM is missing --add-modules JCEF flags required to start the sign-in helper"
    }
    return args
  }

  fun buildHelperCommand(
    loginUrl: String,
    apiBaseUrl: String,
    jvm: HelperJvm = HelperJvm(),
  ): List<String> = jvm.commandRunning(HELPER_MAIN_CLASS) + loginUrl + apiBaseUrl
}

internal class HelperJvm(
  private val home: String = System.getProperty("java.home").orEmpty(),
  private val classPath: String = System.getProperty("java.class.path").orEmpty(),
  private val osName: String = System.getProperty("os.name").orEmpty(),
  private val jcefArgs: List<String> = DesktopJanitorSignInLaunch.extractJcefJvmArgs(),
) {
  fun commandRunning(mainClass: String): List<String> {
    val isWindows = osName.lowercase().contains("win")
    val javaBin = File(File(home, "bin"), if (isWindows) "java.exe" else "java").path
    return listOf(javaBin) + jcefArgs + listOf("-cp", classPath, mainClass)
  }
}
