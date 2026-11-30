"""El paginador llega a las páginas pedidas, no parte bloques y deja cada aguja en mitad del documento."""
import itertools
import unittest

from pagination import PAGE_BREAK, Layout, Needle, Paginator, fill


def blocks():
    for n in itertools.count(1):
        yield [f"Bloque {n}: primera línea", f"Bloque {n}: segunda línea", f"Bloque {n}: tercera línea"]


class TestPaginator(unittest.TestCase):
    def make(self, target, needles=()):
        return Paginator(["LIBRO DE PRUEBA", "Comunidad de Propietarios Calle Pino 26"], target, list(needles),
                         Layout(page_lines=20, line_chars=60))

    def test_reaches_target_pages(self):
        pages = fill(self.make(30), blocks())
        self.assertIn(len(pages), (30, 31))
        self.assertTrue(pages[0].startswith("LIBRO DE PRUEBA\nComunidad de Propietarios Calle Pino 26\nPágina 1\n"))
        self.assertIn("\nPágina 17\n", pages[16])

    def test_blocks_are_not_split(self):
        for page in fill(self.make(12), blocks()):
            numbers = {line.split(":")[0] for line in page.splitlines() if line.startswith("Bloque")}
            for number in numbers:
                self.assertEqual(3, sum(line.startswith(number + ":") for line in page.splitlines()))

    def test_needle_lands_in_the_middle_on_the_page_it_reports(self):
        needle = Needle("N1", ["Acuerdo enterrado: placas solares por 48.300,00 €."], "placas solares por 48.300,00 €",
                        "¿?", "48.300 €", position=0.5)
        pages = fill(self.make(40, [needle]), blocks())
        self.assertIn(needle.page, range(19, 23))
        self.assertIn(needle.phrase, pages[needle.page - 1])
        self.assertEqual(1, sum(needle.phrase in p for p in pages))

    def test_page_break_block_starts_a_new_page(self):
        paginator = self.make(3)
        paginator.add(["Factura 1"])
        paginator.add([PAGE_BREAK, "Factura 2"])
        pages = paginator.finish()
        self.assertEqual(2, len(pages))
        self.assertIn("Factura 2", pages[1])

    def test_stops_with_one_short_block_per_page(self):
        short_pages = ([PAGE_BREAK, f"Factura {n}"] for n in itertools.count(1))
        self.assertIn(len(fill(self.make(5), short_pages)), (5, 6))

    def test_unplaced_needle_goes_to_the_end(self):
        needle = Needle("N2", ["Dato final"], "Dato final", "¿?", "x", position=5.0)
        pages = fill(self.make(3, [needle]), blocks())
        self.assertIn("Dato final", pages[needle.page - 1])


if __name__ == "__main__":
    unittest.main()
