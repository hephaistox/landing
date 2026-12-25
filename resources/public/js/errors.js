// Reports the JavaScript errors of this page to the site, anonymously (socle:REQ-JRW-004): the page's path
// and the error's message, nothing about the visitor. Copied into each site by `bb copy` (ext_src.edn):
// change it in auto-core.
//
// Loaded first, in <head>, so it sees the errors of the other scripts:
//   <script src="/js/errors.js" data-endpoint="/js-error" data-per-page="3"></script>
// data-endpoint, where the errors go, "/js-error" by default; data-per-page, how many a page sends at most,
// 3 by default. Sent as the browser can (sendBeacon, which does not delay the page); reporting never breaks the page.
(function () {
  const { endpoint = "/js-error", perPage = "" } = (document.currentScript || {}).dataset || {};
  let left = /^\d+$/.test(perPage) ? Number(perPage) : 3;
  function report(e) {
    if (left-- <= 0) return;
    const text = e.type === "error" ? e.message : "Unhandled rejection: " + ((e.reason || {}).message || e.reason);
    const body = JSON.stringify({ page: location.pathname, message: String(text || "").slice(0, 200) });
    navigator.sendBeacon(endpoint, new Blob([body], { type: "text/plain" }));
  }
  addEventListener("error", report);
  addEventListener("unhandledrejection", report);
})();
