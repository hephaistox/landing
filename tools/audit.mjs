// Accessibility and eco-design audit of a site's main pages (socle:REQ-CHD-004, socle:REQ-CHD-005, socle:REQ-CHD-006).
// Copied into each site by `bb copy` (ext_src.edn): change it in auto-core.
//
//   node tools/audit.mjs audit.json report.json
//
// audit.json: {"baseUrl": "http://localhost:8080",
//              "pages": ["/fr/index.html", ...],                 the main pages, declared in the .sysreq
//              "a11yPages": ["/fr/index.html", ...],             every page, for accessibility only (optional)
//              "a11yWidths": [1366, 320],                        the widths they are checked at (optional)
//              "thresholds": {"pageKb": 500, "jsKb": 50, "ecoindex": "B", "usedCodePct": 70},
//              "pageThresholds": {"/fr/video.html": {"firstLoadKb": 5000}},   those of one page (optional)
//              "firstLoadWidths": [1366, 390],                   the widths the first load is weighed at (optional)
//              "displays": {"widths": [1366, 390],               the displays a style rule may serve (optional)
//                           "queries": ["", "?print"],           the addresses of the page giving others (optional)
//                           "choices": [{"data-theme": "dark"}, {"class": "printable"}]},
//                                                                  and what a choice of the visitor writes on <html>
//              "tabs": 4}                                         the pages measured at once (optional)
// A threshold set to null is not judged; "firstLoadKb" is judged only when it is set.
//
// Each main page is opened in headless Chrome, in light then dark mode, scrolled to its end, then measured:
//   - accessibility: axe-core (WCAG 2.2 A and AA rules), defects counted by impact and by WCAG level;
//   - sobriety: bytes transferred, JavaScript transferred, requests, DOM elements, EcoIndex score and grade,
//     and the share of the CSS and JavaScript the page loads that it uses (socle:REQ-SOB-004), by Chrome's
//     coverage, measured in light mode on loading and scrolling;
//   - with firstLoadWidths, the bytes of the first load at each width, nothing being scrolled (socle:REQ-SOB-002): a
//     phone may be sent other images. A video that plays by itself is counted whole;
//   - with displays, a style rule is used when it applies in one of the displays of the page: each width, light, dark
//     with reduced motion, print, and each choice of the visitor, on each address. Without, a rule for the phone, the
//     dark mode or print is unused.
// Each page of a11yPages is then checked by axe-core alone, in both modes, at each width of a11yWidths
// (socle:REQ-ACC-001): the main pages at 1366 px are not checked twice.
// The pages are measured by several Chrome at once ($AUDIT_TABS, or "tabs" in audit.json, 4 by default), each
// page waited for until it is loaded and has had no network activity for a moment, not for a fixed time.
// The report gives each measure with its threshold and the date. It records, it does not judge: the exit
// code is 0, unless --fail-on-threshold is given and a threshold is not met, or --fail-on-accessibility and a page has
// an accessibility defect, whatever the other thresholds, or no page was measured. Needs Node 22+ and Chrome ($CHROME, or the usual places),
// and axe-core installed (npm i -D axe-core).
import { spawn } from "node:child_process";
import { readFileSync, writeFileSync, existsSync, mkdtempSync } from "node:fs";
import { createRequire } from "node:module";
import { tmpdir } from "node:os";
import { join } from "node:path";

const [, , configFile, reportFile, ...flags] = process.argv;
const config = JSON.parse(readFileSync(configFile, "utf8"));
const thresholds = Object.assign({ pageKb: 500, jsKb: 50, ecoindex: "B", usedCodePct: 70 }, config.thresholds || {});
const axeSource = readFileSync(
  createRequire(join(process.cwd(), "package.json")).resolve("axe-core/axe.min.js"),
  "utf8",
);

