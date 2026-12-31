// Bouton de partage : chaque button[data-share] partage l'adresse racine du site ("/"), qui
// redirige le lecteur vers sa langue (cookie -> Accept-Language -> fr). On utilise l'API Web Share
// quand elle existe (surtout mobile), sinon on copie le lien dans le presse-papier. Le lien partage
// est donc toujours la racine, jamais une page prefixee par une langue : celui qui l'ouvre arrive
// dans sa propre langue. Sans JavaScript, ou sans partage ni presse-papier, les boutons restent caches.
(function () {
  var canShare = typeof navigator.share === "function";
  var canCopy = navigator.clipboard && window.isSecureContext;
  if (!canShare && !canCopy) return;
  var COPIED = { fr: "Lien copié", en: "Link copied", pl: "Link skopiowany" };
  var copied = COPIED[document.documentElement.lang] || COPIED.fr;
  var url = location.origin + "/";
  var status = document.createElement("span");
  status.className = "sr-only";
  status.setAttribute("role", "status");
  document.body.appendChild(status);
  document.querySelectorAll("button[data-share]").forEach(function (button) {
    var label = button.textContent;
    button.hidden = false;
    button.addEventListener("click", function () {
      if (canShare) {
        navigator.share({ title: document.title, url: url }).catch(function () {});
        return;
      }
      navigator.clipboard.writeText(url).then(function () {
        button.textContent = copied;
        status.textContent = copied;
        setTimeout(function () {
          button.textContent = label;
          status.textContent = "";
        }, 2500);
      });
    });
  });
})();
