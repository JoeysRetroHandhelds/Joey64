// What to answer when D1 refuses a read or a write: a 503 the app tries again after, not an uncaught error.

/** Seconds to 00:00 UTC, when the day's limits (ours and D1's free plan's) start over. */
export function secondsToMidnight(now = new Date()) {
  const next = Date.UTC(now.getUTCFullYear(), now.getUTCMonth(), now.getUTCDate() + 1);
  return Math.max(60, Math.ceil((next - now.getTime()) / 1000));
}

/** D1's own text for the free plan's 5 million rows read or 100,000 written a day (its docs, "Debug D1"). */
const DAILY = /daily row (read|write) limit/i;
/** A wrong statement or a broken rule is our bug: it stays an uncaught error, so it shows in the Worker's errors. */
const OURS = /SQLITE_(ERROR|CONSTRAINT|MISMATCH|RANGE)/;

/** Seconds to wait when [e] is D1 refusing (its daily limit, or overloaded, reset, unreachable), or null if it isn't. */
export function refusedFor(e, now = new Date()) {
  const m = String(e?.message ?? e);
  if (DAILY.test(m)) return secondsToMidnight(now);
  return /^D1_ERROR\b/.test(m) && !OURS.test(m) ? 600 : null;
}
