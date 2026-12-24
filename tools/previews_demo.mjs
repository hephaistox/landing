// The link preview (og:image) of the Monte-Carlo demonstrator, in each language (socle:REQ-REF-007): its last scene,
// once the 500 000 draws are done, rather than its empty first scene. Chrome, driven through its debugging protocol,
// clicks « Go to the end », waits for the draws to end, and captures the page at 1600 × 840 pixels (the layout
// visitors see on a computer); tools/previews.sh then brings it to 1200 × 630 and compresses it. The pages
// articles/montecarlo.html and articles/automaton.html declare it.
//
//   node tools/previews_demo.mjs [base url] [directory]
//
// Needs Node 22+ and Chrome ($CHROME, or the usual places).
import { spawn } from "node:child_process";
import { existsSync, mkdirSync, mkdtempSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

const base = process.argv[2] || "https://hephaistox.fr";
const dir = process.argv[3] || "resources/public/images/preview";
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
  const port = 9400 + Math.floor(Math.random() * 500);
  const chrome = spawn(
    chromePath(),
    [
      "--headless=new",
      `--remote-debugging-port=${port}`,
      "--no-sandbox",
      "--hide-scrollbars",
      "--force-device-scale-factor=1",
      `--user-data-dir=${mkdtempSync(join(tmpdir(), "preview"))}`,
      "about:blank",
    ],
    { stdio: "ignore" },
  );
  try {
    let tabs;
    for (let i = 0; i < 100 && !tabs; i++) {
      try {
        tabs = await (await fetch(`http://127.0.0.1:${port}/json`)).json();
      } catch {
        await sleep(200);
      }
    }
    if (!tabs) throw new Error("Chrome did not start");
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
    const url = `${base}/${lang}/articles/montecarlo.html`;
    await send("Page.navigate", { url });
    // The demonstrator is mounted once its script has run: wait for its buttons
    let ready = false;
    for (let i = 0; i < 60 && !ready; i++) {
      ready = await evaluate("document.querySelectorAll('#demo-montecarlo button').length > 4");
      if (!ready) await sleep(500);
    }
    if (!ready) throw new Error(`${url}: the demonstrator did not start`);
    // « Go to the end » is the fifth button of its control bar, whatever the language
    await evaluate("document.querySelectorAll('#demo-montecarlo button')[4].click()");
    // Its draw counter, the « n / total » with the largest total (the scene counter reads « 17 / 17 » first),
    // reads « total / total » once every draw is done
    let done = false;
    for (let i = 0; i < 120 && !done; i++) {
      done = await evaluate(`(() => {
        const counters = [...document.getElementById('demo-montecarlo').innerText.replace(/\\s/g, '')
                                     .matchAll(/(\\d+)\\/(\\d+)/g)].map(m => [+m[1], +m[2]]);
        if (!counters.length) return false;
        const [n, total] = counters.reduce((a, b) => (b[1] > a[1] ? b : a));
        return total > 0 && n === total; })()`);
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
for (const lang of ["fr", "en"]) await capture(lang);
process.exit(0);
