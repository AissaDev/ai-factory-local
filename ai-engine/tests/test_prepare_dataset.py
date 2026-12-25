import json
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPTS_DIR = Path(__file__).resolve().parents[1] / "scripts"
sys.path.insert(0, str(SCRIPTS_DIR))

from prepare_dataset import DatasetPreparationError, prepare_dataset


class DatasetPreparationTests(unittest.TestCase):
    def setUp(self):
        self.temp_dir = tempfile.TemporaryDirectory()
        self.root = Path(self.temp_dir.name)

    def tearDown(self):
        self.temp_dir.cleanup()

    def write(self, name: str, content: str) -> Path:
        path = self.root / name
        path.write_text(content, encoding="utf-8")
        return path

    def test_redacts_csv_cells_and_preserves_source(self):
        source = self.write(
            "contacts.csv",
            "\n".join([
                "email,phone,city",
                "alice@example.com,0612345678,Nantes",
                "bob@example.com,,Paris",
            ]),
        )
        original = source.read_text(encoding="utf-8")
        output = self.root / "contacts-redacted.csv"

        summary = prepare_dataset(source, output)
        prepared = output.read_text(encoding="utf-8")

        self.assertEqual(source.read_text(encoding="utf-8"), original)
        self.assertNotIn("alice@example.com", prepared)
        self.assertNotIn("0612345678", prepared)
        self.assertIn("[EMAIL_REDACTED]", prepared)
        self.assertIn("[PHONE_REDACTED]", prepared)
        self.assertEqual(summary["replacedEmailOccurrences"], 2)
        self.assertEqual(summary["replacedFrenchPhoneOccurrences"], 1)
        self.assertEqual(summary["recordCount"], 2)

    def test_redacts_nested_json_keys_and_values(self):
        source = self.write(
            "faq.json",
            json.dumps({
                "alice@example.com": {"contact": "alice@example.com", "phone": "06 12 34 56 78"}
            }),
        )
        output = self.root / "faq-redacted.json"

        summary = prepare_dataset(source, output)
        transformed = json.loads(output.read_text(encoding="utf-8"))

        self.assertIn("[EMAIL_REDACTED]", transformed)
        self.assertEqual(transformed["[EMAIL_REDACTED]"]["contact"], "[EMAIL_REDACTED]")
        self.assertEqual(transformed["[EMAIL_REDACTED]"]["phone"], "[PHONE_REDACTED]")
        self.assertEqual(summary["replacedEmailOccurrences"], 2)
        self.assertEqual(summary["replacedFrenchPhoneOccurrences"], 1)


    def test_rejects_json_key_collisions_after_redaction(self):
        source = self.write(
            "collision.json",
            '{"alice@example.com":"first","bob@example.com":"second"}',
        )
        output = self.root / "collision-redacted.json"

        with self.assertRaisesRegex(DatasetPreparationError, "clés en doublon"):
            prepare_dataset(source, output)

        self.assertFalse(output.exists())

    def test_redacts_jsonl_without_losing_blank_lines(self):
        source = self.write(
            "faq.jsonl",
            "\n".join([
                '{"email":"alice@example.com"}',
                "",
                '{"phone":"0612345678"}',
            ]),
        )
        output = self.root / "faq-redacted.jsonl"

        summary = prepare_dataset(source, output)
        lines = output.read_text(encoding="utf-8").splitlines()

        self.assertEqual(lines[1], "")
        self.assertIn("[EMAIL_REDACTED]", lines[0])
        self.assertIn("[PHONE_REDACTED]", lines[2])
        self.assertEqual(summary["recordCount"], 2)

    def test_redacts_plain_text_and_markdown(self):
        source = self.write("notes.txt", "Contact alice@example.com\n06 12 34 56 78")
        output = self.root / "notes-redacted.txt"
        summary = prepare_dataset(source, output)
        transformed = output.read_text(encoding="utf-8")
        self.assertNotIn("alice@example.com", transformed)
        self.assertIn("[EMAIL_REDACTED]", transformed)
        self.assertEqual(summary["format"], "TEXT")

        markdown = self.write("guide.md", "Owner: bob@example.com")
        markdown_output = self.root / "guide-redacted.md"
        self.assertEqual(prepare_dataset(markdown, markdown_output)["format"], "MARKDOWN")
        self.assertNotIn("bob@example.com", markdown_output.read_text(encoding="utf-8"))

    def test_redaction_is_idempotent(self):
        source = self.write("faq.txt", "alice@example.com and 0612345678")
        first = self.root / "first.txt"
        second = self.root / "second.txt"
        first_summary = prepare_dataset(source, first)
        second_summary = prepare_dataset(first, second)
        self.assertEqual(first.read_text(encoding="utf-8"), second.read_text(encoding="utf-8"))
        self.assertEqual(second_summary["totalReplacements"], 0)
        self.assertEqual(first_summary["totalReplacements"], 2)

    def test_requires_manual_review_and_does_not_claim_anonymization(self):
        source = self.write("faq.txt", "alice@example.com")
        output = self.root / "prepared.txt"
        summary = prepare_dataset(source, output)
        self.assertTrue(summary["reviewRequired"])
        self.assertTrue(summary["classificationMustNotBeLowered"])
        self.assertIn("Ne constitue pas une anonymisation exhaustive", summary["limitations"])

    def test_rejects_pdf_and_invalid_csv_or_jsonl(self):
        pdf = self.write("scan.pdf", "not a real pdf")
        invalid_csv = self.write("bad.csv", "name,,email\nAlice,x,alice@example.com")
        invalid_jsonl = self.write("bad.jsonl", '{"email":"alice@example.com"}\nnot-json')

        with self.assertRaisesRegex(DatasetPreparationError, "CSV, JSON"):
            prepare_dataset(pdf, self.root / "out.pdf")
        with self.assertRaises(DatasetPreparationError):
            prepare_dataset(invalid_csv, self.root / "out.csv")
        with self.assertRaisesRegex(DatasetPreparationError, "ligne 2"):
            prepare_dataset(invalid_jsonl, self.root / "out.jsonl")

    def test_rejects_same_input_and_output_path(self):
        source = self.write("faq.txt", "alice@example.com")
        with self.assertRaisesRegex(DatasetPreparationError, "distinct"):
            prepare_dataset(source, source)


if __name__ == "__main__":
    unittest.main()
