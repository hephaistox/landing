// The language a visitor gets without a cookie: the first of fr/en in the browser's languages (what
// it sends as Accept-Language), else fr — the same rule as the server's `landing.language/pick-lang`.
function defaultLang() {
  var langs = (navigator.languages && navigator.languages.length)
    ? navigator.languages
    : [navigator.language || ""];
  var m = langs.join(",").match(/\b(fr|en)\b/i);
  return m ? m[1].toLowerCase() : "fr";
}

// Choosing a language stores it in the `lang` cookie only when it differs from that default: a
// visitor who keeps the default gets no cookie, and an existing one is removed.
function switchLang(target) {
  if (target === defaultLang()) {
    document.cookie = "lang=; path=/; max-age=0; SameSite=Lax; Secure";
  } else {
    document.cookie = "lang=" + target + "; path=/; max-age=31536000; SameSite=Lax; Secure";
  }
  var p = location.pathname;
  if (/^\/(fr|en)(\/|$)/.test(p)) {
    location.href = p.replace(/^\/(fr|en)/, "/" + target) + location.search + location.hash;
  } else {
    location.href = "/" + target + "/index.html";
  }
}

// A language link carries its language in data-lang; its href, followed when JavaScript is off, already
// points at the page in that language. No inline handler: the CSP forbids them (socle:REQ-SWB-005).
document.addEventListener("click", function (e) {
  var a = e.target.closest && e.target.closest("a[data-lang]");
  if (!a) return;
  e.preventDefault();
  switchLang(a.getAttribute("data-lang"));
});
