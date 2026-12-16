import tempfile,unittest
from pathlib import Path
import engineering
class EngineeringTests(unittest.TestCase):
    def test_extract_unified_diff(self):
        patch=engineering.extract_diff("Here is the change\ndiff --git a/desktop/consolidated/a.py b/desktop/consolidated/a.py\n")
        self.assertTrue(patch.startswith("diff --git"))
    def test_allowlisted_paths(self):
        patch="diff --git a/desktop/consolidated/a.py b/desktop/consolidated/a.py\n--- a/desktop/consolidated/a.py\n+++ b/desktop/consolidated/a.py\n"
        self.assertEqual(engineering.validate_paths(patch),["desktop/consolidated/a.py"])
    def test_trading_and_governance_paths_rejected(self):
        for path in ("app/src/main/java/com/multify/traderpro/engine/FixedFinalContract.kt","docs/learning/../../secrets.txt","docs/learning/governance/verify.py","desktop/consolidated/credentials.py"):
            patch=f"diff --git a/{path} b/{path}\n--- a/{path}\n+++ b/{path}\n"
            with self.assertRaises(ValueError): engineering.validate_paths(patch)
    def test_existing_files_cannot_be_rewritten(self):
        with tempfile.TemporaryDirectory() as d:
            path=Path(d)/'desktop/consolidated'; path.mkdir(parents=True); (path/'existing.py').write_text('keep')
            patch='diff --git a/desktop/consolidated/existing.py b/desktop/consolidated/existing.py\\n--- a/desktop/consolidated/existing.py\\n+++ b/desktop/consolidated/existing.py\\n'
            with self.assertRaises(ValueError): engineering.validate_paths(patch,Path(d))
    def test_existing_tests_cannot_be_rewritten(self):
        path="desktop/consolidated/test_evidence.py"
        patch=f"diff --git a/{path} b/{path}\n--- a/{path}\n+++ b/{path}\n"
        with self.assertRaises(ValueError): engineering.validate_paths(patch)
if __name__=="__main__": unittest.main()
