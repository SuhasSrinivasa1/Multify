import tempfile,unittest
from pathlib import Path
import learning
class BenchmarkCorpusTests(unittest.TestCase):
    def test_bundled_historical_benchmarks_are_loaded_with_hash(self):
        original=learning.ROOT
        try:
            with tempfile.TemporaryDirectory() as d:
                root=Path(d); desktop=root/"desktop"/"consolidated"; desktop.mkdir(parents=True)
                docs=root/"docs"/"learning"; docs.mkdir(parents=True)
                (docs/"BENCHMARKS.md").write_text("# Historical benchmark\n44 recommendation events; unresolved observations remain censored.")
                learning.ROOT=desktop
                result=learning.benchmark_context(root/"home")
                self.assertEqual(result["status"],"LOADED")
                self.assertEqual(result["sources"][0]["path"],"BENCHMARKS.md")
                self.assertEqual(len(result["sources"][0]["sha256"]),64)
                self.assertIn("censored",result["sources"][0]["content"])
        finally:
            learning.ROOT=original
if __name__=="__main__": unittest.main()