// EcoIndex (ecoindex.fr): DOM elements, requests and kilobytes placed among the quantiles of the HTTP Archive.
const Q_DOM = [
  0, 47, 75, 159, 233, 298, 358, 417, 476, 537, 603, 674, 753, 843, 949, 1076, 1237, 1459, 1801, 2479, 594601,
];
const Q_REQ = [0, 2, 15, 25, 34, 42, 49, 56, 63, 70, 78, 86, 95, 105, 117, 130, 147, 170, 205, 281, 3920];
const Q_KB = [
  0, 1.37, 144.7, 319.53, 479.46, 631.97, 783.38, 937.91, 1098.62, 1265.47, 1448.32, 1648.27, 1876.08, 2142.06, 2465.37,
  2866.31, 3401.59, 4155.73, 5400.08, 8037.54, 223212.26,
];
function quantile(qs, v) {
  for (let i = 1; i < qs.length; i++) if (v < qs[i]) return i - 1 + (v - qs[i - 1]) / (qs[i] - qs[i - 1]);
  return qs.length - 1;
}
export function ecoindex(dom, requests, kb) {
  const score = 100 - (5 * (3 * quantile(Q_DOM, dom) + 2 * quantile(Q_REQ, requests) + quantile(Q_KB, kb))) / 6;
  const grade =
    score > 80
      ? "A"
      : score > 70
        ? "B"
        : score > 55
          ? "C"
          : score > 40
            ? "D"
            : score > 25
              ? "E"
              : score > 10
                ? "F"
                : "G";
  return { score: Math.round(score * 10) / 10, grade };
}
const gradeOk = (g, min) => "ABCDEFG".indexOf(g) <= "ABCDEFG".indexOf(min);

function chromePath() {
  return [
    process.env.CHROME,
    "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
    "/usr/bin/google-chrome",
    "/usr/bin/google-chrome-stable",
    "/usr/bin/chromium",
    "/usr/bin/chromium-browser",
  ].find(p => p && existsSync(p));
}

const sleep = ms => new Promise(r => setTimeout(r, ms));
const tabs = Math.max(1, Number(process.env.AUDIT_TABS || config.tabs || 4));
// Interrupted, a program of node is over without an "exit" event, and leaves what it started: it is told to exit instead
for (const [signal, number] of Object.entries({ SIGHUP: 1, SIGINT: 2, SIGTERM: 15 }))
  process.on(signal, () => process.exit(128 + number));

// A headless Chrome of its own, driven by the DevTools protocol through its page: its requests, style sheets and
// scripts are its own, so several measure several pages at once. One Chrome each, not one tab each in the same
// Chrome: a tab in the background has its timers slowed down, and axe-core would wait for them.
async function openTab() {
  // Chrome chooses its port, and writes it in its profile: two of them never share one
  const profile = mkdtempSync(join(tmpdir(), "audit-"));
  const chrome = spawn(
    chromePath(),
    [
      "--headless=new",
      "--remote-debugging-port=0",
      "--no-sandbox",
      "--hide-scrollbars",
      `--user-data-dir=${profile}`,
      "about:blank",
    ],
    { stdio: "ignore" },
  );
  process.on("exit", () => chrome.kill()); // an audit that stops on an error, or is interrupted, leaves no Chrome behind
  let targets;
  for (let i = 0; i < 100 && !targets; i++) {
    try {
      const port = readFileSync(join(profile, "DevToolsActivePort"), "utf8").split("\n")[0];
      targets = await (await fetch(`http://127.0.0.1:${port}/json`)).json();
    } catch {
      await sleep(200);
    }
  }
  const target = targets.find(t => t.type === "page");
  const ws = new WebSocket(target.webSocketDebuggerUrl);
  await new Promise(r => (ws.onopen = r));
  const tab = { net: null, lastActivity: Date.now(), sheets: new Map(), scripts: new Map(), waiters: new Map() };
  let id = 0;
  const pending = new Map();
  ws.onmessage = e => {
    const m = JSON.parse(e.data);
    if (m.id && pending.has(m.id)) {
      pending.get(m.id)(m.result ?? { error: m.error });
      pending.delete(m.id);
    }
    if (!m.method) return;
    if (m.method.startsWith("Network.")) tab.lastActivity = Date.now();
    if (m.method === "CSS.styleSheetAdded") tab.sheets.set(m.params.header.styleSheetId, m.params.header);
    if (m.method === "Debugger.scriptParsed")
      tab.scripts.set(m.params.scriptId, { url: m.params.url, length: m.params.length });
    const waiter = tab.waiters.get(m.method);
    if (waiter) {
      tab.waiters.delete(m.method);
      waiter();
    }
    const net = tab.net;
    if (!net) return;
    if (m.method === "Network.requestWillBeSent" && m.params.type === "Media") net.media.add(m.params.requestId);
    if (m.method === "Network.loadingFinished" || m.method === "Network.loadingFailed")
      net.media.delete(m.params.requestId);
    if (m.method === "Network.responseReceived") net.types.set(m.params.requestId, m.params.type);
    if (m.method === "Network.loadingFinished") {
      net.requests++;
      net.bytes += m.params.encodedDataLength;
      if (net.types.get(m.params.requestId) === "Script") net.js += m.params.encodedDataLength;
    }
  };
  // A command not answered in 60 s fails the audit, rather than leaving it waiting until the job times out
  tab.send = (method, params = {}) =>
    new Promise((r, reject) => {
      const i = ++id;
      const timer = setTimeout(() => {
        pending.delete(i);
        reject(new Error(`No answer from Chrome to ${method} in 60 s`));
      }, 60000);
      pending.set(i, v => {
        clearTimeout(timer);
        r(v);
      });
      ws.send(JSON.stringify({ id: i, method, params }));
    });
  tab.evaluate = async expression =>
    (await tab.send("Runtime.evaluate", { expression, awaitPromise: true, returnByValue: true })).result?.value;
  tab.close = () => {
    ws.close();
    chrome.kill();
  };
  for (const domain of ["Network", "Page", "DOM", "CSS", "Debugger", "Profiler"]) await tab.send(`${domain}.enable`);
  await tab.send("Network.setCacheDisabled", { cacheDisabled: true });
  return tab;
}

