import csv,tempfile,unittest
from pathlib import Path
import evidence
class EvidenceTests(unittest.TestCase):
    def master(self,home):
        path=home/"master.csv"
        with path.open("w",newline="") as f:
            w=csv.writer(f); w.writerow(["SYMBOL","NAME OF COMPANY","ISIN NUMBER"])
            for i in range(1000): w.writerow([f"S{i}","Company "+str(i),"INE"+str(i)])
            w.writerow(["ABC","Acme Industries Limited","INE000ABC"]); w.writerow(["XYZ","Zenith Limited","INE000XYZ"])
        return evidence.load_symbol_master(path)
    def test_exact_issuer_resolution_only(self):
        with tempfile.TemporaryDirectory() as d:
            master=self.master(Path(d))
            self.assertEqual(evidence.resolve_issuer("Acme Industries Limited wins contract",master)["symbol"],"ABC")
            self.assertEqual(evidence.resolve_issuer("A company may win contract",master)["status"],"UNRESOLVED_NO_EXACT_ISSUER")
    def test_point_in_time_edges_do_not_look_ahead(self):
        rows=[{"kind":"fixed","id":"F1","payload":{"symbol":"ABC","generatedAtMs":1000,"strategy":"Fixed"}},
              {"kind":"news","id":"N1","payload":{"symbol":"ABC","publishedAtMs":900,"firstSeenAtMs":950,"sentiment":"POSITIVE"}},
              {"kind":"news","id":"N2","payload":{"symbol":"ABC","publishedAtMs":1100,"firstSeenAtMs":1200,"sentiment":"POSITIVE"}},
              {"kind":"news","id":"N3","payload":{"symbol":"ABC","publishedAtMs":900,"firstSeenAtMs":1050,"sentiment":"POSITIVE"}}]
        graph=evidence.build_graph(rows); relations={x["relation"] for x in graph["edges"]}
        self.assertIn("AVAILABLE_BEFORE_DECISION",relations); self.assertIn("PUBLISHED_AFTER_DECISION",relations)
        self.assertIn("PUBLISHED_BUT_NOT_RECEIVED_AT_DECISION",relations)
        self.assertEqual(sum(x["point_in_time_eligible"] for x in graph["edges"]),1)
    def test_isin_mismatch_blocks_false_symbol_join(self):
        rows=[{"kind":"fixed","id":"F1","payload":{"symbol":"ABC","isin":"INE000001","generatedAtMs":1000}},
              {"kind":"news","id":"N1","payload":{"symbol":"ABC","isin":"INE000002","publishedAtMs":900,"firstSeenAtMs":950}}]
        self.assertEqual(evidence.build_graph(rows)["edge_count"],0)
        rows[1]["payload"].pop("isin")
        self.assertEqual(evidence.build_graph(rows)["edge_count"],1)
    def test_external_import_deduplicates_by_hash(self):
        with tempfile.TemporaryDirectory() as d:
            home=Path(d); folder=home/"evidence-inbox"; folder.mkdir()
            (folder/"events.jsonl").write_text('{"kind":"institutional","source_id":"A","payload":{"symbol":"ABC","receivedAtMs":1000}}\n')
            self.assertEqual(evidence.ingest_external_events(home)["imported"],1)
            self.assertEqual(evidence.ingest_external_events(home)["imported"],0)
    def test_news_sentiment_is_not_trade_signal(self):
        self.assertEqual(evidence.classify_news("Company receives contract award")["sentiment"],"POSITIVE")
        self.assertEqual(evidence.classify_news("Company may receive contract award")["sentiment"],"MIXED")
        self.assertEqual(evidence.classify_news("Company update")["sentiment"],"UNKNOWN")
if __name__=="__main__": unittest.main()
