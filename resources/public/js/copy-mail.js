// Copy of an e-mail address: each button[data-copy] beside a mailto link puts the address in the
// clipboard, for a visitor whose device opens no mail program. The address stays written in the page,
// selectable by hand. Without JavaScript, or without clipboard access, the buttons stay hidden.
(function () {
  if (!navigator.clipboard || !window.isSecureContext) return;
  var fr = document.documentElement.lang === "fr";
  var status = document.createElement("span");
  status.className = "sr-only";
  status.setAttribute("role", "status");
  document.body.appendChild(status);
  document.querySelectorAll("button[data-copy]").forEach(function (button) {
    var label = button.textContent;
    button.hidden = false;
    button.addEventListener("click", function () {
      navigator.clipboard.writeText(button.getAttribute("data-copy")).then(function () {
        button.textContent = fr ? "Adresse copiée" : "Address copied";
        status.textContent = fr ? "Adresse copiée" : "Address copied";
        setTimeout(function () {
          button.textContent = label;
          status.textContent = "";
        }, 2500);
      });
    });
  });
})();
