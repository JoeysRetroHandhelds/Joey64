import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";

export function database() {
  const sql = new DatabaseSync(":memory:");
  const schema = readFileSync(new URL("../schema.sql", import.meta.url), "utf8");
  sql.exec(schema);
  const db = {
    prepare: query => ({ bind: (...args) => ({
      first: () => sql.prepare(query).get(...args),
      run: () => sql.prepare(query).run(...args)
    }) }),
    batch: statements => statements.map(s => s.run())
  };
  return { sql, db };
}

/**
 * D1's calls over a real SQLite with schema.sql, so the SQL runs as written. [refuse](sql): an error to throw instead
 * of running that statement, as D1 does over a limit.
 */
export function d1({ refuse = () => null } = {}) {
  const db = new DatabaseSync(":memory:");
  db.exec(readFileSync(new URL("../schema.sql", import.meta.url), "utf8"));
  const check = (sql) => { const e = out.refuse(sql); if (e) throw new Error(e); };
  const stmt = (sql, args = []) => ({
    sql, args,
    bind: (...a) => stmt(sql, a),
    run: async () => { check(sql); return db.prepare(sql).run(...args); },
    all: async () => { check(sql); return { results: db.prepare(sql).all(...args) }; },
    first: async (col) => { check(sql); const r = db.prepare(sql).get(...args) ?? null; return col ? r?.[col] : r; },
  });
  const out = {
    raw: db, refuse,
    prepare: (sql) => stmt(sql),
    batch: async (list) => { db.exec("BEGIN"); try { for (const s of list) { check(s.sql); db.prepare(s.sql).run(...s.args); } db.exec("COMMIT"); } catch (e) { db.exec("ROLLBACK"); throw e; } },
  };
  return out;
}
