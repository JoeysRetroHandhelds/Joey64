-- Sets the running total of log_bytes and today's count of logs to what the tables hold: right after a deploy of the
-- Worker that uses them (migrations/0020-read-costs.sql), for logs the Worker before it took meanwhile. Reads every
-- session once; safe to run again. The daily cleanup does the first part too.
UPDATE totals SET value = (SELECT coalesce(sum(log_bytes), 0) FROM sessions WHERE log_bytes IS NOT NULL) WHERE name = 'log_bytes';
UPDATE days SET logs = (SELECT count(*) FROM logs_sent l WHERE l.day = days.day) WHERE day = date('now');
