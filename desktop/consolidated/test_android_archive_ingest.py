import json,tempfile,unittest,zipfile
from pathlib import Path
import intelligence,evidence
class AndroidArchiveEvidenceTests(unittest.TestCase):
    def test_diagnostic_zip_imports_multiple_strategy_events_and_strips_order_ids(self):
        with tempfile.TemporaryDirectory() as d:
            home=Path(d); archive=home/"android.zip"
            with zipfile.ZipFile(archive,"w") as z:
                z.writestr("settings.json",json.dumps({"version":"v10.1.0"}))
                z.writestr("working_range_recommendations_v9021.json",json.dumps([
                    {"id":"WR-1","symbol":"ABC","strategy":"Working Range","createdAtMs":1000,"status":"CONFIRMED","source":"android"}
                ]))
                z.writestr("decision_evidence.jsonl","\n".join([
                    json.dumps({"category":"FIXED_ENGINE","event":"RECOMMENDATION_PUBLISHED","at_ms":1100,"details":{"symbol":"ABC","order_id":"private-order"}}),
                    json.dumps({"category":"EXECUTION","event":"BUY_ACKNOWLEDGED","at_ms":1200,"details":{"symbol":"ABC","order_id":"private-order","gtt_id":"private-gtt"}})
                ])+"\n")
            intelligence.ingest(home,archive)
            wr=intelligence.records(home,"working_range")
            fixed=intelligence.records(home,"fixed")
            execution=intelligence.records(home,"execution")
            self.assertEqual(len(wr),1); self.assertEqual(wr[0][2]["symbol"],"ABC")
            self.assertEqual(len(fixed),1); self.assertEqual(fixed[0][2]["decisionAtMs"],1100)
            self.assertNotIn("order_id",fixed[0][2])
            self.assertEqual(len(execution),1)
            self.assertNotIn("order_id",execution[0][2]); self.assertNotIn("gtt_id",execution[0][2])
            graph=evidence.build_from_db(home)
            self.assertGreaterEqual(graph["decision_count"],2)
            self.assertGreaterEqual(graph["edge_count"],1)
if __name__=="__main__": unittest.main()
