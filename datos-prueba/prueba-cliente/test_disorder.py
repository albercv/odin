"""Variante desordenada: los mismos documentos, con unos en su sitio, otros en la carpeta de otra comunidad y otros
sueltos, y la verdad (relaciones, casos y preguntas) apuntando a las rutas nuevas."""
import unittest
from collections import Counter
from pathlib import Path

import assemble
import disorder
from test_assemble import archive_folder

NOWHERE = Path("/no/existe")


class TestMessyArchive(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.messy = assemble.build_archive(archive_folder(), NOWHERE, "pequena", 31, "desordenada")
        cls.tidy = assemble.build_archive(archive_folder(), NOWHERE, "pequena", 31)
        cls.folders = {c.name: f"Comunidades/{c.folder}/" for c in cls.messy.communities}

    def test_same_documents_as_the_tidy_archive(self):
        self.assertEqual(len(self.tidy.items), len(self.messy.items))
        self.assertEqual(Counter(i.title for i in self.tidy.items), Counter(i.title for i in self.messy.items))

    def test_tidy_archive_keeps_every_document_in_place(self):
        self.assertEqual({"bien"}, {i.placement for i in self.tidy.items})

    def test_placements_match_their_folders(self):
        self.assertEqual({"bien", "fuera de sitio", "sin sitio"}, {i.placement for i in self.messy.items})
        for item in self.messy.items:
            own = self.folders.get(item.community)
            if item.placement == "fuera de sitio":
                self.assertTrue(item.path.startswith("Comunidades/") and not item.path.startswith(own), item.path)
            if item.placement == "sin sitio":
                self.assertFalse(item.path.startswith("Comunidades/"), item.path)

    def test_paths_are_unique_and_truth_points_to_new_paths(self):
        paths = [i.path.lower() for i in self.messy.items]
        self.assertEqual(len(paths), len(set(paths)))
        existing = {i.path for i in self.messy.items}
        for question in self.messy.questions:
            for path, _ in question.sources:
                self.assertIn(path, existing, question.text)
        for case in self.messy.cases:
            self.assertTrue(set(case.files) <= existing, case.kind)
        for item in self.messy.items:
            for relation in item.relations:
                target = relation.get("copia-exacta-de") or relation.get("sustituye") or relation.get("rectifica")
                if target:
                    self.assertIn(target, existing, item.path)

    def test_truth_explains_the_disorder(self):
        import tempfile
        import truth
        with tempfile.TemporaryDirectory() as tmp:
            truth.write_truth(self.messy, Path(tmp), "pequena", 31)
            summary = (Path(tmp) / "verdad.md").read_text(encoding="utf-8")
        self.assertIn("## Organización (variante desordenada)", summary)
        self.assertIn("baja, solo por la carpeta (equivocada)", summary)

    def test_a_folder_alone_never_gives_a_high_proposal(self):
        proposals = Counter(disorder.expected_proposal(i) for i in self.messy.items)
        self.assertFalse([p for p in proposals if p.startswith("alta") and "texto" not in p], proposals)
        self.assertTrue([p for p in proposals if p.startswith("baja, solo por la carpeta")], proposals)

    def test_some_texts_do_not_name_their_community(self):
        clues = Counter(i.clue for i in self.messy.items)
        self.assertGreater(clues["cabecera"], 0)
        self.assertGreater(sum(n for clue, n in clues.items() if clue != "cabecera"), 0)


if __name__ == "__main__":
    unittest.main()
