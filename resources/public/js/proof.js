// Proof of work for auto-web.middleware.rate-limits (socle REQ-SEC-018). A source close to one of its
// limits is asked, before each request, to find a nonce whose SHA-256 of "challenge:nonce" starts with
// `difficulty` zero bits: about a second for a person, a real cost for a burst. Copied into each site by
// `bb copy` (ext_src.edn): change it in auto-web.
//
// fetchWithProof(url, init) is fetch, plus: it says it can compute (X-Proof-Capable), and when the server
// answers 428 with a challenge, it computes the proof and sends the request again, once.
(function () {
  function zeroBits(bytes) {
    var n = 0;
    for (var i = 0; i < bytes.length; i++) {
      if (bytes[i] === 0) { n += 8; continue; }
      return n + Math.clz32(bytes[i]) - 24;
    }
    return n;
  }

  async function solve(challenge, difficulty) {
    var enc = new TextEncoder();
    for (var nonce = 0; ; nonce++) {
      var digest = await crypto.subtle.digest("SHA-256", enc.encode(challenge + ":" + nonce));
      if (zeroBits(new Uint8Array(digest)) >= difficulty) return challenge + ":" + nonce;
    }
  }

  function withHeader(init, name, value) {
    var headers = new Headers((init && init.headers) || {});
    headers.set(name, value);
    return Object.assign({}, init || {}, {headers: headers});
  }

  window.fetchWithProof = async function (url, init) {
    // A body that is a stream cannot be sent twice; the forms send URLSearchParams or strings.
    var first = withHeader(init, "X-Proof-Capable", "1");
    var res = await fetch(url, first);
    if (res.status !== 428 || !(window.crypto && crypto.subtle)) return res;
    var c = await res.json();
    var proof = await solve(c.challenge, c.difficulty);
    return fetch(url, withHeader(first, "X-Proof", proof));
  };
})();
