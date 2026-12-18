"""All tests use disposable files, never a device or real logs."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

from session_log import EvidenceError, snapshot, read_session

SESSION = "20261218-070100-57"
NAME = SESSION + "-app.log"
LINE = "12-18 07:01:00.001    57    61 I "
HEADER = LINE + "Joey64: log: session " + SESSION + "\n"
STATS = LINE + "joey64host: stats: 60.0 emu fps, 60.0 presented\n"


class SessionLogTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.logs = self.root / "files/logs"
        self.commands = []

    def app(self, command):
        self.commands.append(command)
        shell = "C:/Program Files/Git/bin/bash.exe" if os.name == "nt" else "/bin/sh"
        return subprocess.check_output([shell, "-c", command], cwd=self.root, timeout=15).decode().strip()

    def put(self, text, name=NAME):
        self.logs.mkdir(parents=True, exist_ok=True)
        (self.logs / name).write_bytes(text.encode())

    def read(self, before=frozenset(), pid=57, minimum=1):
        return read_session(self.app, before, pid, minimum_stats=minimum)

    def test_first_launch_and_pid_reuse(self):
        self.assertEqual(snapshot(self.app), frozenset())
        self.put("stale", "20261217-070100-57-app.log")
        before = snapshot(self.app)
        self.put("other", "20261218-070100-157-app.log")
        self.put("system", SESSION + "-system.log")
        self.put(HEADER + STATS * 22 + "PRIVATE_FIXTURE\n")
        session = self.read(before, "57", 22)
        self.assertEqual((SESSION, 22), (session.name, session.stats))
        self.assertNotIn("stale", session.text)
        self.assertNotIn("PRIVATE_FIXTURE", repr(session))
        self.assertEqual(1, sum(cmd.startswith("cat ") for cmd in self.commands))
        self.assertNotIn("*", self.commands[-1])

    def test_existing_file_or_no_matching_pid(self):
        self.put(HEADER + STATS)
        with self.assertRaises(EvidenceError):
            self.read(snapshot(self.app))
        with self.assertRaises(EvidenceError):
            self.read(pid=7)

    def test_two_new_sessions_are_ambiguous(self):
        self.put(HEADER + STATS)
        self.put(HEADER + STATS, "20261218-070101-57-app.log")
        with self.assertRaises(EvidenceError):
            self.read()
        self.assertFalse(any(c.startswith("cat ") for c in self.commands))

    def test_bad_headers_and_mixed_pid(self):
        for body in [STATS, HEADER * 2 + STATS, HEADER.replace("070100", "070101") + STATS,
                     HEADER + STATS.replace(" 57 ", " 99 ")]:
            self.put(body)
            with self.assertRaises(EvidenceError):
                self.read()

    def test_incomplete_or_insufficient_stats(self):
        for body in [HEADER + STATS.rstrip(), HEADER + STATS,
                     HEADER + STATS + STATS.replace("joey64host", "Other")]:
            self.put(body)
            with self.assertRaises(EvidenceError):
                self.read(minimum=2)

    def test_invalid_pid_does_not_call_adapter(self):
        for value in ["57 58", "0", "57*", "../57", "", "57;echo"]:
            with self.assertRaises(EvidenceError):
                self.read(pid=value)
        self.assertFalse(self.commands)

    def test_no_partial_or_unavailable_listing(self):
        for response in ["", NAME, "run-as denied", "run-as denied\n__JOEY64_READ_COMPLETE__"]:
            with self.assertRaises(EvidenceError):
                snapshot(lambda _: response)
        def broken(_):
            raise RuntimeError("PRIVATE_FIXTURE")
        with self.assertRaises(EvidenceError) as err:
            snapshot(broken)
        self.assertNotIn("PRIVATE_FIXTURE", str(err.exception))

    def test_truncated_read_cannot_pass_even_with_enough_samples(self):
        def partial(cmd):
            if cmd.startswith("cat "):
                return HEADER + STATS * 30
            return self.app(cmd)
        self.put("unused")
        with self.assertRaises(EvidenceError):
            read_session(partial, frozenset(), 57, minimum_stats=17)


if __name__ == "__main__":
    unittest.main()
