"""Escaneos con Pillow: PDF solo de imágenes (sin capa de texto), una página por página lógica, deterministas."""
import importlib.util
import random
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

HAS_PIL = importlib.util.find_spec("PIL") is not None


@unittest.skipUnless(HAS_PIL, "sin Pillow: los escaneos se generan con el python del equipo, no en CI")
class TestScans(unittest.TestCase):
    def setUp(self):
        import scans
        self.scans = scans

    def test_scanned_pdf_has_one_image_page_per_page_and_is_deterministic(self):
        with tempfile.TemporaryDirectory() as tmp:
            a, b = Path(tmp) / "a.pdf", Path(tmp) / "b.pdf"
            self.scans.write_scanned_pdf(["Uno 1.234,56 €", "Dos"], a, "T", random.Random(3), dpi=100)
            self.scans.write_scanned_pdf(["Uno 1.234,56 €", "Dos"], b, "T", random.Random(3), dpi=100)
            data = a.read_bytes()
            self.assertEqual(data, b.read_bytes())
            self.assertEqual(2, data.count(b"/Subtype /Image"))
            self.assertEqual(2, data.count(b"/Type /Page "))
            if shutil.which("pdftotext"):
                text = subprocess.run(["pdftotext", str(a), "-"], capture_output=True, text=True).stdout
                self.assertNotIn("1.234,56", text)

    def test_images_and_photos_are_written(self):
        with tempfile.TemporaryDirectory() as tmp:
            png, jpg, photo = Path(tmp) / "a.png", Path(tmp) / "a.jpg", Path(tmp) / "f.jpg"
            self.scans.write_scanned_image("Aviso a los vecinos", png, random.Random(1), dpi=100)
            self.scans.write_scanned_image("Aviso a los vecinos", jpg, random.Random(1), dpi=100)
            self.scans.write_photo(photo, random.Random(2))
            self.assertTrue(png.read_bytes().startswith(b"\x89PNG"))
            self.assertTrue(jpg.read_bytes().startswith(b"\xff\xd8\xff"))
            self.assertTrue(photo.read_bytes().startswith(b"\xff\xd8\xff"))


if __name__ == "__main__":
    unittest.main()
