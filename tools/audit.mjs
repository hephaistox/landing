// Accessibility and eco-design audit of a site's main pages (socle:REQ-CHD-004, socle:REQ-CHD-005, socle:REQ-CHD-006).
// Copied into each site by `bb copy` (ext_src.edn): change it in auto-web.
//
//   node tools/audit.mjs audit.json report.json
//
// audit.json: {"baseUrl": "http://localhost:8080",
//              "pages": ["/fr/index.html", ...],                 the main pages, declared in the .sysreq
//              "a11yPages": ["/fr/index.html", ...],             every page, for accessibility only (optional)
//              "a11yWidths": [1366, 320],                        the widths they are checked at (optional)
//              "thresholds": {"pageKb": 500, "jsKb": 50, "ecoindex": "B", "usedCodePct": 70}}
//
// Each main page is opened in headless Chrome, in light then dark mode, scrolled to its end, then measured:
//   - accessibility: axe-core (WCAG 2.2 A and AA rules), defects counted by impact and by WCAG level;
//   - sobriety: bytes transferred, JavaScript transferred, requests, DOM elements, EcoIndex score and grade,
//     and the share of the CSS and JavaScript the page loads that it uses (socle:REQ-SOB-004), by Chrome's
//     coverage, measured in light mode on loading and scrolling.
// Each page of a11yPages is then checked by axe-core alone, in both modes, at each width of a11yWidths
// (socle:REQ-ACC-001): the main pages at 1366 px are not checked twice.
// The report gives each measure with its threshold and the date. It records, it does not judge: the exit
// code is 0 unless --fail-on-threshold is given. Needs Node 22+ and Chrome ($CHROME, or the usual places),
// and axe-core installed (npm i -D axe-core).
import { spawn } from "node:child_process";
import { readFileSync, writeFileSync, existsSync, mkdtempSync } from "node:fs";
import { createRequire } from "node:module";
import { tmpdir } from "node:os";
import { join } from "node:path";

const [, , configFile, reportFile, ...flags] = process.argv;
const config = JSON.parse(readFileSync(configFile, "utf8"));
const thresholds = Object.assign({ pageKb: 500, jsKb: 50, ecoindex: "B", usedCodePct: 70 }, config.thresholds || {});
const axeSource = readFileSync(createRequire(join(process.cwd(), "package.json")).resolve("axe-core/axe.min.js"), "utf8");

// EcoIndex (ecoindex.fr): DOM elements, requests and kilobytes placed among the quantiles of the HTTP Archive.
const Q_DOM = [0, 47, 75, 159, 233, 298, 358, 417, 476, 537, 603, 674, 753, 843, 949, 1076, 1237, 1459, 1801, 2479, 594601];
const Q_REQ = [0, 2, 15, 25, 34, 42, 49, 56, 63, 70, 78, 86, 95, 105, 117, 130, 147, 170, 205, 281, 3920];
const Q_KB = [0, 1.37, 144.7, 319.53, 479.46, 631.97, 783.38, 937.91, 1098.62, 1265.47, 1448.32, 1648.27, 1876.08,
  2142.06, 2465.37, 2866.31, 3401.59, 4155.73, 5400.08, 8037.54, 223212.26];
function quantile(qs, v) {
  for (let i = 1; i < qs.length; i++) if (v < qs[i]) return i - 1 + (v - qs[i - 1]) / (qs[i] - qs[i - 1]);
  return qs.length - 1;
}
export function ecoindex(dom, requests, kb) {
  const score = 100 - (5 * (3 * quantile(Q_DOM, dom) + 2 * quantile(Q_REQ, requests) + quantile(Q_KB, kb))) / 6;
  const grade = score > 80 ? "A" : score > 70 ? "B" : score > 55 ? "C" : score > 40 ? "D" : score > 25 ? "E" : score > 10 ? "F" : "G";
  return { score: Math.round(score * 10) / 10, grade };
}
const gradeOk = (g, min) => "ABCDEFG".indexOf(g) <= "ABCDEFG".indexOf(min);

function chromePath() {
  return [process.env.CHROME, "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome", "/usr/bin/google-chrome",
    "/usr/bin/google-chrome-stable", "/usr/bin/chromium", "/usr/bin/chromium-browser"].find(p => p && existsSync(p));
}

