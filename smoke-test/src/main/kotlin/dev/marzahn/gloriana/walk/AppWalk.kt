package dev.marzahn.gloriana.walk

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

private const val APP = "dev.marzahn.gloriana"
private const val OPENING_MILLIS = 20_000L

@RunWith(AndroidJUnit4::class)
class AppWalk {
  @Test
  fun aFreshInstallOpensToWelcome() {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val context = instrumentation.context
    val launch = checkNotNull(context.packageManager.getLaunchIntentForPackage(APP)) { "$APP isn't installed" }
    context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    val welcome = By.pkg(APP).text("Welcome to Gloriana")
    val shown = UiDevice.getInstance(instrumentation).wait(Until.findObject(welcome), OPENING_MILLIS)
    assertNotNull("The first screen never showed", shown)
  }
}
