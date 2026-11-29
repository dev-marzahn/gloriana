package dev.marzahn.gloriana.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import dev.marzahn.gloriana.logic.connection.api.LocalNetworkAccess
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LocalNetworkPermission internal constructor(private val checkGranted: () -> Boolean) : LocalNetworkAccess {
  private var prompt: (() -> Unit)? = null
  private var answer: CompletableDeferred<Boolean>? = null

  override fun granted(): Boolean = checkGranted()

  override suspend fun request(): Boolean = withContext(Dispatchers.Main.immediate) {
    if (granted()) return@withContext true
    val awaited = answer ?: asked() ?: return@withContext false
    awaited.await()
  }

  private fun asked(): CompletableDeferred<Boolean>? {
    val show = prompt ?: return null
    return CompletableDeferred<Boolean>().also {
      answer = it
      show()
    }
  }

  internal fun promptWith(show: () -> Unit) {
    prompt = show
  }

  internal fun noPrompt() {
    prompt = null
  }

  internal fun answered(allowed: Boolean) {
    answer?.complete(allowed)
    answer = null
  }

  companion object {
    fun of(context: Context): LocalNetworkPermission = LocalNetworkPermission {
      Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN || context.localNetworkGranted()
    }
  }
}

fun ComponentActivity.askForLocalNetworkWhenNeeded(permission: LocalNetworkPermission) {
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN) return
  val request = registerForActivityResult(RequestPermission(), permission::answered)
  lifecycle.addObserver(
    object : DefaultLifecycleObserver {
      override fun onStart(owner: LifecycleOwner) {
        permission.promptWith { request.launch(Manifest.permission.ACCESS_LOCAL_NETWORK) }
      }

      override fun onStop(owner: LifecycleOwner) = permission.noPrompt()

      override fun onDestroy(owner: LifecycleOwner) {
        if (isFinishing) permission.answered(false)
      }
    },
  )
}

@RequiresApi(Build.VERSION_CODES.CINNAMON_BUN)
private fun Context.localNetworkGranted() =
  ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_LOCAL_NETWORK) ==
    PackageManager.PERMISSION_GRANTED
