// The left menu.
// - Marks the current page: its link gets aria-current="page".
// - On a small screen the menu is hidden behind « Open the menu ». Without JavaScript, that link and
//   « Close the menu » are anchors (#menu-sidebar shows the menu through :target, # hides it). Here they
//   act as buttons: Enter or Space toggles the menu, aria-expanded says its state, Escape closes it,
//   and the focus moves into the menu and back.
(function () {
  var here = location.pathname;
  var menu = document.getElementById('menu-sidebar');
  if (!menu) return;
  menu.querySelectorAll('a[href]').forEach(function (a) {
    if (new URL(a.getAttribute('href'), location.href).pathname === here) {
      a.setAttribute('aria-current', 'page');
    }
  });
  var openers = document.querySelectorAll('.menu-open');
  var closer = menu.querySelector('.menu-close');
  function set(open) {
    // Closed, the menu falls back to its stylesheet (shown on a large screen) — unless the address
    // still ends with #menu-sidebar, whose :target rule would keep it open.
    menu.style.display = open ? 'block' : (location.hash === '#menu-sidebar' ? 'none' : '');
    openers.forEach(function (b) { b.setAttribute('aria-expanded', String(open)); });
  }
  function asButton(el, action) {
    el.setAttribute('role', 'button');
    el.addEventListener('click', function (e) { e.preventDefault(); action(); });
    el.addEventListener('keydown', function (e) {
      if (e.key === ' ') { e.preventDefault(); action(); }
    });
  }
  openers.forEach(function (b) {
    asButton(b, function () {
      set(true);
      var first = menu.querySelector('a[href]:not(.menu-close)');
      if (first) first.focus();
    });
  });
  if (closer) {
    asButton(closer, function () {
      set(false);
      if (openers[0]) openers[0].focus();
    });
  }
  document.addEventListener('keydown', function (e) {
    if (e.key === 'Escape' && menu.style.display === 'block') {
      set(false);
      if (openers[0]) openers[0].focus();
    }
  });
})();
