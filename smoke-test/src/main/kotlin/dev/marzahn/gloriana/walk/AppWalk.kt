package dev.marzahn.gloriana.walk

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import org.junit.Test
import org.junit.runner.RunWith

private const val CHAT = "An evening at Tern Point"
private const val REPLY = "The lamp is steady and the kettle is warm. We can wait out the storm here."

private const val NEAR_THE_LEFT_EDGE = 0.02f
private const val NEAR_THE_TOP = 0.15f
private const val NEAR_THE_BOTTOM = 0.85f

private val chatList = By.text("Search 1 chat")
private val chatSettingsButton = By.desc("Chat settings")
private val chatSettings = By.desc("Edit Short Scenes")
private val characters = By.text("Search 1 Character")
private val lorebooks = By.text("Search 1 Lorebook")

@RunWith(AndroidJUnit4::class)
class AppWalk {
  @Test
  fun anEmptyLibraryOpensToWelcome() = step("Start with an empty library") {
    startEmpty()
    waitFor(By.text("Welcome to Gloriana"))
  }

  @Test
  fun walksTheMainScreensWithAFilledLibrary() {
    startWithAFilledLibrary()
    openTheChat()
    seeTheWebPage()
    seeThePlainMessage()
    sendAMessage()
    openChatSettings()
    visit("the Preset", open = chatSettings, shows = By.text("5 entries · 5 on"), from = chatSettings)
    visit("the Connection", open = By.desc("Edit Practice Host"), shows = By.text("host.example"), from = chatSettings)
    goBackFromChatSettings()
    goBackFromTheChat()
    openTheLibrary()
    visitTheCharacter()
    openTheLorebooks()
    visit("the Lorebook", open = By.text("Tern Point"), shows = By.text("2 entries · 2 on"), from = lorebooks)
    visit("Settings", open = By.text("Settings"), shows = By.text("Create a Connection"), from = chatList)
  }

  private fun startWithAFilledLibrary() = step("Start with a filled library") {
    startFilled()
    waitFor(chatList)
    waitFor(By.text(CHAT))
  }

  private fun openTheChat() = step("Open the chat") {
    tap(By.text(CHAT))
    waitFor(chatSettingsButton)
    waitFor(By.desc("You: You wrote me down as a visitor."))
  }

  private fun seeTheWebPage() = step("See the message drawn as a web page") {
    scrollUpUntilDrawn(
      expected = By.descStartsWith("Mira Vale: Tern Point log"),
      messageAbove = By.desc("You: May I see the log?"),
      drawn = ::fadesFromBlueToBrown,
    )
  }

  private fun seeThePlainMessage() = step("See the plain message") {
    scrollUpTo(By.descStartsWith("Mira Vale: Before the storm we need to:"))
  }

  private fun sendAMessage() = step("Send a message") {
    waitFor(By.clazz("android.widget.EditText")).text = "Hello"
    tap(By.desc("Send").enabled(true))
    waitFor(By.desc("You: Hello"))
    waitFor(By.desc("Mira Vale: $REPLY"))
  }

  private fun openChatSettings() = step("Open Chat settings") {
    tap(chatSettingsButton)
    waitFor(chatSettings)
  }

  private fun goBackFromChatSettings() = step("Go back from Chat settings") {
    back()
    waitUntilGone(chatSettings)
    waitFor(chatSettingsButton)
  }

  private fun goBackFromTheChat() = step("Go back from the chat") {
    back()
    waitFor(chatList)
  }

  private fun openTheLibrary() = step("Open the Library") {
    tap(By.text("Library"))
    waitFor(characters)
  }

  private fun visitTheCharacter() {
    step("Preview the Character") {
      tap(By.text("Mira Vale"))
      waitFor(By.text("Start a chat"))
    }
    visit("the Character's page", open = By.text("Open"), shows = By.text("Identity"), from = characters)
  }

  private fun openTheLorebooks() = step("Open the Lorebooks") {
    tap(By.text("Lorebooks"))
    waitFor(lorebooks)
  }

  private fun visit(page: String, open: BySelector, shows: BySelector, from: BySelector) {
    step("Open $page") {
      tap(open)
      waitFor(shows)
    }
    step("Go back from $page") {
      back()
      waitUntilGone(shows)
      waitFor(from)
    }
  }
}

private fun fadesFromBlueToBrown(screen: Bitmap, page: Rect): Boolean {
  fun pixelAt(height: Float): Int {
    val x = page.left + page.width() * NEAR_THE_LEFT_EDGE
    val y = page.top + page.height() * height
    return screen.getPixel(x.toInt(), y.toInt())
  }
  val top = pixelAt(NEAR_THE_TOP)
  val bottom = pixelAt(NEAR_THE_BOTTOM)
  return Color.blue(top) > Color.red(top) && Color.red(bottom) > Color.blue(bottom)
}
