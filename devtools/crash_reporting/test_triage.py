import json
import sqlite3
import unittest

import triage


class CrashTests(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(":memory:")
        self.addCleanup(self.db.close)
        self.db.executescript("""
        CREATE TABLE reports(id INTEGER, install TEXT, app TEXT);
        CREATE TABLE sessions(report INTEGER, ended TEXT, app_version TEXT);
        CREATE TABLE crashes(report INTEGER, summary TEXT);
        INSERT INTO reports VALUES (1,'private-install','sender'), (2,'other-install','sender');
        """)
        self.symbols = triage.Symbols(None, None)

    def modern(self):
        self.db.executescript("""
        ALTER TABLE sessions ADD COLUMN event_id TEXT;
        ALTER TABLE sessions ADD COLUMN diagnostics TEXT;
        ALTER TABLE crashes ADD COLUMN event_id TEXT;
        ALTER TABLE crashes ADD COLUMN session_id TEXT;
        ALTER TABLE crashes ADD COLUMN diagnostics TEXT;
        """)

    def test_legacy(self):
        for report in (1,2):
            text = f"native crash, time {report}\nsignal 11, fault addr 0x{report}\nbuild ids: libA.so 12345678abcdefff\n#00 pc 00001234  libA.so"
            self.db.execute("INSERT INTO crashes VALUES (?,?)", (report,text))
        self.db.execute("INSERT INTO crashes VALUES(1,'native crash, signal 11')")
        self.db.executemany("INSERT INTO sessions VALUES(1,?,'old')", [(k,) for k in ("signal","gone","next","killed","crash","anr")])
        result = triage.analyze(self.db,self.symbols,None)
        self.assertEqual(result["ungrouped_events"],1)
        self.assertEqual(len(result["groups"]),1)
        self.assertEqual(next(iter(result["groups"].values()))["installs"],2)
        self.assertEqual(result["sessions_by_version"]["old"]["crash"],1)
        self.assertNotIn("private-install",json.dumps(result))
        self.assertNotIn("sender",json.dumps(result))

    def test_join_dedup_and_ambiguous(self):
        self.modern()
        build = "f"*16
        self.symbols.files.update({build+"ab": [], build+"cd": []})
        self.assertEqual(self.symbols.lookup(build,"10")[0],"ambiguous")
        data = json.dumps({"frames":[{"buildId":build,"pc":"0010","module":"libA.so"}]})
        self.assertIsNone(triage.signature({"summary":"native crash","diagnostics":data},self.symbols)[0])
        self.symbols.files.pop(build+"cd")
        for _ in range(2):
            self.db.execute("INSERT INTO sessions VALUES(1,'crash','play','session',NULL)")
            self.db.execute("INSERT INTO crashes VALUES(1,'native crash','event','session',?)",(data,))
        self.db.execute("INSERT INTO crashes VALUES(2,'native crash','event2','session',?)",(data,))
        r = triage.analyze(self.db,self.symbols,None)
        self.assertEqual(r["sessions_by_version"]["play"]["sessions"],1)
        g = next(iter(r["groups"].values()))
        self.assertEqual(g["versions"],{"play":1,"unknown":1})
        self.assertEqual(g["trace"][0]["match"],"legacy-prefix")

    def test_java_excludes_messages(self):
        def sig(method, secret):
            return triage.signature({"summary":f"RuntimeException: {secret}\n at app.{method}(Game.java:25)"},self.symbols)[0]
        self.assertEqual(sig("a","x"),sig("a","y"))
        self.assertNotEqual(sig("a","x"),sig("b","x"))

    def test_planned_and_matched_context(self):
        self.modern()
        self.db.execute("INSERT INTO sessions VALUES(1,'next','play','a',?)",
                        (json.dumps(dict(exit="planned",restart="swapWatch")),))
        self.db.execute("INSERT INTO sessions VALUES(1,'crash','play','b',?)",
                        (json.dumps(dict(exit="crash",restart="trial",background=False,exitMatched=True,lifecycle="paused")),))
        self.db.execute("INSERT INTO crashes VALUES(1,?,'c','b',NULL)",("Error\nat app.Game.<init>(Game.kt:2)",))
        result = triage.analyze(self.db,self.symbols,None)
        counts = result["sessions_by_version"]["play"]
        self.assertEqual((counts["planned_swapWatch"],counts["planned_trial"],counts["crash"]),(1,0,1))
        context = next(iter(result["groups"].values()))["context"]
        self.assertEqual(context,dict(lifecycle={"paused":1},background={"false":1},exitMatched={"true":1}))
        self.assertIsNone(triage.signature({"summary":"native crash\nat app.main(Game.kt:3)"},self.symbols)[0])

    def test_rates(self):
        for i in range(300):
            self.db.execute("INSERT INTO reports VALUES(?,?,?)",(i+3,str(i),"sender"))
            for version,ending in (("v1","quit"),("v2","crash" if i<30 else "quit")):
                self.db.execute("INSERT INTO sessions VALUES(?,?,?)",(i+3,ending,version))
        self.assertEqual(triage.analyze(self.db,self.symbols,["v1","v2"])["comparison"]["result"],"review increase")
        self.db.execute("UPDATE reports SET install='one'")
        self.assertEqual(triage.analyze(self.db,self.symbols,["v1","v2"])["comparison"]["result"],"insufficient evidence")
