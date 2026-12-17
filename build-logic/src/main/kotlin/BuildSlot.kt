import org.gradle.api.Project
import org.gradle.api.provider.Provider

internal object BuildSlot {
  const val CPUS_ENV = "BUILD_SLOT_CPUS"
  const val DEFAULT_CPUS = 2

  fun parseCpus(raw: String): Int {
    val parsed = raw.trim().toIntOrNull()
    require(parsed != null && parsed > 0) {
      "$CPUS_ENV must be a positive integer, got '$raw'"
    }
    return parsed
  }

  fun halfTheSlot(cpus: Int): Int = (cpus + 1) / 2
}

internal fun Project.buildSlotCpus(): Provider<Int> =
  providers.environmentVariable(BuildSlot.CPUS_ENV)
    .map(BuildSlot::parseCpus)
    .orElse(BuildSlot.DEFAULT_CPUS)
