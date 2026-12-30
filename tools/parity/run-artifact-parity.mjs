#!/usr/bin/env node
/**
 * Parity harness for the Fleet Commander intelligence kernel.
 *
 * It does not re-implement the driver's formulas. It loads HIS page, pulls the
 * algorithm registry out of it, runs the entries of one family against a fixed
 * snapshot, and records what the page itself produced. That record is the
 * fixture the Kotlin tests must reproduce, so the test compares our port with
 * the page rather than with our own reading of it.
 *
 * Usage:
 *   node tools/parity/run-artifact-parity.mjs [--layer 2] [--write-kotlin PATH] [--out PATH]
 *
 * The page is expected at
 *   android-native/docs/intelligence-source-page-2026-12-26.html
 * (the file the driver sent on 2026-12-26, committed byte-exact).
 */
import fs from "node:fs";
import path from "node:path";
import process from "node:process";

const repoRoot = path.resolve(new URL("../..", import.meta.url).pathname);
const args = process.argv.slice(2);
const argOf = (flag, fallback) => {
  const i = args.indexOf(flag);
  return i >= 0 && i + 1 < args.length ? args[i + 1] : fallback;
};
const layer = Number(argOf("--layer", "2"));
const pagePath = path.resolve(
  repoRoot,
  argOf("--page", "android-native/docs/intelligence-source-page-2026-12-26.html"),
);
const outPath = argOf("--out", "");
const kotlinPath = argOf("--write-kotlin", "");

const page = fs.readFileSync(pagePath, "utf8");

/** Pull the helper chain and the registry factory out of the minified bundle. */
function loadRegistry(source) {
  const helperStart = source.indexOf("i=(n)=>Math.max(0,Math.min(100,");
  if (helperStart < 0) throw new Error("helper chain not found in the page");
  const factoryStart = source.indexOf("var b=(n,u,r,y,f,o,w)=>(", helperStart);
  if (factoryStart < 0) throw new Error("registry factory not found in the page");
  const helpers = source.slice(helperStart, factoryStart).replace(/,\s*$/, "");
  const factoryEnd = source.indexOf(",y1=[", factoryStart);
  if (factoryEnd < 0) throw new Error("registry array not found in the page");
  const factory = source.slice(factoryStart, factoryEnd);
  return { helpers, factory };
}

/** Read one `b("id", ...)` call out of the page with balanced parentheses. */
function readCall(source, id) {
  const needle = `b("${id}",`;
  const start = source.indexOf(needle);
  if (start < 0) throw new Error(`registry entry ${id} not found`);
  let depth = 0;
  let inString = null;
  for (let i = start; i < source.length; i += 1) {
    const ch = source[i];
    if (inString) {
      if (ch === "\\") i += 1;
      else if (ch === inString) inString = null;
      continue;
    }
    if (ch === '"' || ch === "'" || ch === "`") inString = ch;
    else if (ch === "(") depth += 1;
    else if (ch === ")") {
      depth -= 1;
      if (depth === 0) return source.slice(start, i + 1);
    }
  }
  throw new Error(`unbalanced call for ${id}`);
}

const ids = [
  // family 1
  "ema", "sma", "wma", "kalman", "median-filter", "iqr", "zscore", "cusum", "entropy", "freshness",
  // family 2
  "egp-km", "egp-hour", "marginal", "breakeven", "margin-safety", "sharpe", "var", "kelly", "pareto", "opportunity",
  // family 3
  "linreg", "holt", "decomp", "seasonality", "arima", "bayes-conf", "montecarlo", "cone", "logistic", "naive-bayes",
  // family 4
  "knapsack", "dp-plan", "astar", "dijkstra", "genetic", "annealing", "topsis", "ahp", "weighted-scoring", "constraint",
  // family 5
  "ucb", "thompson", "eps-greedy", "markov", "qlearning", "fuzzy", "tree", "forest", "gbm", "stacking",
  // family 6
  "knn", "cbr", "kmeans", "dbscan", "corr-matrix", "pca", "mutual-info", "backtest", "brier", "drift",
  // family 7
  "attention", "mlp", "transformer", "council", "fusion-ensemble", "self-audit", "conf-calib", "shap", "meta-learn", "governor",
];

