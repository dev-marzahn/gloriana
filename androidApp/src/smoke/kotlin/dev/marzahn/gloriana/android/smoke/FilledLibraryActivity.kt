package dev.marzahn.gloriana.android.smoke

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import dev.marzahn.gloriana.android.MainActivity
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

class FilledLibraryActivity : ComponentActivity() {
  private val library: InventedLibrary by inject()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    lifecycleScope.launch {
      library.filled.await()
      startActivity(Intent(this@FilledLibraryActivity, MainActivity::class.java))
      finish()
    }
  }
}
