import json
import tempfile
import unittest
import zipfile
from pathlib import Path
from phayra import init, ingest, report, source_locks, hard_stop, trailing_gain, backup, open_db, run_replay

class WorkstationTests(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory()
        self.home=Path(self.temp.name)
        init(self.home)
    def tearDown(self):
        self.temp.cleanup()
    def archive(self,name,rows,events,version="10.0.9"):
        p=self.home/name
        with zipfile.ZipFile(p,"w") as z:
            z.writestr("export_manifest.json",json.dumps({"version":version}))
            z.writestr("fixed_recommendations.json",json.dumps(rows))
            z.writestr("system_audit.jsonl","\n".join(json.dumps(x) for x in events))
        return p
    def test_empty_never_invents_profit(self):
        r=report(self.home)
        self.assertFalse(r["live_execution"])
        self.assertIsNone(r["realized_pnl"])
        self.assertIsNone(r["verified_win_rate"])
    def test_overlapping_exports(self):
        row={"event":"REQUEST_FINISHED","category":"API_HTTP_TRACE","timestamp":123,
             "details":{"account":"ALPHA","endpoint":"/quote","http_status":429}}
        a=self.archive("one.zip",[{"id":"A","status":"ACTIVE"}],[row])
        b=self.archive("two.zip",[{"id":"A","status":"TARGET_HIT"}],[row])
        self.assertTrue(ingest(self.home,a))
        self.assertFalse(ingest(self.home,a))
        self.assertTrue(ingest(self.home,b))
        r=report(self.home)
        self.assertEqual(r["recommendation_identities"],1)
        self.assertEqual(r["http_429_exact_rows"],1)
        self.assertEqual(len(r["imports"]),2)
        with open_db(self.home) as c:
            self.assertEqual(c.execute("SELECT COUNT(*) FROM evidence WHERE kind='recommendation'").fetchone()[0],2)
    def test_invalid_archive(self):
        p=self.home/"invalid.zip"
        with zipfile.ZipFile(p,"w") as z:
            z.writestr("unrelated","x")
        with self.assertRaises(ValueError):
            ingest(self.home,p)
        self.assertEqual(len(report(self.home)["imports"]),0)
    def test_protection_math(self):
        self.assertEqual(hard_stop(100),98)
        self.assertIsNone(trailing_gain(100,100.54))
        self.assertAlmostEqual(trailing_gain(100,100.55),.50)
        self.assertAlmostEqual(trailing_gain(100,100.74),.50)
        self.assertAlmostEqual(trailing_gain(100,100.75),.60)
        self.assertAlmostEqual(trailing_gain(100,100.85),.70)
        with self.assertRaises(ValueError):
            hard_stop(0)
    def test_replay_without_inputs_is_waiting(self):
        run_replay(self.home)
        r=report(self.home)
        self.assertIsNone(r["timing_replay"])
        self.assertTrue(any(x["name"]=="Timing replay" and x["state"]=="WAITING" for x in r["jobs"]))
    def test_backup(self):
        backup(self.home)
        self.assertEqual(len(list((self.home/"backups").glob("*.sqlite3"))),1)
    def test_source_parity_hashes(self):
        self.assertTrue(all(v=="MATCH" for v in source_locks().values()),source_locks())

if __name__=="__main__":
    unittest.main()
