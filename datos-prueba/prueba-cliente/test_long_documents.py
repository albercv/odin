"""Documentos largos: deterministas, del tamaño pedido y con cada aguja una sola vez, en la página que dice la verdad."""
import re
import unittest

import long_documents as L
import world as W

MINUTES = "\n".join(f"{n}º A, D. Propietario Prueba {n} (5,00 %)" for n in range(1, 21))


def normalized(text):
    return " ".join(text.split())


class TestLongDocuments(unittest.TestCase):
    def setUp(self):
        self.community = W.community("c1-calle-pino-26", "Calle Pino 26", "CP Calle Pino 26", MINUTES)

    def test_community_takes_owners_from_the_minutes(self):
        self.assertEqual(20, len(self.community.units))
        self.assertEqual("Propietario Prueba 1", self.community.units[0].owner)

    def test_every_kind_is_deterministic_long_and_has_its_needles_once(self):
        for kind in L.KINDS:
            with self.subTest(kind=kind):
                document = L.build(kind, self.community, 32, seed=7)
                again = L.build(kind, self.community, 32, seed=7)
                self.assertEqual(document.pages, again.pages)
                self.assertGreaterEqual(len(document.pages), 30)
                for needle in document.needles:
                    self.assertIn(needle.phrase, normalized(document.pages[needle.page - 1]))
                    self.assertEqual(1, sum(needle.phrase in normalized(p) for p in document.pages))

    def test_books_by_year_stay_between_min_and_last_year(self):
        for kind in L.BY_YEAR:
            with self.subTest(kind=kind):
                text = "\n".join(L.build(kind, self.community, 40, seed=3).pages)
                found = re.findall(r"\b\d\d/\d\d/((?:19|20)\d\d)\b|\b(?:de|DE|ejercicio) ((?:19|20)\d\d)\b", text)
                years = {int(a or b) for a, b in found}
                self.assertTrue(years)
                self.assertGreaterEqual(min(years), L.MIN_YEAR - 1)
                self.assertLessEqual(max(years), L.LAST_YEAR)

    def test_very_long_kinds_reach_hundreds_of_pages(self):
        for kind in ("dossier-cuentas", "proyecto-obra"):
            self.assertGreaterEqual(len(L.build(kind, self.community, 300, seed=1).pages), 300)


if __name__ == "__main__":
    unittest.main()
