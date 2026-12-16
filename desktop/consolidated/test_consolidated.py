import tempfile
import unittest
import json
import zipfile
from pathlib import Path
from consolidated import range_candidate,slot,ingest,report
class Tests(unittest.TestCase):
    def test_range(self):
        f=dict(ltp=400,atr14=4,rsi14=75,rvol=1,volume_acceleration=-.5,green_volume_share=.8,ema9=399,ema20=398,ema50=397,ema9_slope=1,ema20_slope=1,macd_histogram_slope=1)
        self.assertEqual(range_candidate(f,38),[])
        self.assertIn("price",range_candidate(dict(f,ltp=200),38))
        self.assertIn("time remaining",range_candidate(f,37))
        self.assertIn("RSI",range_candidate(dict(f,rsi14=None),38))
    def test_overlap(self):
        with tempfile.TemporaryDirectory() as d:
            home=Path(d)
            r=dict(id=1,symbol="X",generatedAtMs=1793591401961,lastObservedAtMs=1793592983408,maxFavourablePct=.55,maxAdversePct=0,targetPct=1.116)
            for i in range(2):
                p=home/f"{i}.zip"
                with zipfile.ZipFile(p,"w") as z:
                    z.writestr("settings.json",json.dumps({"version":"7.9.34"}))
                    z.writestr("fixed_recommendations.json",json.dumps([r]))
                    z.writestr("extra",str(i))
                ingest(home,p)
            out=report(home)
            self.assertEqual(len(out["imports"]),2)
            self.assertEqual(len(out["fixed_records"]),1)
            self.assertEqual(out["fixed_slots"][0][2],"09:15-09:30")
            self.assertEqual(out["fixed_slots"][0][3:],[1,1,1,1,0,0])
            self.assertEqual(len(out["fixed_slots"]),7)
            self.assertTrue(all(row[3]==0 for row in out["fixed_slots"][1:]))
            self.assertFalse(out["live"])
if __name__=="__main__": unittest.main()
