package dev.marzahn.gloriana.stubhost

import dev.marzahn.gloriana.stubhost.PartKind.REASONING
import dev.marzahn.gloriana.stubhost.PartKind.REFUSAL
import dev.marzahn.gloriana.stubhost.PartKind.TEXT
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.Collections
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

class EveryModeTest {
  @TempDir
  lateinit var folder: Path

  private sealed interface Expected {
    data class Answer(val received: Received) : Expected

    data class Error(val status: HttpStatusCode, val message: String) : Expected
  }

  private class Case(
    val mode: String,
    val expected: Expected,
    val key: String? = MARKER_KEY,
    val customHeaders: Map<String, String> = emptyMap(),
    val startPause: Duration = Duration.ZERO,
    val eventPause: Duration = Duration.ZERO,
  ) {
    val name = listOfNotNull(
      mode,
      "without a key".takeIf { key == null },
      "with custom headers".takeIf { customHeaders.isNotEmpty() },
    ).joinToString(" ")
  }

  private val plainAnswer = answer(ReceivedTokens(10, 10, 20, 0), ReceivedPart(TEXT, PLAIN_REPLY))

  private val cases = listOf(
    Case("normal", plainAnswer),
    Case(
      "reasoning",
      answer(
        ReceivedTokens(10, 15, 25, 9),
        ReceivedPart(REASONING, "The user greeted me, so I greet them back."),
        ReceivedPart(TEXT, "Hello again from the stub host."),
      ),
    ),
    Case("status", answer(ReceivedTokens(10, 9, 19, 0), ReceivedPart(TEXT, STATUS))),
    Case("refusal", answer(ReceivedTokens(10, 6, 16, 0), ReceivedPart(REFUSAL, "I can't help with that request."))),
    Case("401", Expected.Error(HttpStatusCode.Unauthorized, "The stub host rejects every key on this path.")),
    Case("429", Expected.Error(HttpStatusCode.TooManyRequests, "The stub host is limiting requests on this path.")),
    Case("500", Expected.Error(HttpStatusCode.InternalServerError, "The stub host fails every request on this path.")),
    Case("key-echo", Expected.Error(HttpStatusCode.Unauthorized, "The key $MARKER_KEY is not valid.")),
    Case("key-echo", Expected.Error(HttpStatusCode.Unauthorized, "No key was sent."), key = null),
    Case(
      "key-echo",
      Expected.Error(
        HttpStatusCode.Unauthorized,
        "The key $MARKER_KEY is not valid. Custom headers: MARKER-ORG, Bearer MARKER-PROXY",
      ),
      customHeaders = markerHeaders,
    ),
    Case(
      "key-echo-429",
      Expected.Error(
        HttpStatusCode.TooManyRequests,
        "No key was sent. Custom headers: MARKER-ORG, Bearer MARKER-PROXY",
      ),
      key = null,
      customHeaders = markerHeaders,
    ),
    Case(
      "key-echo",
      Expected.Error(HttpStatusCode.Unauthorized, "No key was sent. Custom headers: Basic MARKER-LOGIN"),
      key = null,
      customHeaders = mapOf(HttpHeaders.Authorization to "Basic MARKER-LOGIN"),
    ),
    Case("delay-$PAUSE_MS", plainAnswer, startPause = PAUSE_MS.milliseconds),
    Case("slow-$PAUSE_MS", plainAnswer, eventPause = PAUSE_MS.milliseconds),
  )

  @TestFactory
  fun `every format answers in every mode, streamed and whole`(): List<DynamicTest> =
    formatReaders.flatMap { reader ->
      cases.flatMap { case ->
        listOf(false, true).map { streams ->
          dynamicTest("${reader.format.path} ${case.name} ${if (streams) "streamed" else "whole"}") {
            run(reader, case, streams)
          }
        }
      }
    }

  private fun run(reader: FormatReader, case: Case, streams: Boolean) {
    val pauses = Collections.synchronizedList(mutableListOf<Duration>())
    stubHostTest(
      Files.createTempDirectory(folder, "case"),
      pause = { duration -> if (duration > Duration.ZERO) pauses += duration },
    ) { record ->
      startTheHost()
      val path = "/${case.mode}/v1/${reader.format.path}"
      val headers = listOfNotNull(case.key?.let(reader::keyHeader)).toMap() + case.customHeaders
      val response = client.send(path, reader.request(streams).toString(), headers)
      val body = response.bodyAsText()

      when (val expected = case.expected) {
        is Expected.Answer -> {
          assertEquals(HttpStatusCode.OK, response.status)
          if (streams) {
            assertEquals(ContentType.Text.EventStream, response.contentType()?.withoutParameters())
            assertEquals(reader.asReported(expected.received), reader.readStream(parseSse(body)))
          } else {
            assertEquals(ContentType.Application.Json, response.contentType()?.withoutParameters())
            assertEquals(reader.asReported(expected.received), reader.readWhole(parseObject(body)))
          }
        }
        is Expected.Error -> {
          assertEquals(expected.status, response.status)
          assertEquals(ContentType.Application.Json, response.contentType()?.withoutParameters())
          assertEquals(expected.message, reader.errorMessage(parseObject(body)))
        }
      }
      val gaps = if (streams && case.expected is Expected.Answer) parseSse(body).size - 1 else 0
      val expectedPauses = buildList {
        if (case.startPause > Duration.ZERO) add(case.startPause)
        if (case.eventPause > Duration.ZERO) repeat(gaps) { add(case.eventPause) }
      }
      assertEquals(expectedPauses, pauses.toList())
      assertEquals(listOf(path), record.read().lines().filter(String::isNotEmpty).map { parseObject(it).text("path") })
    }
  }

  private companion object {
    const val MARKER_KEY = "MARKER-KEY-every-mode"
    val markerHeaders = mapOf("X-Org" to "MARKER-ORG", "X-Proxy-Auth" to "Bearer MARKER-PROXY")
    const val PAUSE_MS = 160
    val STATUS = """
      The scene goes on.

      <details><summary>Status</summary>Health: 10/10
      Mood: calm</details>
    """.trimIndent()

    fun answer(tokens: ReceivedTokens, vararg parts: ReceivedPart) = Expected.Answer(Received(parts.toList(), tokens))
  }
}
