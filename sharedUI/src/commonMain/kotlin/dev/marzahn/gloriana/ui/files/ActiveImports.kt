package dev.marzahn.gloriana.ui.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.marzahn.gloriana.ui.components.ButtonKind
import dev.marzahn.gloriana.ui.components.GlorianaButton
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.import_not_while_another_runs
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.stringResource
import kotlin.concurrent.Volatile

enum class RunningImport {
  Bulk,
  Characters,
  Janitor,
  Presets,
  RegexSets,
  TavoBackup,
}

private data class ActiveLease(val kind: RunningImport, val count: Int)

class ImportLease internal constructor(private val onRelease: () -> Unit) {
  @Volatile
  private var released = false

  fun release() {
    if (!released) {
      released = true
      onRelease()
    }
  }
}

class ActiveImports {
  private val state = MutableStateFlow<ActiveLease?>(null)
  private val mutableStarts = MutableStateFlow(0L)
  val starts = mutableStarts.asStateFlow()

  fun otherRunning(kind: RunningImport): Flow<Boolean> =
    state.map { it != null && it.kind != kind }.distinctUntilChanged()

  fun anyRunning(): Flow<Boolean> = state.map { it != null }.distinctUntilChanged()

  fun claim(kind: RunningImport, reentrant: Boolean, start: () -> Boolean = { true }): ImportLease? {
    val lease = reserve(kind, reentrant) ?: return null
    var started = false
    try {
      started = start()
    } finally {
      if (!started) lease.release()
    }
    if (started) mutableStarts.update { it + 1 }
    return lease.takeIf { started }
  }

  private fun reserve(kind: RunningImport, reentrant: Boolean): ImportLease? {
    while (true) {
      val current = state.value
      val next = when {
        current == null -> ActiveLease(kind, count = 1)
        reentrant && current.kind == kind -> current.copy(count = current.count + 1)
        else -> return null
      }
      if (state.compareAndSet(current, next)) return ImportLease { decrement(kind) }
    }
  }

  private fun decrement(kind: RunningImport) {
    while (true) {
      val current = state.value
      if (current == null || current.kind != kind) return
      val next = if (current.count <= 1) null else current.copy(count = current.count - 1)
      if (state.compareAndSet(current, next)) return
    }
  }
}

@Composable
fun ImportDisabledHint(modifier: Modifier = Modifier) {
  Text(
    stringResource(Res.string.import_not_while_another_runs),
    modifier,
    style = GlorianaTheme.type.material.bodySmall,
    color = GlorianaTheme.colors.textSubtle,
  )
}

@Composable
fun GatedImportButton(
  label: String,
  onClick: () -> Unit,
  disabled: Boolean,
  modifier: Modifier = Modifier,
  kind: ButtonKind = ButtonKind.Secondary,
  icon: DrawableResource? = null,
) {
  Column(modifier, verticalArrangement = Arrangement.spacedBy(GlorianaTheme.spacing.s6)) {
    GlorianaButton(label, onClick, kind = kind, icon = icon, enabled = !disabled)
    if (disabled) ImportDisabledHint()
  }
}
