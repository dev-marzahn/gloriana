package dev.marzahn.gloriana.stubhost

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.request.queryString
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.response.respondTextWriter
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.util.toMap
import kotlinx.coroutines.delay
import kotlinx.serialization.SerializationException
import kotlin.time.Duration

internal const val RECORD_PATH = "/record"
internal val ndJson = ContentType("application", "x-ndjson")

private val headersClientsSetThemselves = setOf(
  HttpHeaders.Accept,
  "Accept-Charset",
  HttpHeaders.AcceptEncoding,
  HttpHeaders.Connection,
  HttpHeaders.ContentLength,
  HttpHeaders.ContentType,
  HttpHeaders.Host,
  HttpHeaders.TransferEncoding,
  HttpHeaders.UserAgent,
)

internal fun Application.stubHost(
  record: RequestRecord,
  endpoints: Endpoints,
  pause: suspend (Duration) -> Unit = ::delay,
) {
  val janitorState = JanitorStubState()
  routing {
    serveTheRecord(record)
    recordAndAnswerEveryOtherRequest(record, endpoints, janitorState, pause)
  }
}

private fun Route.serveTheRecord(record: RequestRecord) {
  route(RECORD_PATH) {
    get { call.respondText(record.read(), ndJson) }
    handle { call.respond(HttpStatusCode.MethodNotAllowed) }
  }
}

private fun Route.recordAndAnswerEveryOtherRequest(
  record: RequestRecord,
  endpoints: Endpoints,
  janitorState: JanitorStubState,
  pause: suspend (Duration) -> Unit,
) {
  route("{...}") {
    handle {
      val body = call.receiveText()
      val request = call.request
      record.append(request.httpMethod.value, request.path(), request.queryString(), request.headers.toMap(), body)
      when (val target = endpoints.resolve(request.httpMethod, request.path())) {
        is Target.Model -> call.serve(target, body, pause)
        is Target.ModelList -> call.listModels(target)
        is Target.Janitor -> call.respondJanitor(target.mode, target.subpath, body, janitorState)
        is Target.NoModel -> call.respondFailure(target.format, Failure(FailureKind.NOT_FOUND, endpoints.howToCall))
        Target.Nowhere -> call.respondText(endpoints.howToCall, ContentType.Text.Plain, HttpStatusCode.NotFound)
      }
    }
  }
}

private suspend fun ApplicationCall.serve(
  target: Target.Model,
  body: String,
  pause: suspend (Duration) -> Unit,
) {
  val modelRequest: ModelRequest
  try {
    modelRequest = wireJson.decodeFromString(ModelRequest.serializer(), body)
  } catch (invalid: SerializationException) {
    val reason = "The request body is not valid: ${invalid.message}"
    return respondFailure(target.format, Failure(FailureKind.BAD_REQUEST, reason))
  }
  answer(target, modelRequest, pause)
}

private suspend fun ApplicationCall.answer(
  target: Target.Model,
  modelRequest: ModelRequest,
  pause: suspend (Duration) -> Unit,
) {
  val mode = target.mode
  val format = target.format
  pause(mode.startPause)
  when (val outcome = mode.outcome) {
    is Outcome.Replied ->
      if (modelRequest.streams) {
        respondStream(format.stream(outcome.reply, modelRequest), mode, pause)
      } else {
        respondText(format.whole(outcome.reply, modelRequest), mode.typeOr(ContentType.Application.Json))
      }
    is Outcome.BreaksOff ->
      if (modelRequest.streams) {
        val sent = format.unfinishedStream(outcome.reply, modelRequest)
        respondStream(sent + format.streamError(outcome.failure, modelRequest, sent.size), mode, pause)
      } else {
        respondFailure(format, outcome.failure)
      }
    is Outcome.Failed -> respondFailure(format, outcome.failure)
    is Outcome.EchoesKey -> respondEcho(format, outcome)
    is Outcome.CutsOff ->
      if (modelRequest.streams) {
        respondStream(format.unfinishedStream(outcome.reply, modelRequest), mode, pause)
      } else {
        respondJson(format.whole(outcome.reply, modelRequest), HttpStatusCode.OK)
      }
    Outcome.Redirects -> respondRedirect(target.path)
  }
}

internal suspend fun ApplicationCall.respondEcho(format: ApiFormat, outcome: Outcome.EchoesKey) {
  val key = format.key(request.headers)
  val notCustom = headersClientsSetThemselves + format.fixedHeaders + listOfNotNull(key?.let { format.keyHeader })
  val customValues = request.headers.entries()
    .filterNot { (name, _) -> notCustom.any { it.equals(name, ignoreCase = true) } }
    .flatMap { (_, values) -> values }
  respondFailure(format, outcome.failure(key, customValues))
}

internal suspend fun ApplicationCall.respondRedirect(path: PathAroundMode) {
  response.header(HttpHeaders.Location, path.withMode(NORMAL_MODE))
  respond(HttpStatusCode.TemporaryRedirect)
}

private val malformedType = ContentType("///", ";;")

private fun Mode.typeOr(type: ContentType) = if (malformedContentType) malformedType else type

private suspend fun ApplicationCall.respondStream(
  events: List<SseEvent>,
  mode: Mode,
  pause: suspend (Duration) -> Unit,
) {
  val midway = events.size / 2
  respondTextWriter(mode.typeOr(ContentType.Text.EventStream)) {
    events.forEachIndexed { index, event ->
      if (index > 0) pause(mode.eventPause)
      if (index == midway) pause(mode.midwayPause)
      write(event.encoded())
      flush()
    }
    pause(mode.lingerPause)
  }
}

internal suspend fun ApplicationCall.respondFailure(format: ApiFormat, failure: Failure) {
  failure.kind.retryAfterSeconds?.let { response.header(HttpHeaders.RetryAfter, it) }
  respondJson(format.error(failure), failure.kind.status)
}

internal suspend fun ApplicationCall.respondJson(json: String, status: HttpStatusCode) =
  respondText(json, ContentType.Application.Json, status)
