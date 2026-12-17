"""Read-only analysis for a local SQLite copy of Joey64 reports."""
import argparse
import collections
import hashlib
import json
import math
from pathlib import Path
import re
import sqlite3
import subprocess

HEX = re.compile(r"[0-9a-fA-F]{1,128}")
MODULE = re.compile(r"[A-Za-z0-9_.+-]{1,128}")
FRAME = re.compile(r"^#\d+ pc ([0-9A-Fa-f]+)\s+([\w.+-]+)", re.M)
JAVA = re.compile(r"^\s*at ([\w.$<>-]+)\(", re.M)
VERSION = re.compile(r"[a-zA-Z0-9_.+-]{1,80}")


def diagnostics(row):
    try:
        data = json.loads(row.get("diagnostics") or "{}")
        return data if isinstance(data, dict) else {}
    except (ValueError, TypeError):
        return {}


def frames(row):
    text = row["summary"]
    ids = dict(re.findall(r"([\w.+-]+) ([0-9a-fA-F]{16,128})\b",
                          next((s for s in text.splitlines() if s.startswith("build ids: ")), "")))
    items = diagnostics(row).get("frames")
    if not isinstance(items, list) or not items:
        items = [{"module": mod, "buildId": ids.get(mod, ""), "pc": pc} for pc, mod in FRAME.findall(text)]
    for f in items[:24]:
        if not isinstance(f, dict):
            continue
        mod, build, pc = (str(f.get(k) or "") for k in ("module", "buildId", "pc"))
        if MODULE.fullmatch(mod) and HEX.fullmatch(pc) and len(pc) <= 16:
            yield mod, build.lower() if HEX.fullmatch(build) else "", format(int(pc, 16), "x")


class Symbols:
    """Use local files only. Never turn a player-supplied module name into a path."""
    def __init__(self, directory, tools):
        self.files = collections.defaultdict(list)
        self.cache = {}
        self.tools = tools
        if directory:
            for file in directory.rglob("*"):
                if file.is_file() and file.suffix in (".so", ".dbg", ".debug", ".sym"):
                    notes = self.run("llvm-readelf", "-n", file)
                    match = re.search(r"Build ID:\s*([a-fA-F0-9]+)", notes)
                    if match:
                        self.files[match[1].lower()].append(file)

    def run(self, exe, *args):
        tool = str(self.tools / exe) if self.tools else exe
        result = subprocess.run([tool, *args], capture_output=True, text=True, errors="replace", timeout=20)
        return result.stdout if result.returncode == 0 else ""

    def lookup(self, build, pc):
        if len(build) < 16:
            return "missing-id", ""
        matches = [k for k in self.files if k == build or (len(build) == 16 and k.startswith(build))]
        if len(matches) != 1:
            return ("ambiguous" if matches else "unavailable"), ""
        key = matches[0], pc
        if key not in self.cache:
            self.cache[key] = ""
            for file in self.files[key[0]]:
                lines = self.run("llvm-addr2line", "-f", "-C", "-e", file, "0x"+pc).splitlines()
                if len(lines) >= 2 and lines[0] != "??":
                    location = re.split(r"[\\/]", lines[1])[-1]
                    self.cache[key] = lines[0][:200] + " " + location
                    if not location.startswith("??"):
                        break
        return ("exact" if key[0] == build else "legacy-prefix"), self.cache[key]


def signature(row, symbols):
    text = row["summary"]
    diag = diagnostics(row)
    category = diag.get("kind")
    signal = re.search(r"\bsignal (\d+)", text)
    trace = list(frames(row))
    shown = []
    tokens = []
    if trace:
        status = diag.get("status")
        kind = "native-" + (signal[1] if signal else str(status) if isinstance(status,int) and 0 <= status <= 255 else "unknown")
        for mod, build, pc in trace:
            match, symbol = symbols.lookup(build, pc)
            shown.append(dict(module=mod, build=build, pc=pc, match=match, symbol=symbol))
            if match != "ambiguous" and mod not in ("libc.so", "libart.so", "libdl.so", "liblog.so") and len(build) >= 16:
                identity = next(k for k in symbols.files if k.startswith(build)) if match == "legacy-prefix" else build
                tokens.append((mod, identity, pc))
        tokens = tokens[:3]
    else:
        kind = "anr" if category == "anr" or "not responding (ANR)" in text else "java"
        if category == "native" or (not category and "native crash" in text):
            return None, shown
        exc = re.search(r"\b([\w.$]+(?:Exception|Error))\b", text)
        methods = JAVA.findall(text)
        if methods:
            tokens = [exc[1] if exc else "", *methods[:3]]
    # No reliable attribution from a signal number, timestamp or process name alone.
    if not tokens:
        return None, shown
    material = json.dumps([kind, tokens], separators=(",", ":")).encode()
    return kind+"-"+hashlib.sha256(material).hexdigest()[:20], shown


def interval(bad, total):
    if not total:
        return None
    z = 1.96
    p = bad / total
    center = p + z*z/(2*total)
    delta = z*math.sqrt((p*(1-p)+z*z/(4*total))/total)
    return [max(0, (center-delta*x)/(1+z*z/total)) for x in (1, -1)]


