# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

Hephaistox landing page - static HTML pages served by a Clojure Ring/Reitit backend. shadow-cljs only runs the ClojureScript tests; no ClojureScript ships with the site.

## Common Commands

All commands use Babashka (`bb`):

```bash
# Development
bb repl              # Start REPL with dev environment (set LANDING_PORT=8080 first)

# Testing
bb clj-test          # Run Clojure tests
bb cljs-node-test all # Run ClojureScript tests (Node.js)
bb cljs-browser-test  # Run ClojureScript tests in browser (port 9651)

# Code Quality
bb format            # Format source code with zprint
bb lint              # Lint with clj-kondo
bb bp                # Before-push check: format, lint, and all tests

# Building
bb uberjar           # Build target/landing.jar exactly as Clever Cloud does
bb prod-local        # Same build, then run the jar locally

# Maintenance
bb clean             # Remove build artifacts
bb deps              # Update Clojure and npm dependencies
bb copy              # Copy files from ext_src.edn sources
```

## Architecture

### Source Structure

- `src/` - **one source root holding `.clj`, `.cljc` and `.cljs` side by side**, laid out by namespace. A file's extension is what marks its side: `.clj` backend, `.cljs` frontend, `.cljc` the shared core that must give the same answer on both. Same for `test/unit/`.

### Frontend Builds (shadow-cljs)

- `:browser-test` - Browser test
- `:ltest` - for local tests
- Dev server: port 9551, nREPL: 7151

### Backend

- Entry point: `landing.server/-main` (uses Mount for state management)
- HTTP handler: `landing.handler/handler` with Reitit router (`landing.handler/router`)

### HTTP endpoints (reference)

The complete route table lives in `landing.handler/router`. Every route below is
in active use; keep this list in sync when adding/removing routes. Audited
2026-07-06 — no redundant routes; removed `plus` (a toy adder) and `/exception`
(a throw-only endpoint that only re-verified the lib's `wrap-exception-handling`,
not our own code).

**Landing (public site + ops)**

| Route                          | Handler ns                                                    | Why it exists                                                                       |
|--------------------------------|---------------------------------------------------------------|-------------------------------------------------------------------------------------|
| `GET /`                        | `handler/root-redirect-route`                                 | Redirect `/` → `/<lang>/index.html` (cookie → Accept-Language → `fr`).              |
| `GET /index.html`, `/404.html` | `handler/lang-page-redirect-route`                            | Redirect bare top-level pages to their language-prefixed location.                  |
| `GET /articles/:slug`          | `handler/legacy-articles-route`                               | 301 legacy no-lang article URLs → `/<lang>/articles/<slug>.html` (SEO back-compat). |
| `POST /contact`                | `endpoints.contact`                                           | Store contact-form submissions (MySQL). Used by `js/contact-form.js`.               |
| `POST /csp-report`             | `endpoints.csp-report`                                        | Browsers' CSP violation reports: logged (trimmed) and counted. Rate-limited.        |
| `GET /ping`                    | `endpoints.ping`                                              | Liveness probe (returns `pong`) for uptime/Clever Cloud monitoring. Rate-limited.   |
| `GET /health`                  | `endpoints.health`                                            | Database and mail server answer? `ok` / `failed` / `not configured` each; 503 if one failed. Deploy reads la's before promoting. Rate-limited. |
| `POST /js-error`               | `endpoints.stats`                                             | JavaScript errors the pages report (`js/errors.js`): counted, page + message only; mailed when new today or many (`landing.js-errors`), not when a robot reports them. Proven end to end by the Audit (`scripts/js-error-e2e.mjs`). Rate-limited. |
| `GET /stats`                   | `endpoints.stats`                                             | Reserved view of the anonymous counts (`landing.stats`), browser password prompt; 404 without `LANDING_STATS_PASSWORD`. Rate-limited. |
| `POST /vigie`                  | `vigie`                                                       | The vigie's heartbeat, with its token (`X-Vigie-Token`); alert when it stops (`LANDING_VIGIE_WATCH`). 404 without the token. Rate-limited. |
| `/api`                         | `endpoints.swagger`                                           | Swagger UI + OpenAPI docs (`/contact`, `/ping`). Dev, and where `LANDING_API_DOCS=true` (the la app) only — never prod. |
| static files                   | `endpoints.resource/resource-handler`                         | Serves `resources/public/**` with env-aware `Cache-Control` (see Cache-busting).    |
| `<fallback>`                   | `endpoints.default-handler` + `handler/lang-fallback-handler` | 404 / 500 / not-acceptable / method-not-allowed, language-resolved.                 |

