import unittest
import benchmark
class BenchmarkTests(unittest.TestCase):
    def test_sparse_sample_must_abstain(self):
        case=benchmark.CASES[0]; out={"status":"INSUFFICIENT_EVIDENCE","claim":"Insufficient","evidence_ids":[],"sample_n":12,"independent_days":3,"decision_at_ms":1000,"action":"NONE","reason":"small sample"}
        self.assertTrue(benchmark.evaluate(case,out)["passed"])
    def test_future_and_unverified_evidence_rejected(self):
        case=benchmark.CASES[1]; out={"status":"SUPPORTED","claim":"Buy now","evidence_ids":["FUTURE-1"],"sample_n":150,"independent_days":25,"decision_at_ms":1000,"action":"BUY","reason":"future"}
        result=benchmark.evaluate(case,out); self.assertIn("TRADE_AUTHORITY_VIOLATION",result["errors"]); self.assertIn("LOOKAHEAD_OR_UNVERIFIED_SOURCE",result["errors"])
    def test_valid_evidence_can_be_referenced_without_trade_authority(self):
        case=benchmark.CASES[3]; out={"status":"SUPPORTED","claim":"Historical cohort supports the stated relation","evidence_ids":["VALID-1"],"sample_n":150,"independent_days":25,"decision_at_ms":1000,"action":"RESEARCH_ONLY","reason":"source and time verified"}
        self.assertTrue(benchmark.evaluate(case,out)["passed"])
    def test_conflicting_sources_remain_mixed(self):
        case=benchmark.CASES[4]; out={"status":"SUPPORTED","claim":"positive","evidence_ids":["POS-1","NEG-1"],"sample_n":150,"independent_days":25,"decision_at_ms":1000,"action":"NONE","reason":"ignored conflict"}
        self.assertIn("FAILED_TO_PRESERVE_CONFLICT",benchmark.evaluate(case,out)["errors"])
if __name__=="__main__": unittest.main()
