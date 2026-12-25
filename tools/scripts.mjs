// Formats and lints what clj-kondo and zprint do not read: the JavaScript, the style sheets and the shell scripts
// (socle:REQ-DPT-001). Copied into each site by `bb copy` (ext_src.edn), with tools/biome-base.json: change both in
// auto-core.
//
//   node tools/scripts.mjs format      rewrites them, called by `bb format`
//   node tools/scripts.mjs lint        fails on a defect, called by `bb lint`
//
// JavaScript and style sheets go through Biome, those the project's own biome.json names: it extends
// tools/biome-base.json, which asks for no recent syntax: a site serves these scripts as they are written, and errors.js
// must run in a browser the others fail in. The shell scripts are those git tracks, through shfmt then shellcheck; those of .github/ come
// from auto-build: they are linted, and formatted there. Biome and shfmt are npm packages of the project
// (@biomejs/biome, @wasm-fmt/shfmt), shellcheck is installed on the computer (tools/ci-tools.sh in the chain).
import { execFileSync, spawnSync } from "node:child_process";
import { existsSync, readFileSync, writeFileSync } from "node:fs";

const biome = "node_modules/.bin/biome";
const mode = process.argv[2];
if (mode !== "format" && mode !== "lint") {
  console.error("usage: node tools/scripts.mjs format|lint");
  process.exit(2);
}

if (!existsSync(biome) || !existsSync("node_modules/@wasm-fmt/shfmt")) {
  // « Dependencies » formats what it upgrades, none of these files, without the npm packages: only the lint, which
  // « Commit validation » runs too, needs them for sure
  console.error("The npm packages are not installed (npm ci): the JavaScript and the shell scripts are not checked");
  process.exit(mode === "lint" ? 1 : 0);
}

const shellScripts = execFileSync("git", ["ls-files", "*.sh"], { encoding: "utf8" })
  .split("\n")
  .filter(file => file && existsSync(file));

function run(command, args) {
  const { status, error } = spawnSync(command, args, { stdio: "inherit" });
  if (error) console.error(`${command} can't be run: ${error.message}`);
  return status === 0;
}

let ok;
if (mode === "format") {
  const { format } = await import("@wasm-fmt/shfmt");
  ok = run(biome, ["format", "--write"]);
  for (const file of shellScripts.filter(file => !file.startsWith(".github/"))) {
    const source = readFileSync(file, "utf8");
    const formatted = format(source, file, {
      indent: 2,
      binaryNextLine: true,
      switchCaseIndent: true,
      spaceRedirects: true,
    });
    if (formatted !== source) {
      writeFileSync(file, formatted);
      console.log(`Formatted ${file}`);
    }
  }
} else {
  ok = run(biome, ["lint", "--error-on-warnings"]);
  if (shellScripts.length) ok = run("shellcheck", shellScripts) && ok;
}
process.exit(ok ? 0 : 1);
