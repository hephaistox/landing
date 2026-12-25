// What proof.js loads at the first request it sends (socle:REQ-SEC-018). A source close to one of its limits is
// asked, before each request, to find a nonce whose SHA-256 of "challenge:nonce" starts with `difficulty` zero
// bits: about a second for a person, a real cost for a burst. Copied into each site by `bb copy` (ext_src.edn):
// change it in auto-core.
function zeroBits(bytes) {
  let n = 0;
  for (const byte of bytes) {
    if (byte !== 0) return n + Math.clz32(byte) - 24;
    n += 8;
  }
  return n;
}

async function solve(challenge, difficulty) {
  const enc = new TextEncoder();
  for (let nonce = 0; ; nonce++) {
    const digest = await crypto.subtle.digest("SHA-256", enc.encode(challenge + ":" + nonce));
    if (zeroBits(new Uint8Array(digest)) >= difficulty) return challenge + ":" + nonce;
  }
}

function withHeader(init, name, value) {
  const headers = new Headers((init && init.headers) || {});
  headers.set(name, value);
  return Object.assign({}, init || {}, { headers: headers });
}

// fetch, plus: it says it can compute (X-Proof-Capable), and when the server answers 428 with a challenge, it
// computes the proof and sends the request again, once. A browser that cannot compute (crypto.subtle is missing
// out of https) does not say it can: it is delayed, never challenged. A body that is a stream cannot be sent
// twice; the forms send URLSearchParams or strings.
export async function fetchWithProof(url, init) {
  if (!(window.crypto && crypto.subtle)) return fetch(url, init);
  const first = withHeader(init, "X-Proof-Capable", "1");
  const res = await fetch(url, first);
  if (res.status !== 428) return res;
  const c = await res.json();
  return fetch(url, withHeader(first, "X-Proof", await solve(c.challenge, c.difficulty)));
}
