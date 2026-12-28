// The printable version of a page (socle:REQ-IMP-001 to socle:REQ-IMP-003, auto-core:REQ-OUT-014). Copied into each site
// by `bb copy` (ext_src.edn): change it in auto-core.
//
//   <link rel="stylesheet" href="/print.css" media="print" data-printable>
//   <button type="button" data-print-exit hidden>Leave the printable version</button>      at the top of the page
//   <button type="button" data-print hidden>Printable version</button>
//   <script src="/printable.js" defer></script>
//
// The style sheet of the site, read by the printer alone, is applied to the screen too until the visitor leaves, by the
// button or by Escape: its rules are written once. It hides the buttons on paper:
//   @media print { [data-print-exit] { display: none !important } }
// A site that gives a display to its buttons leaves out the hidden ones: button:not([hidden]).
// Without JavaScript the buttons stay hidden, and printing still uses the style sheet.
{
  const sheet = document.querySelector("link[data-printable]");
  const enter = document.querySelector("[data-print]");
  const exit = document.querySelector("[data-print-exit]");
  const set = printable => {
    sheet.media = printable ? "all" : "print";
    exit.hidden = !printable;
    if (printable) scrollTo(0, 0);
    (printable ? exit : enter).focus();
  };
  enter.addEventListener("click", () => set(true));
  exit.addEventListener("click", () => set(false));
  document.addEventListener("keydown", e => {
    if (e.key === "Escape" && !exit.hidden) set(false);
  });
  enter.hidden = false;
}
