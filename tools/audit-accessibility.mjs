#!/usr/bin/env node
// audit-accessibility.mjs <report>: exits 1 when the audit found a WCAG 2.2 A or AA defect on a page, and names it
// (socle:REQ-WAC-005). The other thresholds of the report are published, met or not (REQ-LND-012): they stop nothing.
import { readFileSync } from "node:fs";

const report = JSON.parse(readFileSync(process.argv[2], "utf8"));
const measured = [...report.results, ...report.accessibility.results];
if (!measured.length) {
  console.error("The report measures no page");
  process.exit(1);
}
const defective = measured.filter(r => r.accessibility.defects > 0);
for (const r of defective)
  console.error(`${r.page} (${r.mode}, ${r.width || 1366} px): ${JSON.stringify(r.accessibility)}`);
console.log(`Accessibility: ${defective.length} of ${measured.length} measures with a defect`);
process.exit(defective.length ? 1 : 0);
