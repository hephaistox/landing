// The menu of a site, folded behind a button on a small screen (auto-core:REQ-OUT-013). Copied into each site by
// `bb copy` (ext_src.edn): change it in auto-core.
//
//   <button type="button" data-menu aria-expanded="false" aria-controls="nav" aria-label="Menu">…</button>
//   <nav id="nav">…</nav>
//   <script src="/menu.js" defer></script>
//
// The script only keeps aria-expanded, which tells screen readers the state; the style of the site follows it:
//   button[aria-expanded="false"] + nav { display: none }     on a small screen only
// The menu closes on the choice of a link, on Escape, which gives the focus back to the button, and on a click or a tap
// outside. Without JavaScript, the site shows its menu (socle:REQ-SOB-001).
for (const button of document.querySelectorAll("button[data-menu]")) {
  const menu = document.getElementById(button.getAttribute("aria-controls"));
  const isOpen = () => button.getAttribute("aria-expanded") === "true";
  const set = open => button.setAttribute("aria-expanded", String(open));
  button.addEventListener("click", () => set(!isOpen()));
  menu.addEventListener("click", e => {
    if (e.target.closest("a")) set(false);
  });
  document.addEventListener("keydown", e => {
    if (e.key !== "Escape" || !isOpen()) return;
    set(false);
    button.focus();
  });
  // Not click: Safari on iPhone sends none for a tap on plain text. A scroll sends no pointerup.
  document.addEventListener("pointerup", e => {
    if (!menu.contains(e.target) && !button.contains(e.target)) set(false);
  });
}