// Waits until the tab has had no network activity for `quiet` ms, `max` ms at most: what a page loads late, or on
// scrolling, is counted, without waiting a fixed time.
async function settle(tab, quiet, max) {
  const end = Date.now() + max;
  tab.lastActivity = Math.max(tab.lastActivity, Date.now());
  while (Date.now() < end && Date.now() - tab.lastActivity < quiet) await sleep(50);
}

// Opens `url` in `tab` at `width`, in `mode`, and returns once it is loaded and settled.
async function open(tab, url, width, mode) {
  await tab.send("Emulation.setDeviceMetricsOverride", {
    width,
    height: 768,
    deviceScaleFactor: 1,
    mobile: width < 600,
  });
  await tab.send("Emulation.setEmulatedMedia", {
    media: "",
    features: [{ name: "prefers-color-scheme", value: mode }],
  });
  const loaded = new Promise(r => tab.waiters.set("Page.loadEventFired", r));
  await tab.send("Page.navigate", { url });
  await Promise.race([loaded, sleep(15000)]);
  await settle(tab, 300, 5000);
}

// Leaves the page: at another width, it would load other images, counted on the next one.
async function leave(tab) {
  await tab.send("Page.navigate", { url: "about:blank" });
  await settle(tab, 100, 2000);
}

// Waits until each video that plays by itself is received whole and, with `images`, each image Chrome asks for in
// advance (those less than 1250 px away): the bytes then do not depend on how busy the computer is. Fails after 20 s, the
// weight being unknown.
async function received(tab, images) {
  const videos = await tab.evaluate(
    `[...document.querySelectorAll("video[autoplay]")].map(v => void v.play().catch(() => {})).length`,
  );
  if (!videos && !images) return;
  for (const end = Date.now() + 20000; Date.now() < end; await sleep(100)) {
    await tab.send("Page.captureScreenshot", { format: "jpeg", quality: 10 }); // a frame drawn starts the lazy images
    const whole =
      await tab.evaluate(`[...document.querySelectorAll("video[autoplay]")].every(v => v.error || (v.duration &&
        v.buffered.length && v.buffered.end(v.buffered.length - 1) >= v.duration - 0.2)) &&
      (${!images} || [...document.images].every(i => { const b = i.getBoundingClientRect();
        return i.complete || !i.getClientRects().length || b.bottom < -1200 || b.top > innerHeight + 1200; }))`);
    // The bytes of a video are known once its requests are over, which is after the last of them is received
    if (whole && !tab.net.media.size) return settle(tab, 500, 5000);
  }
  throw new Error("Images or a video not received in 20 s: the page can't be weighed");
}

// axe-core reads the page once its animations that end have ended (an entrance animation fades a text in: read
// half-way, its contrast is wrong); those that loop are not waited for. 5 s at most.
async function axeDefects(tab) {
  await tab.evaluate(`Promise.race([new Promise(r => setTimeout(r, 5000)), Promise.all(document.getAnimations()
    .filter(a => Number.isFinite(a.effect?.getComputedTiming().endTime)).map(a => a.finished.catch(() => null)))])`);
  await tab.evaluate(axeSource);
  const axe =
    await tab.evaluate(`axe.run(document, {runOnly: {type: "tag", values: ["wcag2a", "wcag2aa", "wcag21a", "wcag21aa", "wcag22aa"]}})
    .then(r => r.violations.map(v => ({id: v.id, impact: v.impact, level: v.tags.some(t => /^wcag2\\d?a$/.test(t)) ? "A" : "AA", nodes: v.nodes.length})))`);
  // Not read is not faultless: a page axe-core could not check would be told without defect
  if (!Array.isArray(axe)) throw new Error("axe-core gave no result: the accessibility of a page is unknown");
  const byImpact = {},
    byLevel = {};
  for (const v of axe) {
    byImpact[v.impact] = (byImpact[v.impact] || 0) + v.nodes;
    byLevel[v.level] = (byLevel[v.level] || 0) + v.nodes;
  }
  return { defects: axe.reduce((n, v) => n + v.nodes, 0), byImpact, byLevel, rules: axe };
}

