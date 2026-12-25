import json
import tempfile
import unittest
import sys
from pathlib import Path

SCRIPTS_DIR = Path(__file__).resolve().parents[1] / "scripts"
sys.path.insert(0, str(SCRIPTS_DIR))

from profile_dataset import DatasetProfileError, profile_dataset


class DatasetProfileTests(unittest.TestCase):
    def setUp(self):
        self.temp_dir = tempfile.TemporaryDirectory()
        self.root = Path(self.temp_dir.name)

    def tearDown(self):
        self.temp_dir.cleanup()

    def write(self, name: str, content: str) -> Path:
        path = self.root / name
        path.write_text(content, encoding="utf-8")
        return path

    def test_profiles_csv_without_returning_source_values(self):
        path = self.write(
            "customers.csv",
            "\n".join([
                "email,phone,age",
                "alice@example.com,0612345678,32",
                "bob@example.com,,41",
            ]),
        )
        profile = profile_dataset(path)
        serialized = json.dumps(profile)

        self.assertEqual(profile["format"], "CSV")
        self.assertEqual(profile["details"]["recordCount"], 2)
        self.assertEqual(profile["details"]["columnCount"], 3)
        self.assertEqual(profile["piiDetection"]["emailOccurrences"], 2)
        self.assertEqual(profile["piiDetection"]["frenchPhoneOccurrences"], 1)
        phone_column = next(column for column in profile["details"]["columns"] if column["name"] == "phone")
        self.assertEqual(phone_column["inferredType"], "string")
        self.assertNotIn("alice@example.com", serialized)
        self.assertNotIn("0612345678", serialized)

    def test_rejects_csv_with_blank_or_duplicate_headers(self):
        blank_header = self.write("blank.csv", "\n".join(["name,,age", "Alice,secret,32"]))
        duplicate_header = self.write("duplicate.csv", "\n".join(["name,name", "Alice,Ally"]))
        with self.assertRaisesRegex(DatasetProfileError, "colonne vide"):
            profile_dataset(blank_header)
        with self.assertRaisesRegex(DatasetProfileError, "dupliqués"):
            profile_dataset(duplicate_header)

    def test_profiles_json_array_of_objects(self):
        path = self.write("faq.json", '[{"question":"Q1","answer":"A1"},{"question":"Q2","answer":""}]')
        profile = profile_dataset(path)
        self.assertEqual(profile["format"], "JSON")
        self.assertEqual(profile["details"]["recordCount"], 2)
        self.assertEqual(profile["details"]["columnCount"], 2)

    def test_detects_pii_in_json_arrays_of_strings(self):
        path = self.write("contacts.json", '["alice@example.com", "0612345678"]')
        profile = profile_dataset(path)
        self.assertEqual(profile["piiDetection"]["emailOccurrences"], 1)
        self.assertEqual(profile["piiDetection"]["frenchPhoneOccurrences"], 1)

    def test_profiles_jsonl_and_ignores_blank_lines(self):
        path = self.write("faq.jsonl", "\n".join(['{"question":"Q1"}', "", '{"question":"Q2"}']))
        profile = profile_dataset(path)
        self.assertEqual(profile["format"], "JSONL")
        self.assertEqual(profile["details"]["recordCount"], 2)

    def test_profiles_text_and_markdown(self):
        text = self.write("notes.txt", "Bonjour le monde\nContact alice@example.com")
        markdown = self.write("guide.md", "# Guide\nDeux lignes")
        self.assertEqual(profile_dataset(text)["details"]["lineCount"], 2)
        self.assertEqual(profile_dataset(markdown)["format"], "MARKDOWN")

    def test_rejects_invalid_jsonl_without_echoing_content(self):
        path = self.write("bad.jsonl", '{"secret":"PRIVATE"}\ninvalid-private-data\n')
        with self.assertRaisesRegex(DatasetProfileError, "ligne 2"):
            profile_dataset(path)

    def test_rejects_unsupported_extensions_and_empty_files(self):
        unsupported = self.write("payload.exe", "data")
        empty = self.write("empty.csv", "")
        with self.assertRaises(DatasetProfileError):
            profile_dataset(unsupported)
        with self.assertRaises(DatasetProfileError):
            profile_dataset(empty)

    def test_profiles_pdf_page_metadata(self):
        try:
            from pypdf import PdfWriter
        except ImportError:
            self.skipTest("pypdf is not installed")
        path = self.root / "blank.pdf"
        writer = PdfWriter()
        writer.add_blank_page(width=200, height=200)
        with path.open("wb") as stream:
            writer.write(stream)
        profile = profile_dataset(path)
        self.assertEqual(profile["format"], "PDF")
        self.assertEqual(profile["details"]["pageCount"], 1)
        self.assertEqual(profile["details"]["emptyTextPages"], 1)


if __name__ == "__main__":
    unittest.main()
