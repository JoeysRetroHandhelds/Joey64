"""Read a single newly created Joey64 session using the caller's run-as adapter.

Call before = snapshot(dev.app) before launching, then read_session(dev.app,
before, pid, minimum_stats=17) after the measured window. The caller owns its
slot, transport, build verification and workload-specific acceptance criteria.
Do not print the returned private log or put it in a shared report.
"""
from dataclasses import dataclass, field
import re
from typing import Callable

RunAs = Callable[[str], str]
_NAME = re.compile(r"([0-9]{8}-[0-9]{6}-([1-9][0-9]{0,9}))-app\.log")
_END = "__JOEY64_READ_COMPLETE__"
_LIST = ('if [ -d files/logs ]; then ls -1 files/logs || exit 1; fi; '
         'echo ' + _END)


class EvidenceError(ValueError):
    """Evidence is missing or ambiguous. Never fall back to a different session."""


@dataclass(frozen=True)
class Session:
    name: str
    stats: int
    text: str = field(repr=False)


def _read(app: RunAs, command: str) -> str:
    try:
        raw = app(command).replace("\r\n", "\n").rstrip("\n")
    except Exception:
        raise EvidenceError("run-as read failed") from None
    payload, _, marker = raw.rpartition("\n")
    if marker != _END or _END in payload:
        raise EvidenceError("incomplete run-as response")
    return payload


def snapshot(app: RunAs) -> frozenset:
    """Record names only, even before the first session exists."""
    lines = _read(app, _LIST).splitlines()
    if any("/" in line or any(c.isspace() for c in line) for line in lines):
        raise EvidenceError("unexpected directory listing")
    return frozenset(line for line in lines if _NAME.fullmatch(line))


def read_session(app: RunAs, before: frozenset, pid, *, minimum_stats: int) -> Session:
    """Select by fresh filename and verify the embedded header before returning text."""
    pid = str(pid)
    if not re.fullmatch(r"[1-9][0-9]{0,9}", pid):
        raise EvidenceError("expected one positive PID")
    if not isinstance(minimum_stats, int) or minimum_stats < 1:
        raise ValueError("require a positive stats threshold")
    fresh = snapshot(app) - before
    matches = [f for f in fresh if _NAME.fullmatch(f)[2] == pid]
    if len(matches) != 1:
        raise EvidenceError("expected exactly one new app log for the PID")
    name = matches[0]
    session = _NAME.fullmatch(name)[1]
    # Only a strict filename from the parsed listing reaches the command.
    # A separate newline before the marker exposes a torn final record.
    text = _read(app, f"cat files/logs/{name} && echo && echo {_END}")
    if not text.endswith("\n"):
        raise EvidenceError("partial final log line")
    prefix = r"^\d\d-\d\d \d\d:\d\d:\d\d\.\d{3} +(\d+) +\d+ [A-Z] "
    pids = set(re.findall(prefix, text, re.M))
    if pids != {pid}:
        raise EvidenceError("mismatched log process")
    headers = re.findall(prefix + r"Joey64: log: session (\S+)$", text, re.M)
    if headers != [(pid, session)]:
        raise EvidenceError("missing, mismatched or mixed session header")
    stats = sum(bool(re.match(prefix + r"joey64host: stats: [0-9]+(?:\.[0-9]+)? emu fps,", line))
                for line in text.splitlines())
    if stats < minimum_stats:
        raise EvidenceError("insufficient stats samples")
    return Session(session, stats, text)
