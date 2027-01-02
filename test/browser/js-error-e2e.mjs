// End-to-end proof of the JavaScript error chain (socle:REQ-JRW-004, socle:REQ-JRW-005): a real Chrome opens a
// published page, an error is raised in it, and the site's counter of that page's errors must count it. Copied
// into an application by its ext_src.edn, run by its Audit workflow against the jar it built; the error is raised
// by this test, so no test page is published. STATS_PASSWORD is the password of the reserved view of the counts
// (auto-core.web.ops.stats-view).
//
//   STATS_PASSWORD=… node tools/js-error-e2e.mjs http://localhost:8080 /fr/index.html
//
// The error is raised from a timer, as a script's own error would be, so `js/errors.js` sees it through the
// window's `error` event and sends it to POST /js-error. The counts are then read from GET /stats?format=json.
// Headless Chrome names itself a robot: the error is counted, and the site sends no mail for it.
import { spawn } from "node:child_process";
import { existsSync, mkdtempSync, readFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

const [, , baseUrl, page] = process.argv;
const password = process.env.STATS_PASSWORD;
if (!baseUrl || !page || !password) {
  console.error("usage: STATS_PASSWORD=… node tools/js-error-e2e.mjs <baseUrl> <page>");
  process.exit(2);
}
const marker = `e2e-${process.env.GITHUB_SHA || Date.now()}`;

const chromePath = [
  process.env.CHROME,
  "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
  "/usr/bin/google-chrome",
  "/usr/bin/google-chrome-stable",
  "/usr/bin/chromium",
  "/usr/bin/chromium-browser",
].find(p => p && existsSync(p));
const sleep = ms => new Promise(r => setTimeout(r, ms));
// Interrupted, a program of node is over without an "exit" event, and leaves what it started: it is told to exit instead
for (const [signal, number] of Object.entries({ SIGHUP: 1, SIGINT: 2, SIGTERM: 15 }))
  process.on(signal, () => process.exit(128 + number));
// Chrome chooses its port, and writes it in its profile: two of them never share one
const profile = mkdtempSync(join(tmpdir(), "e2e-"));
const chrome = spawn(
  chromePath,
  ["--headless=new", "--remote-debugging-port=0", "--no-sandbox", `--user-data-dir=${profile}`, "about:blank"],
  { stdio: "ignore" },
);
process.on("exit", () => chrome.kill());

async function errorCount() {
  const r = await fetch(`${baseUrl}/stats?format=json&days=1`, {
    headers: { authorization: "Basic " + Buffer.from(`e2e:${password}`).toString("base64") },
  });
  if (!r.ok) throw new Error(`GET /stats answered ${r.status}`);
  const { counts } = await r.json();
  return counts
    .filter(c => c.kind === "js-error" && c.name.startsWith(page + " — ") && c.name.includes(marker))
    .reduce((n, c) => n + c.count, 0);
}

let code = 1;
try {
  let targets;
  for (let i = 0; i < 100 && !targets; i++) {
    try {
      const port = readFileSync(join(profile, "DevToolsActivePort"), "utf8").split("\n")[0];
      targets = await (await fetch(`http://127.0.0.1:${port}/json`)).json();
    } catch {
      await sleep(200);
    }
  }
  const ws = new WebSocket(targets.find(t => t.type === "page").webSocketDebuggerUrl);
  await new Promise(r => (ws.onopen = r));
  let id = 0;
  const pending = new Map();
  ws.onmessage = e => {
    const m = JSON.parse(e.data);
    if (m.id && pending.has(m.id)) {
      pending.get(m.id)(m.result ?? { error: m.error });
      pending.delete(m.id);
    }
  };
  const send = (method, params = {}) =>
    new Promise(r => {
      const i = ++id;
      pending.set(i, r);
      ws.send(JSON.stringify({ id: i, method, params }));
    });

  const before = await errorCount();
  await send("Page.enable");
  await send("Page.navigate", { url: baseUrl + page });
  await sleep(1500);
  const loaded = (await send("Runtime.evaluate", { expression: "typeof navigator.sendBeacon", returnByValue: true }))
    .result?.value;
  if (loaded !== "function") throw new Error("the page did not load in Chrome");
  await send("Runtime.evaluate", { expression: `setTimeout(() => { throw new Error(${JSON.stringify(marker)}); })` });

  let after = before;
  for (let i = 0; i < 20 && after <= before; i++) {
    await sleep(500);
    after = await errorCount();
  }
  if (after > before) {
    console.log(`The error raised on ${page} was counted (${marker}: ${before} → ${after})`);
    code = 0;
  } else {
    console.error(
      `The error raised on ${page} was not counted (${marker}): js/errors.js, POST /js-error or the counts`,
    );
  }
} catch (e) {
  console.error("End-to-end test of the JavaScript errors failed: " + e.message);
}
process.exit(code);