const { helpers, factory } = loadRegistry(page);
const calls = ids.map((id) => readCall(page, id));
const build = new Function(`${helpers};${factory};return [${calls.join(",")}];`);
const definitions = build();

/**
 * The fixed snapshot. Every derived field is computed the way the page itself
 * computes it, so both sides start from the same numbers:
 *   totalNet  = sum(trip.net)                     totalExp  = sum(expense.amount)
 *   totalKm   = sum(trip.km)                      fuelSpent = sum(trip.fuel) + fuel expenses
 *   perKm     = totalKm > 0 ? totalNet / totalKm : 0
 *   perHour   = elapsedHours > 0 ? (totalNet + tips) / elapsedHours : 0
 * `tips` is zero in this snapshot because the page's tip field is not part of the
 * kernel's data yet.
 */
const snapshots = [
  {
    name: "typical",
    nowEpochMillis: 1_790_000_000_000,
    shift: { hours: 8, elapsedHours: 5, target: 500, maxKm: 200, fuelBudget: 300 },
    idleMinutes: 18,
    tips: 0,
    trips: [
      { net: 45, gross: 56, km: 12, fuel: 12 },
      { net: 62, gross: 78, km: 18, fuel: 17 },
      { net: 38, gross: 48, km: 9, fuel: 9 },
      { net: 71, gross: 89, km: 22, fuel: 21 },
      { net: 55, gross: 69, km: 15, fuel: 15 },
      { net: 28, gross: 35, km: 7, fuel: 7 },
      { net: 80, gross: 100, km: 25, fuel: 24 },
      { net: 49, gross: 61, km: 13, fuel: 13 },
    ],
    expenses: [
      { amount: 40, category: "وقود" },
      { amount: 25, category: "صيانة" },
    ],
  },
  {
    // Shift configured but not started: exercises the elapsedHours fallback in
    // egp-hour and the small-sample paths of sharpe, var and kelly.
    name: "shift-not-started",
    nowEpochMillis: 1_790_000_000_000,
    shift: { hours: 8, elapsedHours: 0, target: 500, maxKm: 200, fuelBudget: 300 },
    idleMinutes: 0,
    tips: 0,
    trips: [
      { net: 52, gross: 65, km: 14, fuel: 13 },
      { net: 33, gross: 41, km: 8, fuel: 8 },
    ],
    expenses: [{ amount: 30, category: "وقود" }],
  },
];

function toPageSnapshot(raw) {
  const sum = (list, pick) => list.reduce((total, item) => total + (Number(pick(item)) || 0), 0);
  const totalNet = sum(raw.trips, (t) => t.net);
  const totalKm = sum(raw.trips, (t) => t.km);
  const totalExp = sum(raw.expenses, (e) => e.amount);
  const fuelSpent =
    sum(raw.trips, (t) => t.fuel) +
    sum(raw.expenses.filter((e) => e.category === "وقود" || e.category === "غاز"), (e) => e.amount);
  const elapsedHours = raw.shift.elapsedHours;
  return {
    ...raw,
    trips: raw.trips,
    totalNet,
    totalGross: sum(raw.trips, (t) => t.gross),
    totalKm,
    totalExp,
    net: totalNet - totalExp,
    fuelSpent,
    elapsedHours,
    perKm: totalKm > 0 ? totalNet / totalKm : 0,
    perHour: elapsedHours > 0 ? (totalNet + raw.tips) / elapsedHours : 0,
    target: raw.shift.target,
    maxKm: raw.shift.maxKm,
    fuelBudget: raw.shift.fuelBudget,
    idleMin: raw.idleMinutes,
    shiftActive: true,
    prior: {},
    layerAvg: Array(7).fill(Number.NaN),
  };
}

