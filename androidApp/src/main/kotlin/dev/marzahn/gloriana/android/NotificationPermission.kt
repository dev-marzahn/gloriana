package dev.marzahn.gloriana.android

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withStarted
import dev.marzahn.gloriana.logic.tasks.ProcessHold
import dev.marzahn.gloriana.logic.tasks.TaskRunner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val PREFERENCES = "notification_permission"
private const val ASKED = "asked"

internal interface AskedFlag {
  var asked: Boolean
}

internal class NotificationAsk(private val flag: AskedFlag, private val granted: () -> Boolean) {
  val due: Boolean get() = !flag.asked && !granted()

  suspend fun awaitFirstTask(hold: Flow<ProcessHold>) {
    hold.first { it != ProcessHold.Released }
  }

  fun take(): Boolean {
    if (flag.asked) return false
    flag.asked = true
    return !granted()
  }
}

fun ComponentActivity.askForNotificationsOnFirstTask(tasks: TaskRunner) {
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
  val ask = NotificationAsk(PreferencesFlag(getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE))) {
    notificationsGranted()
  }
  if (!ask.due) return
  val request = registerForActivityResult(RequestPermission()) {}
  lifecycleScope.launch {
    ask.awaitFirstTask(tasks.processHold)
    withStarted { if (ask.take()) request.launch(Manifest.permission.POST_NOTIFICATIONS) }
  }
}

private class PreferencesFlag(private val preferences: SharedPreferences) : AskedFlag {
  override var asked: Boolean
    get() = preferences.getBoolean(ASKED, false)
    set(value) = preferences.edit { putBoolean(ASKED, value) }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun Context.notificationsGranted() =
  ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