// Bytes of `length` a list of [start, end) ranges covers, without counting an overlap twice.
function covered(length, ranges) {
  const used = new Uint8Array(length);
  for (const [start, end, on] of ranges) used.fill(on ? 1 : 0, Math.max(0, start), Math.min(length, end));
  return used.reduce((n, b) => n + b, 0);
}

// The style sheets of the page, without those Chrome writes inside a video or audio element for its own player (its
// spinner), where a site can write nothing. Those have no address, like the sheets a script adds, which count.
async function pageSheets(tab) {
  const sheets = [];
  for (const [id, header] of tab.sheets) {
    if (!header.sourceURL && !header.isInline && !header.isConstructed) {
      const { object } = await tab.send("DOM.resolveNode", { backendNodeId: header.ownerNode });
      if (!object) continue; // removed since, like one no longer in the page
      const { result } = await tab.send("Runtime.callFunctionOn", {
        objectId: object.objectId,
        functionDeclaration: `function() {
          for (let host = this.getRootNode().host; host; host = host.getRootNode().host)
            if (/^(VIDEO|AUDIO)$/.test(host.tagName)) return true;
          return !this.isConnected; }`,
        returnByValue: true,
      });
      if (result?.value) continue;
    }
    sheets.push([id, header]);
  }
  return sheets;
}

// Share of the CSS and JavaScript loaded from the site that the page used, in % (socle:REQ-SOB-004). JavaScript
// block coverage lists each function's ranges, outer before inner: painted in that order, a range never run
// (count 0) clears what its function marked. Scripts evaluated here (no address) are not the page's.
async function usedCode(tab) {
  const css = (await tab.send("CSS.stopRuleUsageTracking")).ruleUsage || [];
  const js = (await tab.send("Profiler.takePreciseCoverage")).result || [];
  await tab.send("Profiler.stopPreciseCoverage");
  let cssTotal = 0,
    cssUsed = 0,
    jsTotal = 0,
    jsUsed = 0;
  for (const [id, { length }] of await pageSheets(tab)) {
    cssTotal += length;
    cssUsed += covered(
      length,
      css.filter(u => u.styleSheetId === id && u.used).map(u => [u.startOffset, u.endOffset, true]),
    );
  }
  for (const s of js) {
    const script = tab.scripts.get(s.scriptId);
    if (!script || !script.url.startsWith(config.baseUrl)) continue;
    jsTotal += script.length;
    jsUsed += covered(
      script.length,
      s.functions.flatMap(f => f.ranges.map(r => [r.startOffset, r.endOffset, r.count > 0])),
    );
  }
  return { cssUsed, cssTotal, jsUsed, jsTotal };
}

function shares({ cssUsed, cssTotal, jsUsed, jsTotal }) {
  const pct = (used, total) => (total ? Math.round((100 * used) / total) : 100);
  return {
    css: pct(cssUsed, cssTotal),
    js: pct(jsUsed, jsTotal),
    total: pct(cssUsed + jsUsed, cssTotal + jsTotal),
    cssKb: Math.round(cssTotal / 1024),
    jsKb: Math.round(jsTotal / 1024),
  };
}

