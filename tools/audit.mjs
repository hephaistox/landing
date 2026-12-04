// Accessibility and eco-design audit of a site's main pages (socle REQ-CHD-004, REQ-CHD-005, REQ-CHD-006).
// Copied into each site by `bb copy` (ext_src.edn): change it in auto-web.
//
//   node tools/audit.mjs audit.json report.json
//
// audit.json: {"baseUrl": "http://localhost:8080",
//              "pages": ["/fr/index.html", ...],                 the main pages, declared in the .sysreq
//              "thresholds": {"pageKb": 500, "jsKb": 50, "ecoindex": "B"}}
//
// Each page is opened in headless Chrome, in light then dark mode, scrolled to its end, then measured:
//   - accessibility: axe-core (WCAG 2.2 A and AA rules), defects counted by impact and by WCAG level;
//   - sobriety: bytes transferred, JavaScript transferred, requests, DOM elements, EcoIndex score and grade.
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
const thresholds = Object.assign({ pageKb: 500, jsKb: 50, ecoindex: "B" }, config.thresholds || {});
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
ws.onmessage = e => {
  const m = JSON.parse(e.data);
  if (m.id && pending.has(m.id)) { pending.get(m.id)(m.result ?? { error: m.error }); pending.delete(m.id); }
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

const results = [];
for (const mode of ["light", "dark"]) {
  await send("Emulation.setEmulatedMedia", { features: [{ name: "prefers-color-scheme", value: mode }] });
  for (const page of config.pages) {
    net = { requests: 0, bytes: 0, js: 0, types: new Map() };
    await send("Page.navigate", { url: config.baseUrl + page });
    await sleep(1500);
    await evaluate("window.scrollTo(0, document.body.scrollHeight)");
    await sleep(1000);
    const dom = await evaluate("document.querySelectorAll('*').length - document.querySelectorAll('svg *').length");
    const kb = net.bytes / 1024;
    await evaluate(axeSource);
    const axe = await evaluate(`axe.run(document, {runOnly: {type: "tag", values: ["wcag2a", "wcag2aa", "wcag21a", "wcag21aa", "wcag22aa"]}})
      .then(r => r.violations.map(v => ({id: v.id, impact: v.impact, level: v.tags.some(t => /^wcag2\\d?a$/.test(t)) ? "A" : "AA", nodes: v.nodes.length})))`);
    const byImpact = {}, byLevel = {};
    for (const v of axe || []) { byImpact[v.impact] = (byImpact[v.impact] || 0) + v.nodes; byLevel[v.level] = (byLevel[v.level] || 0) + v.nodes; }
    const eco = ecoindex(dom, net.requests, kb);
    const r = {
      page, mode,
      accessibility: { defects: (axe || []).reduce((n, v) => n + v.nodes, 0), byImpact, byLevel, rules: axe || [] },
      sobriety: { kb: Math.round(kb), jsKb: Math.round(net.js / 1024), requests: net.requests, dom, ecoindex: eco },
    };
    r.pass = { accessibility: r.accessibility.defects === 0, pageKb: kb < thresholds.pageKb,
      jsKb: net.js / 1024 < thresholds.jsKb, ecoindex: gradeOk(eco.grade, thresholds.ecoindex) };
    results.push(r);
    console.log(`${mode.padEnd(5)} ${page}: ${r.accessibility.defects} a11y defects, ${r.sobriety.kb} KB, JS ${r.sobriety.jsKb} KB, ` +
      `${net.requests} req, ${dom} elements, EcoIndex ${eco.score} (${eco.grade})`);
  }
}
chrome.kill();

const report = { date: new Date().toISOString(), commit: process.env.GITHUB_SHA || null, baseUrl: config.baseUrl, thresholds, results,
  allPass: results.every(r => Object.values(r.pass).every(Boolean)) };
writeFileSync(reportFile, JSON.stringify(report, null, 2) + "\n");
console.log(report.allPass ? "Every threshold is met" : "Some thresholds are not met: see " + reportFile);
process.exit(flags.includes("--fail-on-threshold") && !report.allPass ? 1 : 0);
