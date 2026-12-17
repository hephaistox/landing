// Printable mode (socle:REQ-IMP-001, socle:REQ-IMP-003): a button at the end of the page shows only its content,
// laid out as for printing (css/print.css, class `printable` on <html>); a button at the top, never
// printed, brings the page back. Without JavaScript neither button appears, and printing still uses the
// printable layout.
(function () {
  var fr = document.documentElement.lang === "fr";
  var enter = document.createElement("button");
  enter.type = "button";
  enter.className = "print-toggle";
  enter.textContent = fr ? "Version imprimable" : "Printable version";
  var exit = document.createElement("button");
  exit.type = "button";
  exit.className = "print-exit";
  exit.textContent = fr ? "Quitter la version imprimable" : "Leave the printable version";
  enter.addEventListener("click", function () {
    document.documentElement.classList.add("printable");
    exit.focus();
  });
  exit.addEventListener("click", function () {
    document.documentElement.classList.remove("printable");
    enter.focus();
  });
  document.body.insertBefore(exit, document.body.firstChild);
  var footer = document.querySelector("footer");
  (footer || document.body).appendChild(enter);
})();
