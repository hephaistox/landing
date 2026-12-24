// The left menu.
// - Marks the current page: its link gets aria-current="page".
// - On a small screen the menu is hidden behind « Open the menu ». Without JavaScript, that link and
//   « Close the menu » are anchors (#menu-sidebar shows the menu through :target, # hides it). Here they
//   act as buttons: Enter or Space toggles the menu, aria-expanded says its state, Escape closes it,
//   and the focus moves into the menu and back. A click or a tap outside the open menu closes it.
// The script is loaded right after the menu, before the page's header that holds « Open the menu »:
// it waits for the whole page, or it would not find that link.
(function () {
  function initMenu() {
    var here = location.pathname;
    var menu = document.getElementById("menu-sidebar");
    if (!menu) return;
    menu.querySelectorAll("a[href]").forEach(function (a) {
      if (new URL(a.getAttribute("href"), location.href).pathname === here) {
        a.setAttribute("aria-current", "page");
      }
    });
    var openers = document.querySelectorAll(".menu-open");
    var closer = menu.querySelector(".menu-close");
    function isOpen() {
      return menu.style.display === "block" || location.hash === "#menu-sidebar";
    }
    function set(open) {
      // Closed, the menu falls back to its stylesheet (shown on a large screen). An address that still
      // ends with #menu-sidebar (opened before this script ran) loses it, or its :target rule would keep
      // the menu open.
      if (!open && location.hash === "#menu-sidebar") {
        history.replaceState(null, "", location.pathname + location.search);
      }
      menu.style.display = open ? "block" : "";
      openers.forEach(function (b) {
        b.setAttribute("aria-expanded", String(open));
      });
    }
    function asButton(el, action) {
      el.setAttribute("role", "button");
      el.addEventListener("click", function (e) {
        e.preventDefault();
        action();
      });
      el.addEventListener("keydown", function (e) {
        if (e.key === " ") {
          e.preventDefault();
          action();
        }
      });
    }
    openers.forEach(function (b) {
      asButton(b, function () {
        set(true);
        var first = menu.querySelector("a[href]:not(.menu-close)");
        if (first) first.focus();
      });
    });
    if (closer) {
      asButton(closer, function () {
        set(false);
        if (openers[0]) openers[0].focus();
      });
    }
    document.addEventListener("keydown", function (e) {
      if (e.key === "Escape" && isOpen()) {
        set(false);
        if (openers[0]) openers[0].focus();
      }
    });
    // Only where the menu covers the page (small screen): on a large screen it is always shown.
    document.addEventListener("click", function (e) {
      if (!isOpen() || menu.contains(e.target)) return;
      if (Array.from(openers).some(opener => opener.contains(e.target))) return;
      if (getComputedStyle(openers[0] || menu).display === "none") return;
      set(false);
    });
  }
  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", initMenu);
  } else {
    initMenu();
  }
})();
