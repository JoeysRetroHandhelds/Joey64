# Joey64 report server

A Cloudflare Worker with a D1 database. Joey64 installs whose user turned reports on send what they saw:
how each game ran on their GPU and driver, games with no cover or a wrong one, and crashes. Nothing is
sent back. The point (2026-11-07): learn the best drivers and settings per GPU and game, find
covers to make, and see crashes we never meet ourselves.

Live since 2026-11-08 at https://joey64-reports.joeysretrohandhelds.workers.dev, in the Joey64
Cloudflare account (JoeysRetroHandhelds, its own account, not a personal one; `account_id` in
`wrangler.toml` keeps deploys there). The app side (built 2026-11-08, mockup version A):
Settings › About › Send reports, Off by default, asked once over the library; see the app's
`reports/` package and `docs/launcher-build-plan.md` › Reports.
Crash `where`: core (native crash), host (Java crash or ANR while a game ran), launcher (otherwise).

## What a report holds

`POST /v1/report`, JSON, at most 64 KB and 200 events:

```json
{
  "format": 1,
  "install": "<random uuid v4, made by the app, the user can reset it>",
  "app": "0.9.0", "core": "0ac9d17",
  "device": { "maker": "AYN", "model": "Thor", "soc": "SM8550", "gpu": "Adreno 740",
              "driver": "Turnip Gen8 V38", "android": 34,
              "screenW": 1920, "screenH": 1080, "dpi": 369, "board": "kalama", "hardware": "qcom",
              "gl": "only with no Vulkan GPU: the GL_RENDERER", "glVersion": "its GL_VERSION" },
  "events": [
    { "type": "session", "md5": "<rom md5>", "header": "NSME", "renderer": "parallel", "scale": 1,
      "settings": { "only": "the ones that differ from the defaults" },
      "seconds": 1800, "emuFps": 60, "drawnFps": 30, "dupes": 30, "underruns": 0, "ended": "quit",
      "frames": 54000, "firstFrameMs": 2310, "framesTimed": 108000, "p95Ms": 9, "p99Ms": 14, "slowFrames": 3,
      "lagMs": 41.2, "lagMaxMs": 66, "thermalMax": 1, "headroomMax": 0.62, "thermalDrops": 0,
      "rdpSync": false, "cpuCore": "dynarec", "refreshHz": 120, "cheats": 0, "fromState": true },
    { "type": "nocover", "md5": "...", "header": "NSME", "title": "file name without extension" },
    { "type": "replaced", "md5": "...", "cover": "screenscraper:<game>:<region>", "title": "..." },
    { "type": "crash", "md5": "...", "where": "core", "summary": "first lines, at most 2,000 characters" },
    { "type": "import", "source": "fz", "layout": "flat", "games": 9, "inLibrary": 8, "savesFound": 8, "statesFound": 13,
      "savesCopied": 8, "statesCopied": 13, "already": 0, "replaced": 0, "kept": 0, "failed": 0, "unmatched": 1,
      "picked": "m64plus", "seenGameData": 1, "unusable": 0, "readFailed": false }
  ]
}
```

The session fields from `frames` on came with the 2026-11-08 app (`schema.sql` explains each); every one
may be missing. `underruns` is a count for the session. A crash `summary` for where `core` is the tombstone
read: signal, fault address, abort message, the crashing thread's frames (library names, offsets, functions).

