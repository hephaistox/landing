// Reports the JavaScript errors of this page to the site, anonymously (REQ-JRW-004): the page's path and
// the error's message, nothing about the visitor. At most 3 per page (js-errors-per-page, set by the server
// in <meta name="landing-settings">), sent as the browser can (sendBeacon, which does not delay the page).
// Loaded first, in <head>, so it sees the errors of the other scripts.
(function () {
  var sent = 0;
  var meta = document.querySelector('meta[name="landing-settings"]');
  var set = meta && /(?:^|;\s*)js-errors-per-page=(\d+)/.exec(meta.content);
  var max = set ? Number(set[1]) : 3;
  function report(message) {
    if (sent >= max || !navigator.sendBeacon) return;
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
