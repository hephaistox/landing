// Display mode (socle:REQ-AFF-001, socle:REQ-AFF-002): automatic (the system's), light or dark. Loaded in <head>,
// before the page is drawn, so a chosen mode never flashes the other one. A choice other than automatic
// is kept in the `theme` preference cookie; automatic keeps none and removes it (socle:REQ-TRC-002, socle:REQ-TRC-003).
(function () {
  var m = document.cookie.match(/(?:^|;\s*)theme=(light|dark)(?:;|$)/);
  if (m) document.documentElement.setAttribute("data-theme", m[1]);

  function choose(mode) {
    if (mode === "light" || mode === "dark") {
      document.documentElement.setAttribute("data-theme", mode);
      document.cookie = "theme=" + mode + "; path=/; max-age=31536000; SameSite=Lax; Secure";
    } else {
      document.documentElement.removeAttribute("data-theme");
      document.cookie = "theme=; path=/; max-age=0; SameSite=Lax; Secure";
    }
  }

  // The choice sits next to the language links, or before the content of a page without them: a list of
  // three, automatic first.
  document.addEventListener("DOMContentLoaded", function () {
    var langs = document.querySelectorAll("a[data-lang]");
    var fr = document.documentElement.lang === "fr";
    var labels = fr ? ["Mode d'affichage", "Automatique", "Clair", "Sombre"]
                    : ["Display mode", "Automatic", "Light", "Dark"];
    var select = document.createElement("select");
    select.className = "w3-right theme-choice";
    select.setAttribute("aria-label", labels[0]);
    [["auto", labels[1]], ["light", labels[2]], ["dark", labels[3]]].forEach(function (o) {
      var opt = document.createElement("option");
      opt.value = o[0];
      opt.textContent = o[1];
      select.appendChild(opt);
    });
    select.value = m ? m[1] : "auto";
    select.addEventListener("change", function () { choose(select.value); });
    var last = langs[langs.length - 1];
    var main = document.querySelector("main, [role=main]");
    if (last) last.parentNode.insertBefore(select, last.nextSibling);
    else if (main) main.parentNode.insertBefore(select, main);
    else document.body.appendChild(select);
  });
})();
