import sys
import unittest
from pathlib import Path

SCRIPTS_DIR = Path(__file__).resolve().parents[1] / "scripts"
sys.path.insert(0, str(SCRIPTS_DIR))

from anonymize_pii import anonymize_text  # noqa: E402


class AnonymizePiiTests(unittest.TestCase):
    def test_masks_email_address(self):
        self.assertEqual(
            anonymize_text("Contact: jean.dupont@example.com"),
            "Contact: [EMAIL_ANONYMISE]",
        )

    def test_masks_french_mobile_number(self):
        self.assertEqual(
            anonymize_text("Téléphone : 06 12 34 56 78"),
            "Téléphone : [TELEPHONE_ANONYMISE]",
        )

    def test_preserves_text_without_supported_pii(self):
        value = "Bonjour, votre dossier est prêt."
        self.assertEqual(anonymize_text(value), value)


if __name__ == "__main__":
    unittest.main()
