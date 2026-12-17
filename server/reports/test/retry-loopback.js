// Host-only companion for ReportDeliveryTest. All rows are synthetic and live in memory.
import { createServer } from "node:http";
import { database } from "./sqlite-fixture.js";
import { validate } from "../src/validate.js";
import { store } from "../src/store.js";

const { sql, db } = database();
let attempts = 0;
const count = table => sql.prepare("SELECT count(*) AS n FROM " + table).get().n;
const server = createServer(async (req, res) => {
  if (req.method !== "POST" || req.url !== "/v1/report") return res.writeHead(404).end();
  try {
    let bytes = 0;
    const chunks = [];
    for await (const chunk of req) {
      bytes += chunk.length;
      if (bytes > 61440) throw Error("oversize client batch");
      chunks.push(chunk);
    }
    const report = validate(JSON.parse(Buffer.concat(chunks).toString()));
    const n = ++attempts;
    // Attempt 2 fails before commit. Attempt 3 commits but loses its acknowledgement.
    if (n !== 2) await store(db, report, "2026-12-16");
    const joined = sql.prepare("SELECT count(*) AS n FROM crashes c JOIN sessions s ON c.session_id=s.event_id").get().n;
    console.log([n, count("sessions"), count("crashes"), joined].join(","));
    res.writeHead(n === 2 || n === 3 ? 503 : 204).end();
  } catch (e) {
    console.log("error " + e.message);
    res.writeHead(400).end();
  }
});
server.listen(0, "127.0.0.1", () => console.log(server.address().port));
process.stdin.resume();
process.stdin.on("end", () => server.close(() => sql.close()));
setTimeout(() => process.exit(1), 60000).unref();
