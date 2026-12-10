package dev.marzahn.gloriana.ui.rendering.web.document

internal val WEB_START_SCRIPT: String = """
  (function() {
    'use strict';
    function remove(target, name) {
      if (!target) return;
      try {
        Object.defineProperty(target, name, {
          value: undefined,
          writable: false,
          configurable: false,
          enumerable: false
        });
      } catch (_) {
        try {
          delete target[name];
        } catch (_) {}
      }
    }
    var root = typeof globalThis !== 'undefined' ? globalThis : window;
    var globals = [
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
    var rootProto = Object.getPrototypeOf(root);
    for (var i = 0; i < globals.length; i++) {
      remove(root, globals[i]);
      if (rootProto && rootProto !== Object.prototype) {
        remove(rootProto, globals[i]);
      }
    }
    if (typeof navigator !== 'undefined' && navigator) {
      remove(navigator, 'sendBeacon');
      var navProto = Object.getPrototypeOf(navigator);
      if (navProto && navProto !== Object.prototype) {
        remove(navProto, 'sendBeacon');
      }
    }
  })();
""".trimIndent()
