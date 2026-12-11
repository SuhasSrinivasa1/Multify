import unittest
from verify import differences, in_scope

class LockTests(unittest.TestCase):
    def test_identity(self):
        self.assertEqual(differences({"x": ("100644", "a")}, {"x": ("100644", "a")}), [])
    def test_add_delete_change(self):
        self.assertEqual(differences({"a": ("100644","a"), "b": ("100644","b")}, {"b": ("100755","b"), "c": ("100644","c")}), [("a","REMOVED"),("b","CHANGED"),("c","ADDED")])
    def test_scope(self):
        self.assertTrue(in_scope("app/src/main/java/new.kt"))
        self.assertTrue(in_scope("backend/app/risk.py"))
        self.assertTrue(in_scope("app/build.gradle.kts"))
        self.assertTrue(in_scope("tools/new.py"))
        self.assertFalse(in_scope("docs/learning/README.md"))
        self.assertFalse(in_scope("app/src/test/Test.kt"))

if __name__ == "__main__":
    unittest.main()
