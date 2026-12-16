// Reports the JavaScript errors of this page to the site, anonymously (socle REQ-JRW-004): the page's path
// and the error's message, nothing about the visitor. Copied into each site by `bb copy` (ext_src.edn):
// change it in auto-web.
//
// Loaded first, in <head>, so it sees the errors of the other scripts:
//   <script src="/js/errors.js" data-endpoint="/js-error" data-per-page="3"></script>
// data-endpoint, where the errors go, "/js-error" by default; data-per-page, how many a page sends at most,
// 3 by default. Sent as the browser can (sendBeacon, which does not delay the page).
(function () {
  var script = document.currentScript;
  var endpoint = (script && script.getAttribute("data-endpoint")) || "/js-error";
  var set = script && /^\d+$/.exec(script.getAttribute("data-per-page") || "");
  var max = set ? Number(set[0]) : 3;
  var sent = 0;
  function report(message) {
    if (sent >= max || !navigator.sendBeacon) return;
    sent++;
    try {
      var body = JSON.stringify({ page: location.pathname, message: String(message || "").slice(0, 200) });
      navigator.sendBeacon(endpoint, new Blob([body], { type: "text/plain" }));
    } catch (e) { /* reporting must never break the page */ }
  }
  window.addEventListener("error", function (e) { report(e.message); });
  window.addEventListener("unhandledrejection", function (e) {
    var r = e.reason;
    report("Unhandled rejection: " + (r && r.message ? r.message : r));
  });
})();