const runs = snapshots.map((raw) => {
  const snapshot = toPageSnapshot(raw);
  const family = definitions.filter((definition) => definition.layer === layer);
  if (family.length !== 10) throw new Error(`expected 10 definitions in layer ${layer}, found ${family.length}`);
  const rows = family.map((definition) => {
    const result = definition.run(snapshot);
    return {
      id: definition.id,
      arabicName: definition.ar,
      englishName: definition.en,
      inputArabic: definition.input,
      explainArabic: definition.explain,
      score: result?.score,
      value: result?.value,
      confidence: result?.confidence,
    };
  });
  return { name: raw.name, raw, rows };
});

const record = {
  generatedBy: "tools/parity/run-artifact-parity.mjs",
  source: path.relative(repoRoot, pagePath),
  sourceBytes: fs.statSync(pagePath).size,
  layer,
  snapshots: runs.map((run) => ({ name: run.name, snapshot: run.raw, rows: run.rows })),
};

for (const run of runs) {
  console.log(`\n[${run.name}] layer ${layer} - ${run.rows.length} entries`);
  console.log("id\tscore\tconfidence\tvalue");
  console.log(run.rows.map((row) => `${row.id}\t${row.score}\t${row.confidence}\t${row.value}`).join("\n"));
}

if (outPath) fs.writeFileSync(path.resolve(repoRoot, outPath), `${JSON.stringify(record, null, 2)}\n`);

if (kotlinPath) {
  const escape = (text) => String(text).replace(/\\/g, "\\\\").replace(/"/g, '\\"');
  const snapshotBlocks = runs
    .map((run) => {
      const raw = run.raw;
      const fuelExpenses = raw.expenses
        .filter((e) => e.category === "وقود" || e.category === "غاز")
        .reduce((total, e) => total + e.amount, 0);
      const otherExpenses = raw.expenses.reduce((total, e) => total + e.amount, 0);
      const entries = run.rows
        .map(
          (row) =>
            `            ParityRow("${row.id}", ${Number(row.score).toFixed(9)}, ${Number(row.confidence).toFixed(9)}, "${escape(row.value)}"),`,
        )
        .join("\n");
      const constant = (name) => name.toUpperCase().replace(/-/g, "_");
      return `    object ${constant(run.name)} {
        val tripsNet = listOf(${raw.trips.map((t) => t.net.toFixed(1)).join(", ")})
        val tripsKm = listOf(${raw.trips.map((t) => t.km.toFixed(1)).join(", ")})
        val tripsFuel = listOf(${raw.trips.map((t) => t.fuel.toFixed(1)).join(", ")})
        const val OTHER_EXPENSES_EGP = ${otherExpenses.toFixed(1)}
        const val FUEL_EXPENSES_EGP = ${fuelExpenses.toFixed(1)}
        const val ELAPSED_HOURS = ${raw.shift.elapsedHours.toFixed(1)}
        const val TARGET_EGP = ${raw.shift.target.toFixed(1)}
        const val IDLE_MINUTES = ${raw.idleMinutes.toFixed(1)}

        /** What the driver's page produced for this snapshot, verbatim. */
        val rows = listOf(
${entries}
        )
    }
`;
    })
    .join("\n");

  const kotlin = `package com.mosaabai.fleetcommander.intelligence

/**
 * GENERATED FILE - do not edit by hand.
 *
 * Produced by tools/parity/run-artifact-parity.mjs, which runs the driver's own
 * page (${path.relative(repoRoot, pagePath)}) and records what it returns. The Kotlin port must
 * reproduce these numbers exactly; if a constant changes on either side, this fails.
 *
 * Layer ${layer} - the driver's own output for each fixed snapshot below.
 */
object L${layer}ParityFixture {
    data class ParityRow(
        val algorithmId: String,
        val score: Double,
        val confidence: Double,
        val valueArabic: String,
    )

${snapshotBlocks}
}
`;
  fs.writeFileSync(path.resolve(repoRoot, kotlinPath), kotlin);
}

if (outPath) console.log(`\njson  -> ${outPath}`);
if (kotlinPath) console.log(`kotlin-> ${kotlinPath}`);
