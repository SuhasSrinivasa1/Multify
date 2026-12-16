import unittest
import fine_tune
class FineTuneTests(unittest.TestCase):
    def row(self,**kw):
        base={"event_id":"E1","independent_day":"2026-12-01","label":"SUPPORTS","status":"VERIFIED","source_ids":["SRC1"],
              "available_at_ms":90,"decision_at_ms":100,"outcome_at_ms":200,"sample_n":120,"independent_days":22,
              "prompt":"Evidence prompt","answer":"Validated outcome"}
        base.update(kw); return base
    def test_valid_rows_only(self):
        rows,stats=fine_tune.prepare_rows([self.row(),self.row(event_id="E2",available_at_ms=101),self.row(event_id="E3",outcome_at_ms=100)])
        self.assertEqual(stats["accepted"],1); self.assertEqual(stats["rejected"],2)
    def test_duplicate_ids_are_not_reused(self):
        rows,stats=fine_tune.prepare_rows([self.row(),self.row()])
        self.assertEqual(stats["accepted"],1); self.assertEqual(stats["rejected"],1)
if __name__=="__main__": unittest.main()
