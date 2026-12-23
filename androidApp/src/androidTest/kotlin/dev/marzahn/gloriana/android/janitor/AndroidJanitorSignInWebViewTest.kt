package dev.marzahn.gloriana.android.janitor

import android.util.Log
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.marzahn.gloriana.android.MainActivity
import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.janitor.JanitorFailure
import dev.marzahn.gloriana.logic.janitor.JanitorSession
import dev.marzahn.gloriana.logic.janitor.signin.JanitorSignInResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.Rule
import org.junit.Test
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.test.assertEquals

private const val LOG_TAG = "JanitorSignInTest"
private const val RESULT_TIMEOUT_MILLIS = 15_000L
private const val TEST_JWT = "recorded-google-oauth-jwt"
private const val TEST_EXPIRES_AT = 1_966_666_666L

class AndroidJanitorSignInWebViewTest {
  @get:Rule
  val compose = createAndroidComposeRule<MainActivity>()

  @Test
  fun recordedGoogleOAuthRedirectToLoginThenSpaHistoryPushSignsIn() {
    val result = runSignInFlow { path ->
      when {
        path == "/login" -> HttpResponse.Redirect("/oauth/google?redirect_to=%2Flogin")
        path.startsWith("/oauth/google") -> HttpResponse.Redirect("/auth/v1/callback?code=oauth-ok")
        path.startsWith("/auth/v1/callback") -> HttpResponse.Redirect("/login?code=oauth-ok")
        path.startsWith("/login?code=oauth-ok") -> HttpResponse.Html(
          htmlPage(
            """
            <script>
              setTimeout(function() {
                window.localStorage.setItem(
                  'sb-mcmzxtzommpnxkynddbo-auth-token',
                  JSON.stringify({ access_token: '$TEST_JWT', expires_at: $TEST_EXPIRES_AT })
                );
                window.history.pushState({}, '', '/');
              }, 150);
            </script>
            """,
          ),
        )
        else -> HttpResponse.Html(htmlPage("<p>home</p>"))
      }
    }

    assertEquals(
      JanitorSignInResult.SignedIn(JanitorSession(TEST_JWT, TEST_EXPIRES_AT)),
      result,
    )
  }

  @Test
  fun ignoresUnrelatedLocalStorageKeysAndGuessedSessionShapes() {
    val result = runSignInFlow {
      HttpResponse.Html(
        htmlPage(
          """
          <script>
            window.localStorage.setItem(
              'foo',
              JSON.stringify({ access_token: 'wrong-key-jwt', expires_at: $TEST_EXPIRES_AT })
            );
            window.localStorage.setItem(
              'sb-mcmzxtzommpnxkynddbo-auth-token',
              JSON.stringify({ state: { session: { access_token: 'guessed-shape-jwt', expires_at: $TEST_EXPIRES_AT } } })
            );
            setTimeout(function() {
              window.history.pushState({}, '', '/');
            }, 100);
          </script>
          """,
        ),
      )
    }

    assertEquals(JanitorSignInResult.Failed(JanitorFailure.Unreadable), result)
  }

  @Test
  fun skipsMalformedSupabaseKeyAndReadsLaterValidKey() {
    val result = runSignInFlow {
      HttpResponse.Html(
        htmlPage(
          """
          <script>
            window.localStorage.setItem('sb-000-auth-token', '{not-valid-json');
            window.localStorage.setItem(
              'sb-mcmzxtzommpnxkynddbo-auth-token',
              JSON.stringify({ access_token: '$TEST_JWT', expires_at: $TEST_EXPIRES_AT })
            );
            setTimeout(function() {
              window.history.pushState({}, '', '/');
            }, 100);
          </script>
          """,
        ),
      )
    }

    assertEquals(
      JanitorSignInResult.SignedIn(JanitorSession(TEST_JWT, TEST_EXPIRES_AT)),
      result,
    )
  }

  @Test
  fun popupWindowOAuthStaysInWebViewAndSignsIn() {
    val result = runSignInFlow { path ->
      when {
        path == "/login" -> HttpResponse.Html(
          htmlPage(
            """
            <script>
              window.open('/oauth/popup', '_blank');
            </script>
            """,
          ),
        )
        path.startsWith("/oauth/popup") -> HttpResponse.Html(
          htmlPage(
            """
            <script>
              window.location.href = '/login#access_token=$TEST_JWT&expires_at=$TEST_EXPIRES_AT&token_type=bearer';
            </script>
            """,
          ),
        )
        else -> HttpResponse.Html(htmlPage("<p>ok</p>"))
      }
    }

    assertEquals(
      JanitorSignInResult.SignedIn(JanitorSession(TEST_JWT, TEST_EXPIRES_AT)),
      result,
    )
  }

