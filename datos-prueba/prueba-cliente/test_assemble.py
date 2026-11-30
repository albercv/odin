"""El montaje de la carpeta pequeña: determinista, sin rutas repetidas, con todos los casos y formatos pedidos, y con
una verdad coherente (cada fuente de una pregunta existe y cada aguja cae dentro de su documento)."""
import re
import subprocess
import sys
import tempfile
import unicodedata
import unittest
from collections import Counter
from pathlib import Path

import assemble
import truth
from model import DOCX, MIXED_PDF, PHOTO, SCANNED_PDF, TEXT_PDF, XLSX

HERE = Path(__file__).resolve().parent
ARCHIVE = HERE.parent / "archivo-ficticio"


# Lo esencial de ProjectRules.discover (Odín): el nombre tras «Comunidad de Propietarios» llega hasta , . ; o fin de línea
DISCOVER = re.compile(r"comunidad de propietarios\s+(?:de la\s+)?((?:calle|residencial|avenida)\s+[^,.\n;]+)", re.I)
TAIL = re.compile(r"\s+(?:de puerto|puerto albar|se|que|en|y|por|con|de|a)\b.*$", re.I)


def normalize(text):
    plain = unicodedata.normalize("NFKD", text.lower())
    return " ".join(re.sub(r"[^a-z0-9]+", " ", "".join(c for c in plain if not unicodedata.combining(c))).split())


def page_texts(item):
    if item.sheets:
        return []
    return [p[0] if isinstance(p, tuple) else p for p in item.pages]


def archive_folder():
    if not (ARCHIVE / "datos" / "manifiesto.json").exists():
        subprocess.run([sys.executable, str(ARCHIVE / "generar" / "generar.py")], check=True, capture_output=True)
    return ARCHIVE / "datos"


class TestFullSizeLongDocuments(unittest.TestCase):
    def test_full_plan_keeps_long_and_very_long_inside_their_ranges(self):
        import sources
        projects, documents, _ = sources.load_archive(archive_folder())
        plan = assemble.PLANS["completa"]
        communities = assemble.communities_of(projects, documents, plan)
        items = assemble.long_items(communities, plan, 31)
        sizes = Counter(i.size_class for i in items)
        self.assertEqual((300, 150), (sizes["largo"], sizes["muy largo"]))
        for item in items:
            pages = item.expected_odin_pages if item.fmt == XLSX else item.file_pages
            low, high = (30, 99) if item.size_class == "largo" else (150, 500)
            self.assertTrue(low <= pages <= high, (item.path, pages))


class TestSmallArchive(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.archive = assemble.build_archive(archive_folder(), Path("/no/existe"), "pequena", 31)

    def test_is_deterministic(self):
        again = assemble.build_archive(archive_folder(), Path("/no/existe"), "pequena", 31)
        self.assertEqual([(i.path, i.fmt, i.pages) for i in self.archive.items],
                         [(i.path, i.fmt, i.pages) for i in again.items])

    def test_paths_are_unique(self):
        repeated = [p for p, n in Counter(i.path.lower() for i in self.archive.items).items() if n > 1]
        self.assertEqual([], repeated)

    def test_has_long_very_long_and_client_formats(self):
        sizes = Counter(i.size_class for i in self.archive.items)
        formats = {i.real_format for i in self.archive.items}
        self.assertEqual((10, 4), (sizes["largo"], sizes["muy largo"]))
        self.assertTrue({TEXT_PDF, DOCX, XLSX, SCANNED_PDF, MIXED_PDF, "imagen", "foto", "txt", "eml"} <= formats)

    def test_a_photo_has_no_text_so_it_names_no_community(self):
        photos = [i for i in self.archive.items if i.fmt == PHOTO]
        self.assertTrue(photos)
        self.assertEqual({("ninguna", False)}, {(i.clue, i.community_in_text) for i in photos})

    def test_sizes_stay_inside_their_ranges(self):
        for item in self.archive.items:
            pages = item.expected_odin_pages if item.fmt == XLSX else item.file_pages
            low, high = {"largo": (30, 99), "muy largo": (150, 500), "corto": (0, 29)}[item.size_class]
            self.assertTrue(low <= pages <= high, (item.path, item.size_class, pages))

    def test_every_seeded_case_kind_is_there(self):
        kinds = {c.kind for c in self.archive.cases}
        for kind in ("versión que sustituye", "suplemento que modifica", "factura rectificada", "contradicción",
                     "copia exacta", "casi igual (reimpresión)", "no dice de qué comunidad es",
                     "escaneo de un original digital", "de toda la empresa", "no se puede subir"):
            self.assertIn(kind, kinds)

    def test_question_sources_exist_and_needles_fit(self):
        items = {i.path: i for i in self.archive.items}
        for question in self.archive.questions:
            for path, page in question.sources:
                self.assertIn(path, items, question.text)
                self.assertLessEqual(page, items[path].expected_odin_pages, question.text)
        for item in items.values():
            for needle in item.needles:
                self.assertTrue(1 <= needle.page <= item.expected_odin_pages, item.path)

    def test_generated_texts_only_name_real_communities(self):
        known = {normalize(c.name) for c in self.archive.communities}
        for item in self.archive.items:
            if item.origin == "archivo-ficticio":
                continue
            for text in page_texts(item):
                for name in DISCOVER.findall(text):
                    self.assertIn(normalize(TAIL.sub("", name.strip())), known, item.path)

    def test_truth_files_are_written(self):
        with tempfile.TemporaryDirectory() as tmp:
            numbers = truth.write_truth(self.archive, Path(tmp), "pequena", 31)
            names = {p.name for p in Path(tmp).iterdir()}
        self.assertEqual({"verdad.json", "verdad.md", "preguntas.md", "comunidades.txt"}, names)
        self.assertEqual(len(self.archive.items), numbers["ficheros"])
        self.assertGreater(numbers["tramos_de_etiquetado"], 0)


if __name__ == "__main__":
    unittest.main()