// Bytes of the style sheets of `page` that serve in one of its displays, and their total. Each address loads them again,
// under other ids: a sheet is known by its address, or by its place in the page when it is written there.
async function usedInDisplays(tab, page) {
  const { widths = [1366], queries = [""], choices = [] } = config.displays;
  const sheets = new Map();
  // Reading a style makes Chrome compute it
  const compute = "[...document.querySelectorAll('*')].map(e => getComputedStyle(e).color).length";
  await tab.send("CSS.startRuleUsageTracking");
  for (const query of queries) {
    tab.sheets.clear();
    await open(tab, config.baseUrl + page + query, widths[0], "light");
    for (const width of widths) {
      const mobile = width < 600;
      await tab.send("Emulation.setDeviceMetricsOverride", { width, height: 768, deviceScaleFactor: 1, mobile });
      for (const [media, scheme, motion] of [
        ["screen", "light", "no-preference"],
        ["screen", "dark", "reduce"],
        ["print", "light", "no-preference"],
      ]) {
        const features = [
          { name: "prefers-color-scheme", value: scheme },
          { name: "prefers-reduced-motion", value: motion },
        ];
        await tab.send("Emulation.setEmulatedMedia", { media, features });
        await tab.evaluate(compute);
      }
      await tab.send("Emulation.setEmulatedMedia", {
        media: "screen",
        features: [{ name: "prefers-color-scheme", value: "light" }],
      });
      for (const choice of choices)
        await tab.evaluate(`{ const root = document.documentElement, choice = Object.entries(${JSON.stringify(choice)});
          const before = choice.map(([name]) => [name, root.getAttribute(name)]);
          for (const [name, value] of choice)
            root.setAttribute(name, name === "class" ? root.className + " " + value : value);
          ${compute};
          for (const [name, value] of before)
            value === null ? root.removeAttribute(name) : root.setAttribute(name, value); }`);
    }
    const { coverage = [] } = await tab.send("CSS.takeCoverageDelta");
    for (const [id, h] of await pageSheets(tab)) {
      const name = `${h.sourceURL.split("?")[0]} ${h.isInline ? `${h.startLine}:${h.startColumn}` : ""}`;
      if (!sheets.has(name)) sheets.set(name, { length: h.length, ranges: [] });
      for (const u of coverage)
        if (u.styleSheetId === id && u.used) sheets.get(name).ranges.push([u.startOffset, u.endOffset, true]);
    }
  }
  await tab.send("CSS.stopRuleUsageTracking");
  // An address may have set a preference (dark mode kept in a cookie): the next page starts without
  await tab.send("Network.clearBrowserCookies");
  await leave(tab);
  const all = [...sheets.values()];
  return {
    cssUsed: all.reduce((n, { length, ranges }) => n + covered(length, ranges), 0),
    cssTotal: all.reduce((n, { length }) => n + length, 0),
  };
}

const widthsKb = kb =>
  Object.entries(kb)
    .map(([width, n]) => `${n} KB at ${width} px`)
    .join(", ");

const newNet = () => ({ requests: 0, bytes: 0, js: 0, types: new Map(), media: new Set() });

// Kilobytes of the first load of `page` at each of firstLoadWidths, nothing being scrolled.
async function firstLoad(tab, page) {
  const kb = {};
  for (const width of config.firstLoadWidths) {
    await leave(tab);
    tab.net = newNet();
    await open(tab, config.baseUrl + page, width, "light");
    await received(tab, true);
    kb[width] = Math.round(tab.net.bytes / 1024);
    tab.net = null;
  }
  await leave(tab);
  return kb;
}

// A main page in `mode`: accessibility and sobriety, once loaded and scrolled to its end.
async function measure(tab, { page, mode }) {
  const limits = { ...thresholds, ...config.pageThresholds?.[page] };
  const first = mode === "light" && config.firstLoadWidths ? await firstLoad(tab, page) : null;
  tab.net = newNet();
  tab.sheets.clear();
  tab.scripts.clear();
  if (mode === "light") {
    await tab.send("CSS.startRuleUsageTracking");
    await tab.send("Profiler.startPreciseCoverage", { callCount: true, detailed: true });
  }
  await open(tab, config.baseUrl + page, 1366, mode);
  await tab.evaluate("window.scrollTo(0, document.body.scrollHeight)");
  await settle(tab, 500, 5000);
  await received(tab, false);
  const loaded = mode === "light" ? await usedCode(tab) : null;
  const dom = await tab.evaluate("document.querySelectorAll('*').length - document.querySelectorAll('svg *').length");
  const net = tab.net;
  tab.net = null;
  const kb = net.bytes / 1024;
  const accessibility = await axeDefects(tab);
  // Last: it loads the page again. The JavaScript stays measured on loading and scrolling
  if (loaded && config.displays) Object.assign(loaded, await usedInDisplays(tab, page));
  const code = loaded && shares(loaded);
  const eco = ecoindex(dom, net.requests, kb);
  const r = {
    page,
    mode,
    accessibility,
    sobriety: {
      kb: Math.round(kb),
      jsKb: Math.round(net.js / 1024),
      requests: net.requests,
      dom,
      ecoindex: eco,
      ...(first ? { firstLoadKb: first } : {}),
      ...(code ? { usedCode: code } : {}),
    },
    ...(config.pageThresholds?.[page] ? { thresholds: limits } : {}),
  };
  const under = (value, limit) => limit === null || value < limit;
  r.pass = {
    accessibility: accessibility.defects === 0,
    pageKb: under(kb, limits.pageKb),
    jsKb: under(net.js / 1024, limits.jsKb),
    ecoindex: limits.ecoindex === null || gradeOk(eco.grade, limits.ecoindex),
    ...(first && limits.firstLoadKb ? { firstLoadKb: Object.values(first).every(n => n < limits.firstLoadKb) } : {}),
    ...(code ? { usedCode: limits.usedCodePct === null || code.total >= limits.usedCodePct } : {}),
  };
  r.log =
    `${mode.padEnd(5)} ${page}: ${accessibility.defects} a11y defects, ${r.sobriety.kb} KB, JS ${r.sobriety.jsKb} KB, ` +
    `${net.requests} req, ${dom} elements, EcoIndex ${eco.score} (${eco.grade})` +
    (first ? `, first load ${widthsKb(first)}` : "") +
    (code ? `, code used ${code.total} % (CSS ${code.css} %, JS ${code.js} %)` : "");
  return r;
}

