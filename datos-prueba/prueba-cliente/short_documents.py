"""Documentos cortos de relleno, como los que llegan a un despacho cada semana: facturas, presupuestos, convocatorias,
comunicaciones, avisos y correos. Cada uno nombra su comunidad en la cabecera, salvo que se pida lo contrario."""
from dataclasses import dataclass

import world as W

KINDS = ("factura", "presupuesto", "convocatoria", "comunicacion", "aviso", "correo")


@dataclass
class ShortDocument:
    kind: str
    name: str
    title: str
    pages: list


def _invoice(c, rng, year, header):
    trade = rng.choice(list(W.SUPPLIERS))
    number = f"FAC-{year}-{rng.randint(1, 8999):04d}"
    base = round(rng.uniform(45, 3200), 2)
    page = [f"FACTURA Nº {number}", f"Emisor: {W.supplier(rng, trade)} · CIF B-0000{rng.randint(1000, 8999)}",
            *header, f"Fecha: {W.long_date(W.random_day(rng, year))}",
            f"Concepto: {rng.choice(['servicio mensual', 'reparación', 'revisión periódica', 'suministro de material'])}"
            f" de {trade}.", f"Base imponible: {W.eur(base)}. IVA 21 %: {W.eur(base * 0.21)}. Total: {W.eur(base * 1.21)}."]
    return f"factura-{number.lower()}", f"Factura {number}", ["\n".join(page)]


def _budget(c, rng, year, header):
    trade = rng.choice(list(W.SUPPLIERS))
    number = f"P-{year}-{rng.randint(1, 899):03d}"
    items = [f"{rng.choice(['Mano de obra', 'Material', 'Desplazamiento', 'Medios auxiliares'])}: "
             f"{W.eur(rng.uniform(30, 1500))}" for _ in range(rng.randint(3, 7))]
    page = [f"PRESUPUESTO Nº {number} · {W.supplier(rng, trade)}", *header,
            f"Trabajo: {rng.choice(['reparación', 'sustitución', 'revisión'])} de {trade}.", *items,
            f"Validez: {rng.choice([30, 60, 90])} días desde el {W.long_date(W.random_day(rng, year))}."]
    return f"presupuesto-{number.lower()}", f"Presupuesto {number}", ["\n".join(page)]


def _call(c, rng, year, header):
    day = W.random_day(rng, year, rng.choice([2, 3, 10]))
    points = ["Lectura y aprobación del acta anterior.", "Cuentas y presupuesto.", "Renovación de cargos.",
              rng.choice(["Obras de la fachada.", "Cambio de empresa de limpieza.", "Morosidad."]), "Ruegos y preguntas."]
    page = ["CONVOCATORIA DE JUNTA GENERAL", *header, f"Se convoca a los propietarios el {W.long_date(day)} a las "
            f"{rng.randint(18, 20)}:00 en primera convocatoria y media hora después en segunda.", "ORDEN DEL DÍA:",
            *[f"{n}. {p}" for n, p in enumerate(points, 1)], f"El presidente, {c.president}."]
    return f"convocatoria-junta-{day.isoformat()}", f"Convocatoria de junta {W.short_date(day)}", ["\n".join(page)]


def _notice(c, rng, year, header):
    day = W.random_day(rng, year)
    what = rng.choice(["corte de agua por reparación de la acometida", "revisión de los extintores",
                       "fumigación de zonas comunes", "limpieza de la piscina", "poda del arbolado"])
    page = ["COMUNICACIÓN A LOS PROPIETARIOS", *header, f"Les informamos de que el {W.long_date(day)} habrá {what}, "
            f"de {rng.randint(8, 11)}:00 a {rng.randint(12, 15)}:00. Disculpen las molestias.", f"La administración, {W.COMPANY}."]
    return f"comunicacion-{day.isoformat()}", f"Comunicación del {W.short_date(day)}", ["\n".join(page)]


def _sign(c, rng, year, header):
    day = W.random_day(rng, year)
    page = [f"AVISO", *header, rng.choice(["Se ruega cerrar la puerta del garaje.", "Prohibido dejar bicicletas en el portal.",
                                           "La piscina abrirá el 15 de junio.", "No tirar toallitas por el inodoro."]),
            f"{W.short_date(day)} · La administración."]
    return f"aviso-{day.isoformat()}", f"Aviso del {W.short_date(day)}", ["\n".join(page)]


def _email(c, rng, year, header):
    unit, day = rng.choice(c.units), W.random_day(rng, year)
    subject = rng.choice(["Ruido en el piso de arriba", "Mancha de humedad en el techo", "Duda sobre el recibo",
                          "La puerta del garaje no cierra", "Solicitud de certificado de deuda"])
    page = [f"De: {unit.owner} <propietario.{unit.label.replace('º ', '').lower()}@correo.invalid>",
            f"Para: administracion@ribera.invalid", f"Fecha: {W.short_date(day)}", f"Asunto: {subject}", "",
            f"Buenos días. Soy propietario de la vivienda {unit.label}. {subject}: les agradecería que lo revisaran.",
            *header, f"Un saludo, {unit.owner}."]
    return f"correo-{day.isoformat()}-{unit.label.replace('º ', '').lower()}", f"Correo: {subject}", ["\n".join(page)]


BUILDERS = {"factura": _invoice, "presupuesto": _budget, "convocatoria": _call, "comunicacion": _notice,
            "aviso": _sign, "correo": _email}


CLUES = {"cabecera": lambda c: [f"{c.full_name}, {W.CITY}. CIF {c.cif}"],
         "direccion": lambda c: [f"Dirección: {W.short_address(c.name)}, {W.CITY}"],
         "cif": lambda c: [f"Cliente con CIF {c.cif}"],
         "propietario": lambda c: [f"A la atención de {c.president}, presidente de la comunidad."],
         "ninguna": lambda c: []}


def build(kind, c, seed, number, clue="cabecera"):
    """Un documento corto `kind` de la comunidad `c`. `clue` dice cómo la nombra: con su nombre en la cabecera, solo
    con la dirección abreviada, solo con su CIF, por su presidente o de ninguna forma."""
    rng = W.seeded(seed, "corto", kind, c.key, number)
    year = rng.randint(2019, 2026)
    header = CLUES[clue](c)
    name, title, pages = BUILDERS[kind](c, rng, year, header)
    return ShortDocument(kind, f"{name}-{number:03d}", title, pages)


def quota_sheet(c, seed, number):
    """Hoja de cuotas por vivienda de un año (una o dos páginas en Odín): (nombre, título, hojas)."""
    rng = W.seeded(seed, "cuotas", c.key, number)
    year = rng.randint(2018, 2026)
    budget = rng.randint(300, 1400) * 100
    rows = [["Vivienda", "Propietario", "Cuota %", "Cuota anual", "Cuota trimestral"]]
    rows += [[u.label, u.owner, u.share, round(budget * u.share / 100, 2), round(budget * u.share / 400, 2)]
             for u in c.units]
    return f"cuotas-{year}-{number:03d}", f"Cuotas por vivienda {year}", [(f"Cuotas {year}", rows)]
