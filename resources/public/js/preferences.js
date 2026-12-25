// The lists of auto-core.web.http-request.preferences without their button: a display mode is applied at once and sent to the
// server, which keeps it; a language leads to the same page in that language (socle:REQ-AFF-001, socle:REQ-TRC-002).
// Without JavaScript, the button of the form does both. Copied into each site by `bb copy` (ext_src.edn): change it in
// auto-core.
for (const form of document.querySelectorAll("form.preferences")) {
  const root = document.documentElement;
  form.addEventListener("change", ({ target: { name, value } }) => {
    if (name === "lang") return form.submit();
    root.dataset.theme = value;
    if (value === "auto") delete root.dataset.theme;
    fetch(form.action, { method: "POST", body: new URLSearchParams(new FormData(form)), redirect: "manual" });
  });
}
