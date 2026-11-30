"""Hojas de cálculo de cliente: el extracto de movimientos bancarios de una comunidad, de miles de filas, con un
movimiento enterrado. Odín parte cada hoja en páginas de 100 filas (la cabecera cuenta como la fila 1 y se repite)."""
import datetime
from dataclasses import dataclass

import world as W
from pagination import Needle

ROWS_PER_PAGE = 100  # SpreadsheetPager.MAX_ROWS; las filas son cortas para no llegar a MAX_CHARS (10.000)
HEADER = ["Fecha", "Concepto", "Importe", "Saldo"]


@dataclass
class Spreadsheet:
    kind: str
    title: str
    sheets: list
    needles: list

    @property
    def pages(self):
        """Páginas que dará Odín: las de cada hoja, más la hoja «Aviso» que añade el escritor."""
        return sum(-(-len(rows) // ROWS_PER_PAGE) for _, rows in self.sheets) + 1


def odin_page(row_number):
    """Página de Odín de la fila `row_number` (1 = cabecera) de la primera hoja."""
    return (row_number - 1) // ROWS_PER_PAGE + 1


def _movement(c, rng, day):
    if rng.random() < 0.7:
        unit = rng.choice(c.units)
        return f"Recibo {W.MONTHS[day.month - 1][:3]} {unit.label}", round(unit.share * rng.uniform(9, 14), 2)
    trade = rng.choice(list(W.SUPPLIERS))
    return f"Pago {W.supplier(rng, trade)} FAC-{day.year}-{rng.randint(1, 8999):04d}", -round(rng.uniform(40, 2400), 2)


def _needle(c, rng, year):
    supplier = W.supplier(rng, "pintura")
    amount = rng.randint(4000, 19000) + 0.37
    concept = f"Transferencia {supplier} impermeabilización azotea FAC-{year}-{rng.randint(9000, 9999)}"
    return Needle("transferencia", [concept], concept,
                  f"¿Cuánto se pagó por impermeabilizar la azotea de {c.name} y a quién?",
                  f"{W.eur(amount)} a {supplier} (transferencia del extracto bancario).", 0.5), -amount


def bank_movements(c, target_pages, seed):
    """Extracto de `target_pages` páginas de Odín. La aguja queda en una fila de hacia la mitad."""
    rng = W.seeded(seed, "movimientos", c.key, target_pages)
    count = target_pages * ROWS_PER_PAGE - 1
    day = datetime.date(2026, 10, 31) - datetime.timedelta(days=count // 3)
    needle, needle_amount = _needle(c, rng, day.year + count // 3 // 730)
    needle_row = count // 2 + 1
    rows, balance = [HEADER], rng.uniform(5000, 30000)
    for n in range(1, count + 1):
        day += datetime.timedelta(days=1 if rng.random() < 0.34 else 0)
        concept, amount = (needle.phrase, needle_amount) if n + 1 == needle_row else _movement(c, rng, day)
        balance += amount
        rows.append([W.short_date(day), concept, amount, round(balance, 2)])
    needle.page = odin_page(needle_row)
    return Spreadsheet("movimientos-banco", f"Movimientos bancarios · {c.name}", [("Movimientos", rows)], [needle])