const sleep = ms => new Promise(r => setTimeout(r, ms));
const port = 9400 + Math.floor(Math.random() * 400);
const chrome = spawn(chromePath(), ["--headless=new", `--remote-debugging-port=${port}`, "--no-sandbox", "--hide-scrollbars",
  `--user-data-dir=${mkdtempSync(join(tmpdir(), "audit-"))}`, "about:blank"], { stdio: "ignore" });
let targets;
for (let i = 0; i < 100 && !targets; i++) { try { targets = await (await fetch(`http://127.0.0.1:${port}/json`)).json(); } catch { await sleep(200); } }
const ws = new WebSocket(targets.find(t => t.type === "page").webSocketDebuggerUrl);
await new Promise(r => (ws.onopen = r));
let id = 0;
const pending = new Map();
let net = null;
const sheets = new Map(); // styleSheetId -> length, of the page loaded
const scripts = new Map(); // scriptId -> {url, length}, of the page loaded
ws.onmessage = e => {
  const m = JSON.parse(e.data);
  if (m.id && pending.has(m.id)) { pending.get(m.id)(m.result ?? { error: m.error }); pending.delete(m.id); }
  if (m.method === "CSS.styleSheetAdded") sheets.set(m.params.header.styleSheetId, m.params.header.length);
  if (m.method === "Debugger.scriptParsed") scripts.set(m.params.scriptId, { url: m.params.url, length: m.params.length });
  if (!net) return;
  if (m.method === "Network.responseReceived") net.types.set(m.params.requestId, m.params.type);
  if (m.method === "Network.loadingFinished") {
    net.requests++;
    net.bytes += m.params.encodedDataLength;
    if (net.types.get(m.params.requestId) === "Script") net.js += m.params.encodedDataLength;
  }
};
const send = (method, params = {}) => new Promise(r => { const i = ++id; pending.set(i, r); ws.send(JSON.stringify({ id: i, method, params })); });
const evaluate = async expression => (await send("Runtime.evaluate", { expression, awaitPromise: true, returnByValue: true })).result?.value;

await send("Network.enable");
await send("Network.setCacheDisabled", { cacheDisabled: true });
await send("Page.enable");
await send("Emulation.setDeviceMetricsOverride", { width: 1366, height: 768, deviceScaleFactor: 1, mobile: false });

async function axeDefects() {
  await evaluate(axeSource);
  const axe = await evaluate(`axe.run(document, {runOnly: {type: "tag", values: ["wcag2a", "wcag2aa", "wcag21a", "wcag21aa", "wcag22aa"]}})
    .then(r => r.violations.map(v => ({id: v.id, impact: v.impact, level: v.tags.some(t => /^wcag2\\d?a$/.test(t)) ? "A" : "AA", nodes: v.nodes.length})))`);
  const byImpact = {}, byLevel = {};
  for (const v of axe || []) { byImpact[v.impact] = (byImpact[v.impact] || 0) + v.nodes; byLevel[v.level] = (byLevel[v.level] || 0) + v.nodes; }
  return { defects: (axe || []).reduce((n, v) => n + v.nodes, 0), byImpact, byLevel, rules: axe || [] };
}

// Bytes of `length` a list of [start, end) ranges covers, without counting an overlap twice.
function covered(length, ranges) {
  const used = new Uint8Array(length);
  for (const [start, end, on] of ranges) used.fill(on ? 1 : 0, Math.max(0, start), Math.min(length, end));
  return used.reduce((n, b) => n + b, 0);
}

// Share of the CSS and JavaScript loaded from the site that the page used, in % (socle:REQ-SOB-004). JavaScript
// block coverage lists each function's ranges, outer before inner: painted in that order, a range never run
// (count 0) clears what its function marked. Scripts evaluated here (no address) are not the page's.
async function usedCode() {
  const css = (await send("CSS.stopRuleUsageTracking")).ruleUsage || [];
  const js = (await send("Profiler.takePreciseCoverage")).result || [];
  await send("Profiler.stopPreciseCoverage");
  let cssTotal = 0, cssUsed = 0, jsTotal = 0, jsUsed = 0;
  for (const [id, length] of sheets) {
    cssTotal += length;
    cssUsed += covered(length, css.filter(u => u.styleSheetId === id && u.used).map(u => [u.startOffset, u.endOffset, true]));
  }
  for (const s of js) {
    const script = scripts.get(s.scriptId);
    if (!script || !script.url.startsWith(config.baseUrl)) continue;
    jsTotal += script.length;
    jsUsed += covered(script.length, s.functions.flatMap(f => f.ranges.map(r => [r.startOffset, r.endOffset, r.count > 0])));
  }
  const pct = (used, total) => (total ? Math.round((100 * used) / total) : 100);
  return { css: pct(cssUsed, cssTotal), js: pct(jsUsed, jsTotal), total: pct(cssUsed + jsUsed, cssTotal + jsTotal),
    cssKb: Math.round(cssTotal / 1024), jsKb: Math.round(jsTotal / 1024) };
}

