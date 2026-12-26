-- How late the sound ran in the newest 1,000 sessions, per device and path: our own target and the device's part (ms), how often
-- Auto raised the target and at which speed, and the crackles. Sessions from apps without the numbers count as unknown.
-- Reads at most 2,000 rows (the newest sessions by rowid, and their reports by key), whatever the table holds.
WITH newest AS (
  SELECT report, seconds, underruns, json_extract(diagnostics, '$.sound') AS sound FROM sessions
  WHERE rowid > (SELECT max(rowid) FROM sessions) - 1000
)
SELECT r.model, json_extract(n.sound, '$.mode') AS mode, json_extract(n.sound, '$.burstMs') AS burst_ms, json_extract(n.sound, '$.out') AS out,
       count(*) AS sessions, count(DISTINCT r.install) AS installs, sum(n.sound IS NULL) AS unknown,
       round(avg(json_extract(n.sound, '$.start'))) AS start_ms, round(avg(json_extract(n.sound, '$.end'))) AS end_ms,
       max(json_extract(n.sound, '$.high')) AS highest_ms,
       round(avg(json_extract(n.sound, '$.device'))) AS device_ms, max(json_extract(n.sound, '$.deviceMax')) AS device_max_ms,
       sum(json_extract(n.sound, '$.raisedSlow')) AS raised_under_97, sum(json_extract(n.sound, '$.raisedNear')) AS raised_97_to_99,
       sum(json_extract(n.sound, '$.raisedFull')) AS raised_full_speed, sum(json_extract(n.sound, '$.changes') > 0) AS path_changed,
       round(sum(n.underruns) * 60.0 / nullif(sum(n.seconds), 0), 2) AS underruns_a_min
FROM newest n JOIN reports r ON r.id = n.report
GROUP BY r.model, mode, burst_ms, out ORDER BY sessions DESC LIMIT 60;
