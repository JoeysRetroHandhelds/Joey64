"""Check generated JSON from a trusted joey64-data tree, without changing its files.

python devtools/check_data_dist.py ../joey64-data --staged
Use --ref HEAD (default) to audit a committed revision instead.
Runs that revision's tools/convert.py in a disposable checkout. No network needed.
"""
import argparse
import hashlib
from pathlib import Path
import subprocess
import sys
import tempfile
import zipfile


def compare(expected, actual):
    for path in sorted(expected.keys() | actual.keys()):
        if path not in expected:
            yield "missing", path
        elif path not in actual:
            yield "obsolete", path
        elif expected[path] != actual[path]:
            yield "changed", path


def digest(data):
    return hashlib.sha256(data).digest()


def check(repo, ref):
    def git(*args):
        return subprocess.check_output(["git", "-C", str(repo), *args])

    tree = (git("write-tree") if ref is None else
            git("rev-parse", "--verify", "--end-of-options", ref + "^{tree}")).decode().strip()
    print("Data tree", tree, flush=True)
    with tempfile.TemporaryDirectory(prefix="j64-dist-") as tmp:
        root = Path(tmp)
        archive = root / "snapshot.zip"
        git("archive", "--format=zip", "--output=" + str(archive), tree, "--",
            "sources", "joey64", "tools", "dist")
        with zipfile.ZipFile(archive) as snapshot:
            expected = {}
            for member in snapshot.infolist():
                if member.filename.startswith("dist/"):
                    if member.filename.endswith(".json"):
                        expected[member.filename] = digest(snapshot.read(member))
                else:
                    snapshot.extract(member, root)
        subprocess.run([sys.executable, "-I", "-B", "-X", "utf8", "tools/convert.py"],
                       cwd=root, check=True, stdout=subprocess.DEVNULL)
        actual = {f.relative_to(root).as_posix(): digest(f.read_bytes())
                  for f in (root / "dist").rglob("*.json")}
        if "dist/index.json" not in actual:
            raise RuntimeError("Converter produced no index")
        errors = list(compare(expected, actual))
        print(len(expected), "tracked,", len(actual), "generated,", len(errors), "differences")
        for kind, name in errors[:20]:
            print(kind, name)
        return int(bool(errors))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("repo", type=Path)
    group = parser.add_mutually_exclusive_group()
    group.add_argument("--ref", default="HEAD")
    group.add_argument("--staged", action="store_true")
    args = parser.parse_args()
    sys.exit(check(args.repo, None if args.staged else args.ref))
