// Reports the JavaScript errors of this page to the site, anonymously (REQ-JRW-004): the page's path and
// the error's message, nothing about the visitor. At most 3 per page, sent as the browser can (sendBeacon,
// which does not delay the page). Loaded first, in <head>, so it sees the errors of the other scripts.
(function () {
  var sent = 0;
  function report(message) {
    if (sent >= 3 || !navigator.sendBeacon) return;
    sent++;
    try {
      var body = JSON.stringify({ page: location.pathname, message: String(message || "").slice(0, 200) });
      navigator.sendBeacon("/js-error", new Blob([body], { type: "text/plain" }));
    } catch (e) { /* reporting must never break the page */ }
  }
  window.addEventListener("error", function (e) { report(e.message); });
  window.addEventListener("unhandledrejection", function (e) {
    var r = e.reason;
    report("Unhandled rejection: " + (r && r.message ? r.message : r));
  });
})();
