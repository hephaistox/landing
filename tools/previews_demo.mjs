// The link preview (og:image) of the Monte-Carlo demonstrator, in each language (socle:REQ-REF-007): its last scene,
// once the 500 000 draws are done, rather than its empty first scene. Chrome, driven through its debugging protocol,
// opens it at its last scene, waits for the draws to end, and captures the page at 1600 × 840 pixels (the layout
// visitors see on a computer); tools/previews.sh then brings it to 1200 × 630 and compresses it. The pages
// articles/montecarlo.html and articles/automaton.html declare it.
//
//   node tools/previews_demo.mjs [base url] [directory]
//
// Needs Node 22+ and Chrome ($CHROME, or the usual places).
import { spawn } from "node:child_process";
import { existsSync, mkdirSync, mkdtempSync, readFileSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

const base = process.argv[2] || "https://hephaistox.fr";
const dir = process.argv[3] || "resources/public/images/preview";
// Interrupted, a program of node is over without an "exit" event, and leaves what it started: it is told to exit instead
for (const [signal, number] of Object.entries({ SIGHUP: 1, SIGINT: 2, SIGTERM: 15 }))
  process.on(signal, () => process.exit(128 + number));
const sleep = ms => new Promise(r => setTimeout(r, ms));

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

async function capture(lang) {
  // Chrome chooses its port, and writes it in its profile: two of them never share one
  const profile = mkdtempSync(join(tmpdir(), "preview"));
  const chrome = spawn(
    chromePath(),
    [
      "--headless=new",
      "--remote-debugging-port=0",
      "--no-sandbox",
      "--hide-scrollbars",
      "--force-device-scale-factor=1",
      `--user-data-dir=${profile}`,
      "about:blank",
    ],
    { stdio: "ignore" },
  );
  process.on("exit", () => chrome.kill());
  try {
    let tabs;
    // Chrome answers before its first page is there
    for (let i = 0; i < 100 && !tabs?.some(t => t.type === "page"); i++) {
      try {
        const port = readFileSync(join(profile, "DevToolsActivePort"), "utf8").split("\n")[0];
        tabs = await (await fetch(`http://127.0.0.1:${port}/json`)).json();
      } catch {
        // Not started yet
      }
      await sleep(200);
    }
    if (!tabs?.some(t => t.type === "page")) throw new Error("Chrome did not start");
    const ws = new WebSocket(tabs.find(t => t.type === "page").webSocketDebuggerUrl);
    await new Promise((r, reject) => {
      ws.onopen = r;
      ws.onerror = reject;
    });
    let id = 0;
    const pending = new Map();
    ws.onmessage = e => {
      const m = JSON.parse(e.data);
      if (m.id && pending.has(m.id)) {
        pending.get(m.id)(m);
        pending.delete(m.id);
      }
    };
    const send = (method, params = {}) =>
      new Promise((r, reject) => {
        const i = ++id;
        const timer = setTimeout(() => reject(new Error(`No answer from Chrome to ${method} in 60 s`)), 60000);
        pending.set(i, m => {
          clearTimeout(timer);
          m.error ? reject(new Error(m.error.message)) : r(m.result);
        });
        ws.send(JSON.stringify({ id: i, method, params }));
      });
    const evaluate = async expression =>
      (await send("Runtime.evaluate", { expression, returnByValue: true, awaitPromise: true })).result.value;

    await send("Emulation.setDeviceMetricsOverride", { width: 1600, height: 840, deviceScaleFactor: 1, mobile: false });
    await send("Emulation.setEmulatedMedia", { features: [{ name: "prefers-color-scheme", value: "light" }] });
    await send("Page.enable");
    // Its last scene, asked by the address, without the question about the level of reading nor the voice
    const url = `${base}/${lang}/articles/montecarlo.html?scene=17&level=discovery&voice=off`;
    await send("Page.navigate", { url });
    // Its draws are done once the number of the newest one, the first of the table, stays the same for 3 s
    let done = false;
    for (let i = 0, last = 0, still = 0; i < 180 && !done; i++) {
      const n = await evaluate("+document.querySelector('#demo-montecarlo tbody td')?.textContent || 0");
      still = n > 0 && n === last ? still + 1 : 0;
      last = n;
      done = still >= 6;
      if (!done) await sleep(500);
    }
    if (!done) throw new Error(`${url}: the draws did not end`);
    await sleep(1500); // the last frame of its charts
    const shot = await send("Page.captureScreenshot", { format: "png" });
    const out = join(dir, `montecarlo-${lang}.png`);
    writeFileSync(out, Buffer.from(shot.data, "base64"));
    console.log(`${out}: ${url}, last scene`);
    ws.close();
  } finally {
    chrome.kill();
  }
}

mkdirSync(dir, { recursive: true });
for (const lang of ["fr", "en", "pl"]) await capture(lang);
process.exit(0);
