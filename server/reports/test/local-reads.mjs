// See local-reads.sh. node test/local-reads.mjs old|new|rollout <times today's traffic>: starts wrangler's local runtime
// (its miniflare) with an empty database of its own and local-reads.worker.js in it. No account, nothing live.
import { readFileSync } from "node:fs";
import { createRequire } from "node:module";

const [mode, times = "1"] = process.argv.slice(2);
const from = createRequire(createRequire(import.meta.url).resolve(process.env.WRANGLER));
const { build } = from("esbuild");
const { Miniflare } = from("miniflare");
const sql = (p) => readFileSync(p, "utf8").replace(/\r/g, "");

const { outputFiles } = await build({ entryPoints: ["test/local-reads.worker.js"], bundle: true, format: "esm", write: false, logLevel: "error" });
const mf = new Miniflare({
  modules: true, script: outputFiles[0].text, compatibilityDate: "2026-08-01",
  d1Databases: ["DB"], r2Buckets: ["LOGS", "STATES"],
  bindings: { SCHEMA: sql("schema.sql"), OLD_SCHEMA: sql(".wrangler/reads/old/schema.sql"), MIGRATION: sql("migrations/0020-read-costs.sql"), RECOUNT: sql("queries/recount-logs.sql") },
});
const res = await mf.dispatchFetch(`http://local/?mode=${mode}&times=${times}`);
console.log(await res.text());
await mf.dispose();
process.exit(res.ok ? 0 : 1);
