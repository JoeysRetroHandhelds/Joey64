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
