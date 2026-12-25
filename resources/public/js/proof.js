// Proof of work for auto-core.web.middleware.rate-limits (socle:REQ-SEC-018). fetchWithProof(url, init) is fetch,
// plus: a request sent near a limit is answered by a challenge, computed by proof-solver.js and sent again, once.
// The solver is loaded at the first request only: a page read without sending anything does not load it
// (socle:REQ-SOB-004). It is looked for beside this file; when it cannot be loaded, the request goes without proof.
// Both are copied into each site by `bb copy` (ext_src.edn): change them in auto-core.
window.fetchWithProof = function (url, init) {
  return import("./proof-solver.js")
    .then(
      m => m.fetchWithProof,
      () => fetch,
    )
    .then(send => send(url, init));
};
