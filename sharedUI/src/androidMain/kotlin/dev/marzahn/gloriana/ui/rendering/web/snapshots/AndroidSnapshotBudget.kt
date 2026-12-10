package dev.marzahn.gloriana.ui.rendering.web.snapshots

import android.app.ActivityManager
import android.content.Context

class AndroidSnapshotBudget(context: Context) : SnapshotCacheBudget {
  private val appContext = context.applicationContext

  override fun budgetBytes(): Long {
    val manager = checkNotNull(appContext.getSystemService(ActivityManager::class.java)) {
      "ActivityManager service is unavailable"
    }
    return SnapshotConstants.androidBudgetBytes(manager.memoryClass)
  }
}
