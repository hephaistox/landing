(function () {
  var form = document.getElementById("contact-form");
  if (!form) return;
  var status = document.getElementById("contact-status");
  var submit = form.querySelector("button[type=submit]");

  // The words of the page's language, French when it has none here.
  function inPageLanguage(texts) {
    return texts[document.documentElement.lang] || texts.fr;
  }
  var STRINGS = inPageLanguage({
    en: {
      sending: "Sending…",
      success: "Thanks — we'll get back to you shortly.",
      error: "Something went wrong. Please try again or email us directly.",
      invalid: "Please correct the fields marked below.",
      stale: "This page is out of date. Reload it: what you typed is kept.",
      reload: "Reload the page",
      restored: "What you typed was kept: check it, then send your message.",
      tooMany: "Too many messages in a short time. Please wait a few seconds and try again.",
    },
    fr: {
      sending: "Envoi…",
      success: "Merci — nous vous recontacterons rapidement.",
      error: "Une erreur est survenue. Réessayez ou écrivez-nous par email.",
      invalid: "Corrigez les champs signalés ci-dessous.",
      stale: "Cette page est périmée. Rechargez-la : votre saisie est conservée.",
      reload: "Recharger la page",
      restored: "Votre saisie a été conservée : vérifiez-la, puis envoyez votre message.",
      tooMany: "Trop d'envois en peu de temps. Attendez quelques secondes et réessayez.",
    },
    pl: {
      sending: "Wysyłanie…",
      success: "Dziękujemy — wkrótce się z Tobą skontaktujemy.",
      error: "Wystąpił błąd. Spróbuj ponownie lub napisz do nas e-mail.",
      invalid: "Popraw pola wskazane poniżej.",
      stale: "Ta strona jest nieaktualna. Wczytaj ją ponownie: wpisane dane zostaną zachowane.",
      reload: "Wczytaj stronę ponownie",
      restored: "Wpisane dane zostały zachowane: sprawdź je, a następnie wyślij wiadomość.",
      tooMany: "Zbyt wiele wiadomości w krótkim czasie. Odczekaj kilka sekund i spróbuj ponownie.",
    },
  });

  // One message per field, shown under it and read with it (aria-describedby), until corrected.
  var FIELD_ERRORS = inPageLanguage({
    en: {
      company: "Enter the name of your company.",
      firstname: "Enter your first name.",
      name: "Enter your last name.",
      mail: "Enter a valid email address, for example name@example.com.",
      phone: "Enter 0 and 9 digits, or + with your country code and number, without spaces.",
      message: "Your message is too long: 2,000 characters at most.",
    },
    fr: {
      company: "Indiquez le nom de votre entreprise.",
      firstname: "Indiquez votre prénom.",
      name: "Indiquez votre nom.",
      mail: "Indiquez une adresse e-mail valide, par exemple nom@exemple.fr.",
      phone: "Indiquez 0 et 9 chiffres, ou + suivi de l'indicatif du pays et du numéro, sans espace.",
      message: "Votre message est trop long : 2000 caractères au plus.",
    },
    pl: {
      company: "Podaj nazwę swojej firmy.",
      firstname: "Podaj swoje imię.",
      name: "Podaj swoje nazwisko.",
      mail: "Podaj prawidłowy adres e-mail, na przykład imie@example.com.",
      phone: "Podaj + z numerem kierunkowym kraju i numerem, bez spacji, albo 0 i 9 cyfr.",
      message: "Wiadomość jest za długa: najwyżej 2000 znaków.",
    },
  });

  function fieldError(name, message) {
    var input = form.elements[name];
    var slot = document.getElementById("cf-" + name + "-error");
    if (!input || !slot) return false;
    slot.textContent = message || "";
    if (message) input.setAttribute("aria-invalid", "true");
    else input.removeAttribute("aria-invalid");
    return true;
  }

  function clearErrors() {
    Object.keys(FIELD_ERRORS).forEach(function (name) {
      fieldError(name, "");
    });
  }

  // With JS, this script shows its own lasting messages instead of the browser's passing bubbles.
  form.noValidate = true;
  Object.keys(FIELD_ERRORS).forEach(function (name) {
    var input = form.elements[name];
    if (input)
      input.addEventListener("input", function () {
        if (input.validity.valid) fieldError(name, "");
      });
  });

  // One key per submission, sent with each of its attempts: the server stores a submission once even
  // when an attempt it answered is retried because the answer was lost (socle:REQ-CMP-007).
  var keyField = document.createElement("input");
  keyField.type = "hidden";
  keyField.name = "key";
  form.appendChild(keyField);
  function newKey() {
    keyField.value = window.crypto && crypto.randomUUID ? crypto.randomUUID() : "";
    keyField.disabled = !keyField.value;
  }
  newKey();

  function showStatus(text, cls) {
    if (!status) return;
    status.textContent = text;
    status.className = cls;
  }

  // A stale page is reloaded without losing what was typed (socle:REQ-CMP-006): the fields are kept in this
  // tab's sessionStorage, given back after the reload, then forgotten.
  var DRAFT = "contact-draft";
  function saveDraft() {
    var draft = {};
    Object.keys(FIELD_ERRORS).forEach(function (name) {
      if (form.elements[name]) draft[name] = form.elements[name].value;
    });
    try {
      sessionStorage.setItem(DRAFT, JSON.stringify(draft));
    } catch {
      /* storage refused */
    }
  }
  function restoreDraft() {
    var draft = null;
    try {
      draft = JSON.parse(sessionStorage.getItem(DRAFT) || "null");
      sessionStorage.removeItem(DRAFT);
    } catch {
      draft = null;
    }
    if (!draft) return;
    Object.keys(FIELD_ERRORS).forEach(function (name) {
      if (form.elements[name] && typeof draft[name] === "string") form.elements[name].value = draft[name];
    });
    showStatus(STRINGS.restored, "w3-text-grey");
  }
  function showStale() {
    showStatus(STRINGS.stale + " ", "w3-text-red");
    var reload = document.createElement("button");
    reload.type = "button";
    reload.className = "w3-button w3-small w3-border";
    reload.textContent = STRINGS.reload;
    reload.addEventListener("click", function () {
      saveDraft();
      location.reload();
    });
    status.appendChild(reload);
    reload.focus();
  }
  restoreDraft();

  // Set by the server in <meta name="landing-settings"> (socle:REQ-TST-006); these defaults otherwise.
  function setting(name, fallback) {
    var meta = document.querySelector('meta[name="landing-settings"]');
    var m = meta && new RegExp("(?:^|;\\s*)" + name + "=(\\d+)").exec(meta.content);
    return m ? Number(m[1]) : fallback;
  }

  async function postWithRetry(body) {
    // Server rate-limits /contact at 2 req / 6 s per IP: 2 attempts at most by default.
    const retries = setting("contact-retries", 1);
    const timeoutMs = setting("contact-timeout-ms", 8000);
    const delayMs = setting("contact-retry-delay-ms", 300);
    for (let attempt = 0; attempt <= retries; attempt++) {
      const ctrl = new AbortController();
      const t = setTimeout(function () {
        ctrl.abort();
      }, timeoutMs);
      try {
        // fetchWithProof (proof.js): when the server asks a proof of work, near a limit, it computes it
        const send = window.fetchWithProof || fetch;
        const res = await send("/contact", {
          method: "POST",
          body: body,
          redirect: "manual",
          signal: ctrl.signal,
        });
        clearTimeout(t);
        // 302 (opaqueredirect after backend success) or 2xx counts as success.
        if (res.type === "opaqueredirect" || res.ok) return res;
        // 4xx: do not retry, surface the error.
        if (res.status < 500) throw Object.assign(new Error("HTTP " + res.status), { response: res });
        if (attempt === retries) throw new Error("HTTP " + res.status);
      } catch (e) {
        clearTimeout(t);
        if (attempt === retries || e.response) throw e;
      }
      await new Promise(function (r) {
        setTimeout(r, delayMs * 2 ** attempt);
      });
    }
  }

  function setBusy(busy) {
    if (submit) submit.disabled = busy;
    form.classList.toggle("is-busy", busy);
  }

  function validate() {
    clearErrors();
    var first = null;
    Object.keys(FIELD_ERRORS).forEach(function (name) {
      var input = form.elements[name];
      if (input && !input.validity.valid) {
        fieldError(name, FIELD_ERRORS[name]);
        if (!first) first = input;
      }
    });
    if (first) {
      showStatus(STRINGS.invalid, "w3-text-red");
      first.focus();
      return false;
    }
    return true;
  }

  // A refusal names what went wrong: the fields the server rejected (shown under each), a page
  // older than the server's form (fields it does not know), or too many messages.
  async function showRefusal(err) {
    var res = err && err.response;
    if (res && res.status === 429) return showStatus(STRINGS.tooMany, "w3-text-red");
    if (res && res.status === 400) {
      let fields = [];
      try {
        fields = (await res.json()).fields || [];
      } catch {
        fields = [];
      }
      const shown = fields.filter(function (name) {
        return FIELD_ERRORS[name] && fieldError(name, FIELD_ERRORS[name]);
      });
      if (shown.length > 0 && shown.length === fields.length) {
        form.elements[shown[0]].focus();
        return showStatus(STRINGS.invalid, "w3-text-red");
      }
      return showStale();
    }
    showStatus(STRINGS.error, "w3-text-red");
  }

  form.addEventListener("submit", async function (e) {
    e.preventDefault();
    if (!validate()) return;
    showStatus(STRINGS.sending, "w3-text-grey");
    setBusy(true);
    try {
      // URLSearchParams, not FormData: fetch sends a FormData body as multipart/form-data, which
      // nothing in the /contact middleware chain parses — the request reaches coercion with no form
      // params and is rejected 400. Wrapping it makes fetch send application/x-www-form-urlencoded,
      // which is what the endpoint declares and what this form posts natively when JS is off.
      await postWithRetry(new URLSearchParams(new FormData(form)));
      form.reset();
      newKey();
      showStatus(STRINGS.success, "w3-text-green");
    } catch (err) {
      await showRefusal(err);
    } finally {
      setBusy(false);
    }
  });
})();
