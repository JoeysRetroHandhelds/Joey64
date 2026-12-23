import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { database } from "./sqlite-fixture.js";
import { good } from "./fixture.js";
import { validate } from "../src/validate.js";
import { store } from "../src/store.js";

const read = (p) => readFileSync(new URL(p, import.meta.url), "utf8");
const columns = (db) => db.prepare("PRAGMA table_info(imports)").all().map((c) => `${c.name} ${c.type}`);

test("an import's folder is stored; an app before it leaves NULL", async () => {
  const { sql, db } = database();
  await store(db, validate(good([
    { type: "import", source: "retroarch", games: 0, picked: "storage", seenRetroArch: 1, seenSaves: 2, unusable: 3, readFailed: false },
    { type: "import", source: "fz", games: 1 },
  ])), "2026-12-23");
  const pick = "SELECT picked, seen_retroarch, seen_m64plus, seen_gamedata, seen_saves, seen_states, unusable, read_failed FROM imports ORDER BY rowid";
  const [a, b] = sql.prepare(pick).all().map((r) => ({ ...r }));
  assert.deepEqual(a, { picked: "storage", seen_retroarch: 1, seen_m64plus: null, seen_gamedata: null, seen_saves: 2, seen_states: null, unusable: 3, read_failed: 0 });
  assert.ok(Object.values(b).every((v) => v === null));
});

test("0009, 0012 and 0019 give the imports table of schema.sql, and rows from before stay", () => {
  const db = new DatabaseSync(":memory:");
  db.exec("CREATE TABLE reports (id INTEGER PRIMARY KEY)");
  db.exec(read("../migrations/0009-imports.sql"));
  db.exec(read("../migrations/0012-import-failed-why.sql"));
  db.exec("INSERT INTO reports (id) VALUES (1); INSERT INTO imports (report, source, games) VALUES (1, 'fz', 9)");
  db.exec(read("../migrations/0019-import-folder.sql"));
  assert.deepEqual(columns(db), columns(database().sql));
  const row = db.prepare("SELECT games, picked FROM imports").get();
  assert.equal(row.games, 9); assert.equal(row.picked, null);
});