await send("DOM.enable");
await send("CSS.enable");
await send("Debugger.enable");
await send("Profiler.enable");

const results = [];
for (const mode of ["light", "dark"]) {
  await send("Emulation.setEmulatedMedia", { features: [{ name: "prefers-color-scheme", value: mode }] });
  for (const page of config.pages) {
    net = { requests: 0, bytes: 0, js: 0, types: new Map() };
    sheets.clear(); scripts.clear();
    if (mode === "light") {
      await send("CSS.startRuleUsageTracking");
      await send("Profiler.startPreciseCoverage", { callCount: true, detailed: true });
    }
    await send("Page.navigate", { url: config.baseUrl + page });
    await sleep(1500);
    await evaluate("window.scrollTo(0, document.body.scrollHeight)");
    await sleep(1000);
    const code = mode === "light" ? await usedCode() : null;
    const dom = await evaluate("document.querySelectorAll('*').length - document.querySelectorAll('svg *').length");
    const kb = net.bytes / 1024;
    const accessibility = await axeDefects();
    const eco = ecoindex(dom, net.requests, kb);
    const r = {
      page, mode, accessibility,
      sobriety: { kb: Math.round(kb), jsKb: Math.round(net.js / 1024), requests: net.requests, dom, ecoindex: eco,
        ...(code ? { usedCode: code } : {}) },
    };
    r.pass = { accessibility: accessibility.defects === 0, pageKb: kb < thresholds.pageKb,
      jsKb: net.js / 1024 < thresholds.jsKb, ecoindex: gradeOk(eco.grade, thresholds.ecoindex),
      ...(code ? { usedCode: code.total >= thresholds.usedCodePct } : {}) };
    results.push(r);
    console.log(`${mode.padEnd(5)} ${page}: ${accessibility.defects} a11y defects, ${r.sobriety.kb} KB, JS ${r.sobriety.jsKb} KB, ` +
      `${net.requests} req, ${dom} elements, EcoIndex ${eco.score} (${eco.grade})` +
      (code ? `, code used ${code.total} % (CSS ${code.css} %, JS ${code.js} %)` : ""));
  }
}
net = null;

const a11y = [];
const widths = config.a11yWidths || [1366];
for (const width of widths) {
  await send("Emulation.setDeviceMetricsOverride", { width, height: 768, deviceScaleFactor: 1, mobile: width < 600 });
  for (const mode of ["light", "dark"]) {
    await send("Emulation.setEmulatedMedia", { features: [{ name: "prefers-color-scheme", value: mode }] });
    for (const page of config.a11yPages || []) {
      if (width === 1366 && config.pages.includes(page)) continue;
      await send("Page.navigate", { url: config.baseUrl + page });
      await sleep(1000);
      const accessibility = await axeDefects();
      a11y.push({ page, mode, width, accessibility, pass: accessibility.defects === 0 });
      if (accessibility.defects) console.log(`${mode.padEnd(5)} ${width}px ${page}: ${accessibility.defects} a11y defects`);
    }
  }
}
if (config.a11yPages) {
  console.log(`${config.a11yPages.length} pages checked at ${widths.join(" and ")} px: ` +
    `${a11y.reduce((n, r) => n + r.accessibility.defects, 0)} a11y defects`);
}
chrome.kill();

const report = { date: new Date().toISOString(), commit: process.env.GITHUB_SHA || null, baseUrl: config.baseUrl, thresholds, results,
  accessibility: { pages: (config.a11yPages || []).length, widths, results: a11y },
  allPass: results.every(r => Object.values(r.pass).every(Boolean)) && a11y.every(r => r.pass) };
writeFileSync(reportFile, JSON.stringify(report, null, 2) + "\n");
console.log(report.allPass ? "Every threshold is met" : "Some thresholds are not met: see " + reportFile);
process.exit(flags.includes("--fail-on-threshold") && !report.allPass ? 1 : 0);
