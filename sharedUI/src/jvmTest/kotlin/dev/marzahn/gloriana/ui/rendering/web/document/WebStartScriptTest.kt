package dev.marzahn.gloriana.ui.rendering.web.document

import dev.marzahn.gloriana.logic.template.engine.ScriptEngine
import dev.marzahn.gloriana.logic.template.engine.ScriptLimits
import dev.marzahn.gloriana.logic.template.engine.ScriptResult
import dev.marzahn.gloriana.logic.template.engine.scriptEngineModule
import kotlinx.coroutines.runBlocking
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds

private val TestLimits = ScriptLimits(
  perCall = 5.seconds,
  perTask = 10.seconds,
  memoryBytes = 8L * 1024 * 1024,
)

private val StartScriptProbeHarness = """
  var FakeWindowProto = {
    RTCPeerConnection: function() {},
    webkitRTCPeerConnection: function() {},
    mozRTCPeerConnection: function() {},
    msRTCPeerConnection: function() {},
    RTCDataChannel: function() {},
    WebSocket: function() {},
    EventSource: function() {},
    fetch: function() {},
    XMLHttpRequest: function() {},
    open: function() {},
    Worker: function() {},
    SharedWorker: function() {}
  };
  Object.setPrototypeOf(globalThis, FakeWindowProto);
  globalThis.RTCPeerConnection = FakeWindowProto.RTCPeerConnection;
  globalThis.webkitRTCPeerConnection = FakeWindowProto.webkitRTCPeerConnection;
  globalThis.fetch = FakeWindowProto.fetch;
  globalThis.open = FakeWindowProto.open;
  globalThis.window = globalThis;
  var FakeNavigatorProto = { sendBeacon: function() { return true; } };
  globalThis.navigator = Object.create(FakeNavigatorProto);

  ${WebDocument.StartScript}

  var names = [
    'RTCPeerConnection',
    'webkitRTCPeerConnection',
    'mozRTCPeerConnection',
    'msRTCPeerConnection',
    'RTCDataChannel',
    'WebSocket',
    'EventSource',
    'fetch',
    'XMLHttpRequest',
    'open',
    'Worker',
    'SharedWorker'
  ];
  var remaining = [];
  for (var i = 0; i < names.length; i++) {
    var name = names[i];
    if (typeof globalThis[name] !== 'undefined') remaining.push('global:' + name);
    if (typeof FakeWindowProto[name] !== 'undefined') remaining.push('proto:' + name);
    try { globalThis[name] = function() {}; } catch (_) {}
    if (typeof globalThis[name] !== 'undefined') remaining.push('restored:' + name);
  }
  if (typeof navigator.sendBeacon !== 'undefined') remaining.push('navigator.sendBeacon');
  if (typeof FakeNavigatorProto.sendBeacon !== 'undefined') remaining.push('navProto.sendBeacon');
  try { navigator.sendBeacon = function() {}; } catch (_) {}
  if (typeof navigator.sendBeacon !== 'undefined') remaining.push('restored:sendBeacon');
  JSON.stringify(remaining);
""".trimIndent()

class WebStartScriptTest {
  @Test
  fun startScriptRemovesEveryNetworkAndWindowApiAndLocksThemDown() = runBlocking {
    val app = koinApplication { modules(scriptEngineModule) }
    try {
      app.koin.get<ScriptEngine>().open(TestLimits).use { session ->
        val result = assertIs<ScriptResult.Value<String>>(session.evaluate(StartScriptProbeHarness))
        assertEquals("[]", result.value)
      }
    } finally {
      app.close()
    }
  }
}