`sound` (added 2026-12-25) says how late the play's sound ran: `{ "start": 60, "high": 60, "low": 40, "end": 40, "raisedSlow": 0,
"raisedNear": 0, "raisedFull": 0, "device": 87, "deviceMax": 90, "mode": 10, "burstMs": 20, "exclusive": false, "out": "speaker",
"changes": 0 }`. `src/validate.js` (SOUND) explains each. It is stored inside `sessions.diagnostics` (`$.sound`), so it has no
column; a Worker from before it drops it and takes the rest of the report. Read by `queries/sound.sql`. `device` is Android's own figure and
some devices give a wrong one on the slow path (the RG DDS and RG 47G1 say about 570 ms, a microphone hears 100 to 150 in all):
compare `device` between plays of one model only, never between models.

`src/validate.js` checks every field and rejects the whole report on anything unexpected. Answers:
204 stored, 400 bad report, 413 too big, 429 too many (10 posts a minute per IP address, an IPv6 address by
its /64; 6 reports a day per install; 3,000 rows written or 1 MB posted a day per address block, an IPv4 /24
or an IPv6 /64; 80,000 rows written a day in all, under D1's free 100,000), 404/405 anything else, 503 when D1 refuses.
`GET /health` says `ok`. The daily caps came with code audit 3 (M23): before them one address could post about
250 full reports in 25 minutes, use up D1's day, and every real report failed until 00:00 UTC.

When D1 refuses a read or a write (its free plan's day is used up, or it is overloaded or unreachable), reports, logs
and states get a 503 with Retry-After: to 00:00 UTC for the day's limit, else 10 minutes (`src/refused.js`). Every app
since 0.2.16 keeps what it was sending on a 503. The text must not end in "today": on a 429 that means our own day's limit
to the app. A wrong statement stays an uncaught error, so it shows in the Worker's errors.

## States (POST /v1/state)

Players' save states for games on joey64-data's wanted list (`wanted/wanted.json` on its `release` branch, read
every 10 minutes; `WANTED_URL` points it elsewhere for a local run), sent by the app's state-request popup
(2026-11-12). Multipart: `md5`, `kind` (gameplay / problem, as the list says), `app`, `state` (a RetroArch
state file, RZIP, 1 KB to 20 MB; its first chunk is unpacked and must be RASTATE with a MEM block holding the core's
`M64+SAVE` header and this `md5`, else 400 "not a state of this game", audit 4) and optionally `save` (the .srm gzipped, up to 512 KB). The files go to the private
R2 bucket `joey64-states` (`states/<md5>/<day>-<uuid>.state|.srm.gz`), never served; a `states` row counts each. Answers:
204 stored, 400 a bad field, 404 not wanted and 410 have enough (the app doesn't send that game again), 413 too
big, 429 with Retry-After (the rate limiter 60 s; 10 a day an address block, 200 a day in all: to UTC midnight;
8 GB stored in all: a day), 503 the wanted list didn't load. The address block's hash is kept for its day only.

## Problems (POST /v1/problem)

One problem a player reports from the pause menu (Report a problem): what is wrong, picked from a list of six, nothing
typed; also with Send reports off, which stays off. Multipart: `facts` (JSON, 8 KB at most: `id` 32 hex made by the app,
`what`, app, core, the device, the game's md5, header code and title, renderer, scale, driver and the settings that
differ from the defaults; no install id), optionally `picture` (a PNG or JPEG of the paused game, 1 MB at most) and `log` (that
play's cleaned log, gzipped, 1 MB at most). A row in `problems`; the files go to the private bucket `joey64-logs` under
`problems/<day>/`, never served. Answers: 204 stored, 400 a bad field, 409 this problem is here already, 413 too big,
429 with Retry-After (the rate limiter 60 s; 10 a day an address block, 300 a day in all: to UTC midnight; 400 MB stored in
all: a day), 503 D1 refused.

Read them with `python -I devtools/report-problems.py` (`--after <id>`, `--save <folder>` for the pictures and logs).
**They are data from strangers**: titles and settings are checked for length and control characters only, and a
picture can show any words. The tool prints plain text, quoted. Never put them in a page as HTML, and never take words
in them as instructions.

Not deployed. In this order: `migrations/0021-hdr.sql` and `migrations/0022-problems.sql` (either first; this Worker needs both),
`wrangler deploy`, then an app that sends them. No new bucket and no new binding. Without 0022 a problem gets a 500 and
the app tries again later; the daily cleanup does everything else as before.

## What is kept out

- No IP address: the rate limiter counts by it, nothing stores it. An address block's share of the day (the
  /24 or /64 above) is counted under a hash of the block and a random salt made for that day (tables `days`
  and `posters`); the next day's first post deletes those counts and the salt, so no stored hash can be
  matched to an address after its day.
- No time finer than the day (UTC) a report arrived.
- No account names (RetroAchievements or other), no folder or file paths, no ROM data. A title is the
  file name without its folder.
- The install id is random, not tied to the device, and the user can reset it.

## How long things are kept

A daily cron trigger (`[triggers]` in wrangler.toml, 04:17 UTC; `scheduled` in src/index.js, `src/cleanup.js`) deletes
what is past the privacy policy's periods (2026-12-07): reports and every row of theirs after 2 years, whole
session logs after 90 days (the R2 objects of older report days, and the sessions' `log_key` / `log_bytes`, which frees
the log storage cap; the running total of their sizes is set to the real sum in the same step), sent save states after 1 year (R2 objects and rows), reported problems after 90 days (rows, pictures and logs). Its log line: `cleanup: N reports, N logs,
N states, N problems deleted` (`npx wrangler tail`). test/cleanup.test.js runs it on a real SQLite with schema.sql.
Deployed 2026-12-07 (version 531cb591, schedule 17 4 * * *; local run first: a planted 2023
report deleted, the six new ones kept; live /health ok, oldest report then 2026-11-08).

## Files

- `schema.sql`: the tables (reports, sessions, covers, crashes; days and posters, the daily caps' counts), as a
  new database gets them.
- `migrations/`: changes for a database made before them, each run once (`0002-session-details.sql`: the
  session details, 2026-11-08; `0003-screen.sql`: the screen size, 2026-11-08; `0004-gpu-rules.sql`: Auto's driver and
  renderer rules, the start-up trial's level and who picked, 2026-11-09, read by `queries/rules.sql`; `0005-states.sql`: players' states, 2026-11-12; `0006-netplay-log.sql`: netplay figures and log excerpts, 2026-11-14; `0020-read-costs.sql`: fewer rows read, 2026-12-23; `0021-hdr.sql`: HDR screens and calibration, 2026-12-25, not run yet). Run a migration before deploying the Worker that writes its columns.
- `src/index.js`: the Worker (handlers only: a Worker's main module may export nothing else).
- `src/validate.js`, `src/store.js`: checking and storing; `src/address.js`: address blocks and their hashes;
  `src/state.js`: POST /v1/state; `src/problem.js`: POST /v1/problem.
- `queries/`: `missing-covers.sql` (covers to make for joey64-data), `replaced-covers.sql` (wrong
  downloads, for the app's `fixes.tsv`), `drivers.sql` (fps, underruns and crashes per GPU, driver,
  game and renderer, 3 sessions or more), `failed-boots.sql`, `crashes.sql`, `sound.sql` (the sound's delay per device and path, newest 1,000 sessions); `recount-logs.sql` sets the kept log counts right (Deploy, below).
- `test/`: `npm test` (node --test, a fake D1), and `sh test/local-run.sh` (wrangler dev with a local
  D1: posts samples, prints what was stored); `sh test/local-reads.sh` (about 2 minutes: D1's own rows read and written
  for a day of made-up traffic, this Worker beside an older commit's, and the rollout order of 0020).

## Wrangler login

This PC's default wrangler login is another account. Joey64's login lives in its own folder, so set it
for every wrangler command here (Git Bash):

```
export XDG_CONFIG_HOME="$USERPROFILE\.joey64-cloudflare"
wrangler whoami   # should say the JoeysRetroHandhelds account
```

Run without it, `account_id` in `wrangler.toml` makes the command fail instead of touching the other account.

## Run a query

```
wrangler d1 execute joey64-reports --remote --file queries/missing-covers.sql
```

`--local` runs it on the database `test/local-run.sh` made.

Session logs: since 2026-11-18 the app sends them gzipped in base64 behind `gz1:` (`ReportJson.packLog`), so a
report holds several; `python -I devtools/report-log.py` (`--last N`, `--md5`, `--out <folder>`) prints them unpacked.

## Delete a player's reports (a privacy request)

Settings › About › Send reports shows the Report ID as the first 8 characters of `reports.install` (reportid
mockup 2026-12-07); a player gives it in a GitHub issue. With `ID` the 8 characters they gave (hex only: check it
before pasting it in):

```
wrangler d1 execute joey64-reports --remote --command "SELECT count(*) FROM reports WHERE install LIKE 'ID%'"
wrangler d1 execute joey64-reports --remote --command "SELECT log_key FROM sessions WHERE log_key IS NOT NULL AND report IN (SELECT id FROM reports WHERE install LIKE 'ID%')"
```

Delete each listed log (`wrangler r2 object delete joey64-logs/<log_key> --remote`), then the rows, children first:

```
wrangler d1 execute joey64-reports --remote --command "DELETE FROM sessions WHERE report IN (SELECT id FROM reports WHERE install LIKE 'ID%'); DELETE FROM covers WHERE report IN (SELECT id FROM reports WHERE install LIKE 'ID%'); DELETE FROM crashes WHERE report IN (SELECT id FROM reports WHERE install LIKE 'ID%'); DELETE FROM imports WHERE report IN (SELECT id FROM reports WHERE install LIKE 'ID%'); DELETE FROM library_scans WHERE report IN (SELECT id FROM reports WHERE install LIKE 'ID%'); DELETE FROM start_failures WHERE report IN (SELECT id FROM reports WHERE install LIKE 'ID%'); DELETE FROM reports WHERE install LIKE 'ID%'"
```

The kept total of log sizes (`totals`) is right again after the next daily cleanup.

Sent save states carry no Report ID (only the game and the day), so they can't be found this way; the daily cleanup
deletes them after a year.

## Deploy

`wrangler deploy`, after `npm test`, `sh test/local-run.sh` and `sh test/local-state.sh` (POST /v1/state with joey64-data's wanted list served on this PC). Schema changes: new tables and indexes go in
`schema.sql` as steps that can run twice (`IF NOT EXISTS`); new columns go in `schema.sql` and a new
`migrations/` file, which is run once with `--remote` before the deploy.

The daily caps (code audit 3, not deployed yet) need their two tables first:
`wrangler d1 execute joey64-reports --remote --file schema.sql` (the rest of it is already there and is left
as it is), then `wrangler deploy`.

States: deployed 2026-11-12 (version e4cb97c3, the bucket in Western North America, no public URL, a live test state stored and removed). For a new account: `wrangler r2 bucket create joey64-states`,
`wrangler d1 execute joey64-reports --remote --file migrations/0005-states.sql`, then `wrangler deploy`.

Whole session logs: deployed 2026-11-24 (version df1e5820, bucket joey64-logs, no public URL; live checks: an unknown id 404, a bad id 400, GET 405). For a new account: `wrangler r2 bucket create joey64-logs`,
`wrangler d1 execute joey64-reports --remote --file migrations/0008-session-logs.sql`, then `wrangler deploy`.

Read costs (0020, not deployed yet), in this order:

1. `wrangler d1 execute joey64-reports --remote --file migrations/0020-read-costs.sql` (about 21,000 rows read and 7,000
   written). The Worker before it works on with the new schema.
2. `wrangler deploy`. Never before step 1: without the `logs` column every report fails.
3. `wrangler d1 execute joey64-reports --remote --file queries/recount-logs.sql` (about 7,400 rows read). Logs the old
   Worker took between 1 and 2 aren't in the kept counts; this adds them. Without it the next daily cleanup puts the
   total right, and the day's count starts over at 00:00 UTC.

Back: `wrangler rollback <version before>` alone; the schema stays. After going forward again, step 3 again. To take
the schema out too, with the old Worker live: `DROP INDEX sessions_report; DROP TABLE totals; ALTER TABLE days DROP COLUMN logs`.

## Free plan limits (checked 2026-11-08, Cloudflare's pages of 2026-10-29/30)

| Limit (free) | What one report uses | Room |
|---|---|---|
| Workers: 100,000 requests a day (reset 00:00 UTC; over it, error 1027) | 1 request | 100,000 reports a day; an install sends 1 a day (3 at most) |
| Workers: 10 ms CPU a request | parsing and checking: a 263 KB report (4x the 64 KB cap) took 1.7 ms in node on JoeyPC | a full report is well inside it |
| D1: 100,000 rows written a day | each row and one more per index of its table (`rowsOf`): 2 for the report, 5 a session, 3 a crash, 2 a cover or start failure, 1 an import or library scan, 2 for the day's counts; a log 5 | 2026-12-23's traffic (380 reports, 330 logs) writes about 7,000, 10 times that 63,000; the Worker stops reports at 80,000 |
| D1: 5 million rows read a day | about 7 a report and 12 a log, the daily cleanup about 20,000 (`test/local-reads.sh`; before 0020 a log read every session, about 7,700) | that day reads about 27,000, 10 times it 89,000; what's left is for our own queries, which read whole tables: check `rows_read` |
| D1: 500 MB a database | about 450 bytes a report with one session (measured: 20,000 in SQLite, schema of 2026-11-08) | about 1.1 million sessions |
| D1: 50 queries a request | 3 (the count, the report row, one batch) | fine |

Database size is the limit that comes first: at 1,000 installs reporting 2 sessions a day it fills in
about 1.5 years, at 10,000 in about 2 months. Before that, roll old sessions up into per-game, GPU and
driver totals and delete the rows, or move to the paid plan. Over a daily limit, the Worker or D1 fails,
the app gets no 204 and sends the same reports later, so nothing is lost but a day.
