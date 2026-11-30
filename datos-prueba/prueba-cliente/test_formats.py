"""Escritores de formatos de cliente sin dependencias: cada página lógica es una página del fichero y el texto se
puede volver a leer tal cual (pdftotext si está, y el XML de los ficheros de Office)."""
import shutil
import subprocess
import tempfile
import unittest
import zipfile
from pathlib import Path

import formats

PAGES = ["PRIMERA PÁGINA\nComunidad de Propietarios Calle Pino 26\nImporte: 1.234,56 € (año 2025)",
         "Segunda página con eñe, acentos áéíóú y paréntesis (sí) \\ barra",
         "Tercera página"]


def pdftotext(pdf, page):
    out = subprocess.run(["pdftotext", "-layout", "-f", str(page), "-l", str(page), str(pdf), "-"],
                         capture_output=True, text=True, check=True)
    return out.stdout


class TestTextPdf(unittest.TestCase):
    def test_one_pdf_page_per_logical_page(self):
        with tempfile.TemporaryDirectory() as tmp:
            pdf = Path(tmp) / "a.pdf"
            formats.write_text_pdf(PAGES, pdf, "Prueba")
            data = pdf.read_bytes()
        self.assertTrue(data.startswith(b"%PDF-1.4"))
        self.assertEqual(3, data.count(b"/Type /Page "))
        self.assertIn(b"ficticio", data)

    def test_overfull_page_shrinks_instead_of_flowing(self):
        long_page = "\n".join(f"línea {n}" for n in range(150))
        with tempfile.TemporaryDirectory() as tmp:
            pdf = Path(tmp) / "a.pdf"
            formats.write_text_pdf([long_page, "fin"], pdf, "Prueba")
            self.assertEqual(2, pdf.read_bytes().count(b"/Type /Page "))

    @unittest.skipUnless(shutil.which("pdftotext"), "sin pdftotext")
    def test_text_is_extractable_on_its_page(self):
        with tempfile.TemporaryDirectory() as tmp:
            pdf = Path(tmp) / "a.pdf"
            formats.write_text_pdf(PAGES, pdf, "Prueba")
            first, second = pdftotext(pdf, 1), pdftotext(pdf, 2)
        self.assertIn("1.234,56 €", first)
        self.assertIn("Calle Pino 26", first)
        self.assertIn("eñe, acentos áéíóú y paréntesis (sí) \\ barra", second)
        self.assertNotIn("Segunda", first)
        self.assertIn(formats.FICTITIOUS_FOOTER, first)

    def test_wrap_keeps_words_and_width(self):
        lines = formats.wrap("palabra " * 40, 30)
        self.assertTrue(all(len(line) <= 30 for line in lines))
        self.assertEqual(("palabra " * 40).split(), " ".join(lines).split())


class TestDocx(unittest.TestCase):
    def test_docx_has_document_xml_and_all_text(self):
        with tempfile.TemporaryDirectory() as tmp:
            docx = Path(tmp) / "a.docx"
            formats.write_docx(PAGES, docx, "Prueba")
            with zipfile.ZipFile(docx) as z:
                names = set(z.namelist())
                xml = z.read("word/document.xml").decode("utf-8")
        self.assertIn("word/document.xml", names)
        self.assertIn("[Content_Types].xml", names)
        self.assertIn("1.234,56 €", xml)
        self.assertIn("paréntesis (sí)", xml)
        self.assertEqual(2, xml.count('w:type="page"'))


class TestXlsx(unittest.TestCase):
    def test_xlsx_has_workbook_shared_strings_and_numbers(self):
        rows = [["Fecha", "Concepto", "Importe"], ["01/02/2025", "Cuota <ordinaria> & más", 125.5]]
        with tempfile.TemporaryDirectory() as tmp:
            xlsx = Path(tmp) / "a.xlsx"
            formats.write_xlsx([("Movimientos", rows)], xlsx)
            with zipfile.ZipFile(xlsx) as z:
                names = set(z.namelist())
                strings = z.read("xl/sharedStrings.xml").decode("utf-8")
                sheet = z.read("xl/worksheets/sheet1.xml").decode("utf-8")
                book = z.read("xl/workbook.xml").decode("utf-8")
        self.assertIn("xl/workbook.xml", names)
        self.assertIn("Cuota &lt;ordinaria&gt; &amp; más", strings)
        self.assertIn("<v>125.5</v>", sheet)
        self.assertIn('name="Movimientos"', book)
        self.assertIn('name="Aviso"', book)


class TestUnsupported(unittest.TestCase):
    def test_unsupported_formats_are_not_docx_nor_xlsx(self):
        with tempfile.TemporaryDirectory() as tmp:
            for kind in ("pptx", "odt", "doc"):
                path = Path(tmp) / f"a.{kind}"
                formats.write_unsupported(kind, path, "Presentación de la junta")
                data = path.read_bytes()
                if kind == "doc":
                    self.assertTrue(data.startswith(bytes.fromhex("D0CF11E0A1B11AE1")))
                    continue
                with zipfile.ZipFile(path) as z:
                    names = set(z.namelist())
                self.assertNotIn("word/document.xml", names)
                self.assertNotIn("xl/workbook.xml", names)


class TestPlainText(unittest.TestCase):
    def test_plain_text_has_no_page_marks_and_is_marked_fictitious(self):
        with tempfile.TemporaryDirectory() as tmp:
            txt = Path(tmp) / "a.txt"
            formats.write_plain_text(PAGES, txt)
            text = txt.read_text(encoding="utf-8")
        self.assertNotIn("=== Página", text)
        self.assertIn("Tercera página", text)
        self.assertIn(formats.FICTITIOUS_FOOTER, text)


if __name__ == "__main__":
    unittest.main()