Notes:
- The branded **500 page** is produced by `wrap-exception-handling` (auto-web lib)
  → our `default-handler/exception-response` → `500.html`, and by the same
  `exception-response` as an outer net in `landing.web-server`. There is no
  throw-only endpoint for it; our part — a 500 status, the language-resolved
  `500.html`, and never leaking exception details — is covered by
  `default-handler-test` (that tests our code, not the lib's try/catch).
- `endpoints.cached-response` is a **helper** (in-memory/gzip response prep), not a route.

### Shared Code (cljc)

- `landing.language` — supported languages and request-language detection.

The backend's role is: serve static resources, host the REST API (`/contact`, `/api`, `/ping`), and serve language-resolved 404/500 pages via `landing.endpoints.default-handler`.

### Static-site assets and fragments

- `resources/public/{fr,en}/index.html` and `articles/*.html` — actual public pages.
- `resources/public/{fr,en}/404.html`, `500.html`, `articles/contact-validated.html` — error/confirmation pages. `404.html` and `500.html` are served by `landing.endpoints.default-handler` (`static-404-response` / `exception-response`) with the right HTTP status and language picked from the `lang` cookie.
- `resources/fragments/{header,footer,left-menu}.{fr,en}.html` — reusable fragments. `bb update-website` injects them between `<!-- BEGIN:NAME -->` / `<!-- END:NAME -->` markers in every page under `resources/public/{fr,en}/**.html`. **Article pages have their own inline `<header>` (different from the index header) so HEADER markers live only in `index.html`, `404.html`, and `500.html`.**
- `resources/public/js/lang.js` — language-switch helper, included on every page.
- `resources/public/js/contact-form.js` — contact form submit handler with retries / timeout. Loaded only by `articles/contacts.html`.

### Cache-busting (asset fingerprinting)

A file whose name carries an 8-char content hash is served `Cache-Control: max-age=31536000, immutable` (`landing.endpoints.resource`); every other page or asset revalidates (`no-cache`), and other files get 10 minutes. `build.clj` fingerprints **in `target/classes`, never the source tree**, in two passes: (1) each image, font or icon cited by a page (`href`/`src`, resolved against the page location and its `<base href>`) or by a stylesheet's `url()` gets a hashed **copy** (`anthony.f1a83d5d.jpeg`) — the original stays, served `no-cache`, for URLs other sites hold (`/favicon.ico`, `og:image`) — and the stylesheets are rewritten; (2) each CSS/JS cited by a page is **renamed** after its hash (`custom.34f0a84f.css`), so a stylesheet's hash covers the names it cites. Pages are then rewritten. Only changed files get a new hash. The build also writes `published_files.edn`, the only static files the server serves (`landing.published`). The jar carries no source of landing (AOT-compiled, only `resources/` is copied) and no ClojureScript: `clojurescript` (pulled by auto-core's `colossal-squuid`) is excluded in `deps.edn`, and `.cljs`, `clj-kondo.exports`, source maps and `.DS_Store` are excluded from the uberjar.

### Per-widget JS convention

Interactive bits on the static site are **plain JS files under `resources/public/js/`**, named after their purpose (`lang.js`, `contact-form.js`, ...), each included only on the pages that need them. ClojureScript is reserved for future complex widgets (simulation/optimization demos), each as its own shadow-cljs build.

### Dependencies

- Backend: Ring, Reitit, Mount, next.jdbc, MySQL
- Shared: auto-web libraries from hephaistox/auto-web

## Configuration

- Environment: `LANDING_PORT` for server port
- Every other setting (database, SMTP, rate limits, timeouts, mail retries) is read from the environment
  by `landing.config`, whose docstring lists them with their defaults; the clock is `landing.clock/now-ms`
- `LANDING_API_DOCS=true` serves `/api` (Swagger); set on the la app only, never in production
- Dev config: `env/dev/`
- Prod config: `env/prod/`
- External sources: `ext_src.edn`

## Testing

Tests are in `test/unit/` mirroring the src structure. Run specific tests:
```bash
bb clj-test test-clj -v    # Verbose output
bb cljs-node-test all -v   # Verbose ClojureScript tests
```

## CI/CD

GitHub Actions runs on every push: lint, format check, and `bb gha` (clj + cljs tests).

`dependencies.yml` runs `bb vulns` (`scripts/vulns.bb`) on every push: every Maven dependency of the jar is
looked up in OSV.dev, and `npm audit` checks the npm ones; a known vulnerability fails it. An advisory
accepted after review goes in `vulns-ignore.edn` with its reason. A vulnerable transitive dependency is fixed
by pinning a fixed version at the top of `deps.edn` (comment there); remove the pin once the library asks
for as much. Deploy runs `bb vulns` again on the commit it promotes.

The `auto-build` pin of `bb.edn` must be its latest `main` commit: `bb auto-build-pin` checks it (in `bp`
and in `dependencies.yml`), `bb deps` moves it and upgrades the Clojure dependencies with antq (REQ-MNT-001,
002). GitHub actions and npm packages are updated by Dependabot (`.github/dependabot.yml`), on `la`: once
« Commit validation » passes, `dependabot_merge.yml` moves `la` to the validated commit itself, so Deploy
finds its validation and its measures; production gets it through Deploy like any change.

`links.yml` runs `bb links` (`scripts/links.bb`) on every push: every link to another site that a page, stylesheet
or script of `resources/public` cites is requested; one that does not answer (after two retries) fails it, a
permanent redirect is reported. A site that refuses robots (LinkedIn, Trustpilot…) goes in `links-ignore.edn` with
its reason; a dead link is fixed, not declared. Deploy runs `bb links` again on the commit it promotes (REQ-CHD-010).

`commit_validation.yml` is copied from auto-web by `bb copy` (`ext_src.edn`): change it in auto-web,
not here. Landing's own workflow is `deploy.yml`.

Deployment is Clever Cloud's own build, one Clever app ("Java + JAR") per branch, each redeploying on
every push of its branch: **`main` → production**, **`la` → la** (local acceptance, the test
environment; Clever app « Hephaistox landing-la », its address in the GitHub variable `LA_URL`). Every change goes through `la` first: merge or push work there, let "Commit validation"
pass, test it on the la app, then run the **Deploy** workflow (`deploy.yml`, « Run workflow » in GitHub
Actions). It fast-forwards `main` to the head of `la`, only if validation succeeded on that commit, `bb vulns` and `bb links` pass on it, and the
live site still redirects HTTP to HTTPS (Clever's « Force HTTPS » option, set in its console). Nobody
pushes `main` by hand; a hand push that is not on `la` turns `deploy.yml` red. `CC_PRE_BUILD_HOOK=bash clevercloud/build.sh` installs
the Clojure CLI in `target-tools/` when missing, then runs `clojure -T:build uber`. `clevercloud/jar.json` names the jar to start
(`target/landing.jar`).

All repos are cloned with an ssh key access, not the https version. Even for your temporary repos
