import json,sqlite3,tempfile,unittest,zipfile
from pathlib import Path
import research_archive
class ResearchArchiveTests(unittest.TestCase):
    def test_latest_per_symbol_eod_and_institutional_disclosures(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d); db=root/"eod.db"
            conn=sqlite3.connect(db)
            conn.execute("CREATE TABLE eod(day TEXT NOT NULL,symbol TEXT NOT NULL,low REAL NOT NULL,close REAL NOT NULL,volume INTEGER NOT NULL,open REAL,high REAL,PRIMARY KEY(day,symbol))")
            conn.executemany("INSERT INTO eod VALUES(?,?,?,?,?,?,?)",[("2026-12-01","ABC",9,10,100,9.5,10.5),("2026-12-02","ABC",10,12,150,10.5,12.5)])
            conn.commit(); conn.close()
            archive=root/"research.zip"
            prefs={"report_BULK":json.dumps({"source":"BULK","deals":[{"symbol":"ABC","client":"FII","tradeDate":"2026-12-02","value":12345,"client_id":"private"}]})}
            with zipfile.ZipFile(archive,"w") as z:
                z.write(db,"research_db/suhas_shree_eod_research_v1.db")
                z.writestr("research_db/institutional_disclosure_prefs.json",json.dumps(prefs))
            emitted=[]
            with zipfile.ZipFile(archive) as z: report=research_archive.ingest(z,"v10.1.0",lambda k,i,p:emitted.append((k,i,p)))
            eod=[x for x in emitted if x[0]=="equity"]; inst=[x for x in emitted if x[0]=="institutional"]
            self.assertEqual(len(eod),1); self.assertEqual(eod[0][2]["close"],12); self.assertEqual(eod[0][2]["history_rows"],2)
            self.assertFalse(eod[0][2]["sourceVerified"]); self.assertGreater(eod[0][2]["receivedAtMs"],eod[0][2]["publishedAtMs"])
            self.assertEqual(len(inst),1); self.assertEqual(inst[0][2]["client"],"FII"); self.assertNotIn("client_id",inst[0][2])
            self.assertEqual(report["state"],"IMPORTED")
if __name__=="__main__":unittest.main()