  @Test
  fun blankPopupFailsWithUnreadableInsteadOfBlankingMainWebView() {
    val result = runSignInFlow {
      HttpResponse.Html(
        htmlPage(
          """
          <script>
            window.open('about:blank', '_blank');
          </script>
          """,
        ),
      )
    }

    assertEquals(JanitorSignInResult.Failed(JanitorFailure.Unreadable), result)
  }

  @Test
  fun navigationLeavingTheAppFailsWithUnreadableInsteadOfStayingSilent() {
    val result = runSignInFlow {
      HttpResponse.Html(
        htmlPage(
          """
          <script>
            window.location.href = 'intent://janitorai.com/login#Intent;scheme=https;end';
          </script>
          """,
        ),
      )
    }

    assertEquals(JanitorSignInResult.Failed(JanitorFailure.Unreadable), result)
  }

  @Test
  fun settledSpaNavigationWithoutSessionFailsWithUnreadableInsteadOfStayingSilent() {
    val result = runSignInFlow {
      HttpResponse.Html(
        htmlPage(
          """
          <script>
            setTimeout(function() {
              window.history.pushState({}, '', '/');
            }, 100);
          </script>
          """,
        ),
      )
    }

    assertEquals(JanitorSignInResult.Failed(JanitorFailure.Unreadable), result)
  }

  private fun runSignInFlow(respond: (String) -> HttpResponse): JanitorSignInResult {
    val results = CopyOnWriteArrayList<JanitorSignInResult>()
    val appScope = ApplicationScope(Dispatchers.Main.immediate) { throw it }
    val host = AndroidJanitorSignInWebViewHost(appScope)
    LoopbackHtmlServer(respond).use { server ->
      try {
        compose.activityRule.scenario.onActivity { activity ->
          activity.setContent {
            host.Content(
              loginUrl = "${server.baseUrl}/login",
              apiBaseUrl = server.baseUrl,
              attempt = 0,
              onResult = { result -> results.add(result) },
              modifier = Modifier.fillMaxSize(),
            )
          }
        }
        compose.waitUntil(timeoutMillis = RESULT_TIMEOUT_MILLIS) { results.isNotEmpty() }
      } finally {
        appScope.cancel()
      }
    }
    return results.first()
  }
}

private sealed interface HttpResponse {
  data class Html(val body: String) : HttpResponse
  data class Redirect(val location: String) : HttpResponse
}

private fun htmlPage(body: String): String =
  "<!doctype html><html><head><meta charset=\"utf-8\"></head><body>$body</body></html>"

private class LoopbackHtmlServer(
  private val respond: (String) -> HttpResponse,
) : AutoCloseable {
  private val serverSocket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
  private val worker = thread(isDaemon = true, name = "janitor-signin-test-http") {
    while (!serverSocket.isClosed) {
      val client = try {
        serverSocket.accept()
      } catch (_: SocketException) {
        break
      }
      thread(isDaemon = true, name = "janitor-signin-test-http-client") { serveUnlessDropped(client) }
    }
  }

  val baseUrl: String = "http://127.0.0.1:${serverSocket.localPort}"

  private fun serveUnlessDropped(client: Socket) {
    try {
      client.use(::serve)
    } catch (dropped: IOException) {
      Log.i(LOG_TAG, "The web view dropped a connection", dropped)
    }
  }

  private fun serve(client: Socket) {
    val reader = BufferedReader(InputStreamReader(client.getInputStream()))
    val requestLine = reader.readLine().orEmpty()
    val path = requestLine.split(' ').getOrNull(1).orEmpty().ifEmpty { "/" }
    generateSequence { reader.readLine() }.takeWhile(String::isNotEmpty).forEach { _ -> }
    val out = client.getOutputStream()
    when (val response = respond(path)) {
      is HttpResponse.Html -> {
        val html = response.body.encodeToByteArray()
        val header =
          "HTTP/1.1 200 OK\r\n" +
            "Content-Type: text/html; charset=utf-8\r\n" +
            "Content-Length: ${html.size}\r\n" +
            "Connection: close\r\n\r\n"
        out.write(header.encodeToByteArray())
        out.write(html)
      }
      is HttpResponse.Redirect -> {
        val header =
          "HTTP/1.1 302 Found\r\n" +
            "Location: ${response.location}\r\n" +
            "Content-Length: 0\r\n" +
            "Connection: close\r\n\r\n"
        out.write(header.encodeToByteArray())
      }
    }
    out.flush()
  }

  override fun close() {
    serverSocket.close()
    worker.join(1_000L)
  }
}
