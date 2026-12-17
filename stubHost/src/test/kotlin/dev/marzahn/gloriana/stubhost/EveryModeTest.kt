package dev.marzahn.gloriana.stubhost

import dev.marzahn.gloriana.stubhost.PartKind.REASONING
import dev.marzahn.gloriana.stubhost.PartKind.REFUSAL
import dev.marzahn.gloriana.stubhost.PartKind.TEXT
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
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
    val startPause: Duration = Duration.ZERO,
    val eventPause: Duration = Duration.ZERO,
  ) {
    val name = if (key == null) "$mode without a key" else mode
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
      val headers = listOfNotNull(case.key?.let(reader::keyHeader)).toMap()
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
    const val PAUSE_MS = 160
    const val STATUS = "The scene goes on.\n\n<details><summary>Status</summary>Health: 10/10\nMood: calm</details>"

    fun answer(tokens: ReceivedTokens, vararg parts: ReceivedPart) = Expected.Answer(Received(parts.toList(), tokens))
  }
}
