// Loads a third-party video only when the visitor asks for it: until the click, the page
// contacts no video provider. Each placeholder carries the iframe source in data-src and its title in
// data-title. The player takes the place of the button and its keyboard focus (socle:REQ-AFF-009); its size
// comes from css/custom.css (.video-slot). Without JavaScript the placeholder stays hidden, its button would
// do nothing: the link under it leads to the video (socle:REQ-SOB-001).
(function () {
  document.querySelectorAll("[data-video-consent]").forEach(function (box) {
    box.hidden = false;
    box.querySelector("button").addEventListener("click", function () {
      var iframe = document.createElement("iframe");
      iframe.src =
        box.getAttribute("data-src") + (box.getAttribute("data-src").indexOf("?") < 0 ? "?" : "&") + "autoplay=1";
      iframe.title = box.getAttribute("data-title");
      iframe.allow =
        "accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share";
      iframe.allowFullscreen = true;
      iframe.referrerPolicy = "strict-origin-when-cross-origin";
      box.replaceChildren(iframe);
      iframe.focus();
    });
  });
})();
