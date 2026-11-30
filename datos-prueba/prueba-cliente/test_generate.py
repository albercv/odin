"""La orden comprueba el disco aunque el destino y su carpeta madre aún no existan (como en la guía)."""
import tempfile
import unittest
from pathlib import Path

import generate


class TestFreeSpace(unittest.TestCase):
    def test_existing_ancestor_of_a_nested_new_folder(self):
        with tempfile.TemporaryDirectory() as tmp:
            target = Path(tmp) / "OdinPruebaCliente" / "datos"
            self.assertEqual(Path(tmp), generate.existing_ancestor(target))

    def test_existing_folder_is_its_own_ancestor(self):
        with tempfile.TemporaryDirectory() as tmp:
            self.assertEqual(Path(tmp), generate.existing_ancestor(Path(tmp)))


if __name__ == "__main__":
    unittest.main()