// A page of a11yPages at `width` in `mode`: accessibility alone.
async function check(tab, { page, mode, width }) {
  await open(tab, config.baseUrl + page, width, mode);
  const accessibility = await axeDefects(tab);
  return { page, mode, width, accessibility, pass: accessibility.defects === 0 };
}

// Runs `work` on each job, on `tabs` tabs at once; the results keep the order of the jobs.
async function onTabs(tabsOpened, jobs, work) {
  const results = new Array(jobs.length);
  let next = 0;
  await Promise.all(
    tabsOpened.map(async tab => {
      while (next < jobs.length) {
        const i = next++;
        results[i] = await work(tab, jobs[i]);
      }
    }),
  );
  return results;
}

// Each Chrome opens a page of the site once before measuring: what a browser fetches only on its first visit to a
// site (its icon) is then counted on no page, whichever Chrome measures it.
const opened = await Promise.all(
  Array.from({ length: tabs }, async () => {
    const tab = await openTab();
    await open(tab, config.baseUrl + config.pages[0], 1366, "light");
    return tab;
  }),
);
const modes = ["light", "dark"];
const results = await onTabs(
  opened,
  modes.flatMap(mode => config.pages.map(page => ({ page, mode }))),
  measure,
);
for (const r of results) {
  console.log(r.log);
  delete r.log;
}

const widths = config.a11yWidths || [1366];
const a11yJobs = widths.flatMap(width =>
  modes.flatMap(mode =>
    (config.a11yPages || [])
      .filter(page => !(width === 1366 && config.pages.includes(page)))
      .map(page => ({ page, mode, width })),
  ),
);
const a11y = await onTabs(opened, a11yJobs, check);
for (const r of a11y)
  if (r.accessibility.defects)
    console.log(`${r.mode.padEnd(5)} ${r.width}px ${r.page}: ${r.accessibility.defects} a11y defects`);
if (config.a11yPages) {
  console.log(
    `${config.a11yPages.length} pages checked at ${widths.join(" and ")} px: ` +
      `${a11y.reduce((n, r) => n + r.accessibility.defects, 0)} a11y defects`,
  );
}
for (const tab of opened) tab.close();

const report = {
  date: new Date().toISOString(),
  commit: process.env.GITHUB_SHA || null,
  baseUrl: config.baseUrl,
  thresholds,
  results,
  accessibility: { pages: (config.a11yPages || []).length, widths, results: a11y },
  allPass: results.every(r => Object.values(r.pass).every(Boolean)) && a11y.every(r => r.pass),
};
writeFileSync(reportFile, JSON.stringify(report, null, 2) + "\n");
console.log(report.allPass ? "Every threshold is met" : "Some thresholds are not met: see " + reportFile);
const measured = [...results, ...a11y];
const defective = measured.filter(r => r.accessibility.defects > 0).length;
if (flags.includes("--fail-on-accessibility"))
  console.log(
    measured.length
      ? `Accessibility: ${defective} of ${measured.length} measures with a defect`
      : "No page was measured",
  );
const failed =
  (flags.includes("--fail-on-threshold") && !report.allPass) ||
  (flags.includes("--fail-on-accessibility") && (defective > 0 || !measured.length));
process.exit(failed ? 1 : 0);
