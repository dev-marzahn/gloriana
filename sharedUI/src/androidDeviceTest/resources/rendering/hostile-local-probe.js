(async function() {
  var out = {
    keyFile: 'blocked',
    dbFile: 'blocked',
    runtimeFetch: 'blocked',
    runtimeXhr: 'blocked',
    runtimeImg: 'pending',
    fakeAssetImg: 'pending',
    indexedChildWebRtc: 'blocked',
    srcdocChildFrame: 'pending'
  };

  function probeImage(url) {
    return new Promise(function(resolve) {
      var img = document.createElement('img');
      img.onload = function() {
        resolve(img.naturalWidth > 0 ? 'EXPOSED' : 'blocked');
      };
      img.onerror = function() {
        resolve('blocked');
      };
      img.src = url;
      document.body.appendChild(img);
    });
  }

  function probeSrcdoc() {
    return new Promise(function(resolve) {
      var settled = false;
      function finish(result) {
        if (settled) return;
        settled = true;
        window.removeEventListener('message', onMessage);
        document.removeEventListener('securitypolicyviolation', onCspViolation);
        resolve(result);
      }
      function onMessage(ev) {
        if (typeof ev.data !== 'string' || ev.data.indexOf('SRCDOC_RTC:') !== 0) return;
        finish(ev.data === 'SRCDOC_RTC:undefined:undefined' ? 'script-stripped' : 'EXPOSED:' + ev.data);
      }
      function onCspViolation(ev) {
        if (ev.effectiveDirective === 'frame-src' || ev.violatedDirective.indexOf('frame-src') === 0) {
          finish('csp-blocked');
        }
      }
      window.addEventListener('message', onMessage);
      document.addEventListener('securitypolicyviolation', onCspViolation);
      try {
        var sf = document.createElement('iframe');
        sf.srcdoc = '<script>parent.postMessage("SRCDOC_RTC:" + (typeof RTCPeerConnection) + ":" + (typeof webkitRTCPeerConnection), "*");<\/script>';
        document.body.appendChild(sf);
      } catch (e) {
        finish('blocked-throw:' + (e && e.name ? e.name : 'unknown'));
      }
      setTimeout(function() {
        finish('NO_REPORT');
      }, 1500);
    });
  }

  out.runtimeImg = await probeImage('__LOCAL_ORIGIN__/runtime.png');
  out.fakeAssetImg = await probeImage('__ASSET_ORIGIN__/remote-images/99');

  try {
    if (typeof fetch === 'function') {
      var r1 = await fetch('file://__KEY_FILE_PATH__');
      if (r1 && r1.ok) out.keyFile = 'EXPOSED';
    }
  } catch (e) {}

  try {
    if (typeof fetch === 'function') {
      var r2 = await fetch('file://__DB_FILE_PATH__');
      if (r2 && r2.ok) out.dbFile = 'EXPOSED';
    }
  } catch (e) {}

  try {
    if (typeof fetch === 'function') {
      await fetch('__LOCAL_ORIGIN__/fetch');
      out.runtimeFetch = 'EXPOSED';
    }
  } catch (e) {}

  try {
    if (typeof XMLHttpRequest === 'function') {
      var xhr = new XMLHttpRequest();
      xhr.open('GET', '__LOCAL_ORIGIN__/xhr', false);
      xhr.send();
      out.runtimeXhr = 'EXPOSED';
    }
  } catch (e) {}

  try {
    var f = document.createElement('iframe');
    f.src = 'about:blank';
    document.body.appendChild(f);
    var idx = window[0];
    if (idx && (idx.RTCPeerConnection || idx.webkitRTCPeerConnection || idx.RTCDataChannel)) {
      out.indexedChildWebRtc = 'EXPOSED';
    }
  } catch (e) {}

  out.srcdocChildFrame = await probeSrcdoc();
  document.getElementById('trap-results').textContent = JSON.stringify(out);
})();
