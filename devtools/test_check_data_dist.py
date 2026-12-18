"""Synthetic staged snapshot and byte-for-byte dist regression checks."""
from pathlib import Path
import subprocess
import tempfile
import unittest

from check_data_dist import check, compare


class DistCheckTest(unittest.TestCase):
    def test_delta_types(self):
        self.assertEqual(list(compare({"old": 1, "x": 1}, {"new": 1, "x": 2})),
                         [("missing", "new"), ("obsolete", "old"), ("changed", "x")])

    def test_staged_source_and_dist_must_match_even_when_worktree_differs(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            def git(*args):
                subprocess.run(["git", "-C", tmp, *args], check=True)

            git("init", "-q")
            for folder in ["sources", "joey64", "tools", "dist"]:
                (root / folder).mkdir()
            (root / "sources/input").write_bytes(b"input")
            source = root / "joey64/input"
            source.write_bytes(b"old")
            index = root / "dist/index.json"
            index.write_bytes(b"old")
            converter = root / "tools/convert.py"
            converter.write_text("from pathlib import Path\nPath('dist').mkdir()\n"
                                 "Path('dist/index.json').write_bytes(Path('joey64/input').read_bytes())\n")
            git("add", ".")
            self.assertEqual(check(root, None), 0)
            source.write_bytes(b"new")
            git("add", "joey64/input")
            index.write_bytes(b"new")
            self.assertEqual(check(root, None), 1)
            self.assertEqual(index.read_bytes(), b"new")
            git("add", "dist/index.json")
            source.write_bytes(b"unstaged")
            self.assertEqual(check(root, None), 0)
            self.assertEqual(source.read_bytes(), b"unstaged")
            converter.write_text("raise SystemExit(17)")
            git("add", "tools/convert.py")
            with self.assertRaises(subprocess.CalledProcessError):
                check(root, None)


if __name__ == "__main__":
    unittest.main()
