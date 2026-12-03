"""El nginx del panel toma la IP del visitante de X-Forwarded-For solo si se la pasa un equipo local (encargo 38).

La comprobación con tráfico de verdad está en el paso 21 de la demostración (mcp/scripts/demo-published.ts).
"""
import ipaddress
import re
import unittest
from pathlib import Path

NGINX = Path(__file__).resolve().parent.parent / "nginx.conf"


class NginxPanelTest(unittest.TestCase):
    def setUp(self):
        self.texto = NGINX.read_text(encoding="utf-8")
        self.cabecera = self.texto.split("location", 1)[0]

    def test_solo_se_fia_de_direcciones_locales(self):
        redes = re.findall(r"^\s*set_real_ip_from\s+(\S+);", self.texto, re.M)
        self.assertTrue(redes, "sin set_real_ip_from la API ve a todos con la IP de Docker")
        for red in redes:
            self.assertTrue(ipaddress.ip_network(red).is_private, f"{red} no es local")

    def test_lee_x_forwarded_for_sin_recursion(self):
        self.assertRegex(self.cabecera, r"(?m)^\s*real_ip_header\s+X-Forwarded-For;")
        self.assertNotRegex(self.texto, r"real_ip_recursive\s+on")

    def test_vale_para_todas_las_rutas(self):
        self.assertEqual(len(re.findall(r"set_real_ip_from", self.cabecera)),
                         len(re.findall(r"set_real_ip_from", self.texto)), "real_ip va antes de cualquier location")


if __name__ == "__main__":
    unittest.main()