def compare(a, b):
    if not a or not b or min(a["sessions"], b["sessions"]) < 100 or b["affected_installs"] < 3:
        return "insufficient evidence"
    return "review increase" if b["wilson95"][0] > a["wilson95"][1] else "no alert"


def analyze(db, symbols, versions):
    groups = {}
    exposure = collections.defaultdict(collections.Counter)
    affected = collections.defaultdict(set)
    links = {}
    seen = set()
    unknown = 0
    for table in ("sessions", "crashes"):
        fields = {r[1] for r in db.execute("PRAGMA table_info("+table+")")}
        required = ["ended"] if table == "sessions" else ["summary"]
        columns = required + sorted(fields & {"app_version","event_id","session_id","diagnostics","header","driver_id"})
        sql = "SELECT r.install," + ",".join("e."+k for k in columns) + " FROM "+table+" e JOIN reports r ON r.id=e.report"
        for raw in db.execute(sql):
            row = dict(zip(["install", *columns], raw))
            uid = row.get("event_id")
            if uid:
                key = (table, row["install"], uid)
                if key in seen:
                    continue
                seen.add(key)
            diag = diagnostics(row)
            version = row.get("app_version") or diag.get("appVersion")
            header = row.get("header")
            driver = row.get("driver_id")
            if table == "crashes" and row.get("session_id"):
                linked = links.get((row["install"], row["session_id"]))
                if linked:
                    play, header, driver, context = linked
                    version = play if play != "unknown" else version
                    diag = {**context, **diag}
            if not isinstance(version, str) or not VERSION.fullmatch(version):
                version = "unknown"
            if table == "sessions":
                if uid:
                    links[row["install"],uid] = version, header, driver, {
                        k:diag[k] for k in ("driverId","driverHash","action","core","appBuild","lifecycle","background","exitMatched") if k in diag}
                counts = exposure[version]
                counts["sessions"] += 1
                category = diag.get("exit")
                if category == "planned" and diag.get("restart") in ("swapWatch","trial","settings"):
                    counts["planned_"+diag["restart"]] += 1
                if category in ("planned","memory","closed","self","signal","killed","unknown","stuck","quit","next","anr","crash"):
                    counts["diagnostic_"+category] += 1
                if row["ended"] in ("crash","anr","gone","signal","stuck","killed"):
                    counts[row["ended"]] += 1
                if row["ended"] == "crash":
                    affected[version].add(row["install"])
                continue
            sig, trace = signature(row, symbols)
            if not sig:
                unknown += 1
                continue
            group = groups.setdefault(sig, dict(events=0, installs=set(), versions=collections.Counter(), trace=trace, context={}))
            # Count only bounded fields. Never output event IDs, install IDs, arbitrary summaries or log lines.
            for key, value, pattern in (
                ("game", header, r"[A-Z0-9]{4}"),
                ("driver", diag.get("driverId") or driver, r"[a-z0-9]{1,16}"),
                ("driverHash", diag.get("driverHash"), r"[a-f0-9]{32}"),
                ("core", diag.get("core"), r"[a-f0-9]{7,64}"),
                ("appBuild", diag.get("appBuild"), r"[a-f0-9]{7,40}"),
                ("lifecycle", diag.get("lifecycle"), r"foreground|paused|background"),
                ("action", diag.get("action"), r"driver|core|startup|shader|stateLoad|stateSave|recovery|render|pause|resume|background|restart"),
            ):
                if isinstance(value,str) and re.fullmatch(pattern,value):
                    group["context"].setdefault(key,collections.Counter())[value] += 1
            for key in ("background","exitMatched"):
                if isinstance(diag.get(key),bool):
                    group["context"].setdefault(key,collections.Counter())[str(diag[key]).lower()] += 1
            group["events"] += 1
            group["installs"].add(row["install"])
            group["versions"][version] += 1
    for g in groups.values():
        g["installs"] = len(g["installs"])
    for v, counts in exposure.items():
        counts.update({"affected_installs":len(affected[v])})
        counts["wilson95"] = interval(counts["crash"], counts["sessions"])
        counts["crashes_per_1000_sessions"] = 1000*counts["crash"]/counts["sessions"]
    result = dict(sessions_by_version=exposure, groups=groups, ungrouped_events=unknown)
    if versions:
        a,b = versions
        if "unknown" in versions or a == b:
            raise ValueError("select two different known versions")
        result["comparison"] = dict(baseline=a, candidate=b, result=compare(exposure.get(a),exposure.get(b)))
    return result


if __name__ == "__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("database", type=Path)
    p.add_argument("--symbols", type=Path)
    p.add_argument("--tools", type=Path)
    p.add_argument("--compare", nargs=2)
    args=p.parse_args()
    with sqlite3.connect(args.database.resolve().as_uri()+"?mode=ro", uri=True) as db:
        db.execute("PRAGMA trusted_schema=OFF")
        print(json.dumps(analyze(db, Symbols(args.symbols,args.tools), args.compare),indent=2,sort_keys=True))
