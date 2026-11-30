"""El mundo ficticio de la prueba como cliente: comunidades con sus viviendas y propietarios, proveedores y utilidades
de formato. Todo inventado: los nombres de proveedor combinan palabras sin marca conocida y los CIF son H-0000xxxx."""
import datetime
import random
import re
import zlib
from dataclasses import dataclass, field

CITY = "Puerto Albar"
COMPANY = "Administraciones Ribera"
FIRST_NAMES = ["Alberto", "Rosa", "Pablo", "Elena", "Diego", "Nuria", "Óscar", "Pilar", "Iván", "Sara", "Rubén",
               "Alicia", "Marcos", "Lucía", "Hugo", "Inés", "Tomás", "Carmen", "Gonzalo", "Beatriz", "Andrés", "Irene",
               "Jaime", "Marina", "Félix", "Celia", "Víctor", "Laura", "Ramón", "Silvia", "Emilio", "Teresa"]
SURNAMES = ["Benítez", "Crespo", "Delgado", "Esteban", "Fuentes", "Guerrero", "Hidalgo", "Lozano", "Medina", "Nieto",
            "Ortega", "Pascual", "Quintana", "Ramos", "Santos", "Toledo", "Vallejo", "Zamora", "Arenas", "Barrios",
            "Cabello", "Duarte", "Escobar", "Ferrer", "Gallardo", "Herrera", "Iglesias", "Jurado", "Lorente", "Molina",
            "Navarro", "Olmedo", "Prieto", "Rivas", "Salinas", "Tapia", "Urrutia", "Vidal", "Yuste", "Zurita"]
SUPPLIERS = {
    "ascensores": ["Ascensores Torvane", "Elevación Quelmar", "Ascensores Brindal Norte"],
    "limpieza": ["Limpiezas Velmora", "Servicios Ostria", "Limpiezas Calbena"],
    "jardinería": ["Jardines Murtal", "Verdes Gavián"],
    "fontanería": ["Fontanería Quelvas", "Hidro Ferrisa", "Desatascos Lindera"],
    "electricidad": ["Electro Vardena", "Instalaciones Tormesa"],
    "protección contra incendios": ["Extintores Salcedra", "PCI Norvento"],
    "piscinas": ["Piscinas Azurel", "Aguas Coralia"],
    "pintura": ["Pinturas Ocaral", "Reformas Belvís"],
    "cerrajería": ["Cerrajería Turmell", "Puertas Garvín"],
    "seguridad": ["Vigilancia Portazul", "Control Merín"],
}
INSURERS = ["Seguros Atalanta", "Mutua Brevia", "Aseguradora Nortia"]
BANK = "Banco Varamar"
MONTHS = ["enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre",
          "noviembre", "diciembre"]
ATTENDEE = re.compile(r"^(\S+ \S+), (?:D\.|Dña\.) (.+?)(?:, representad[ao])? \((\d+,\d+) %\)$", re.M)


@dataclass
class Unit:
    label: str
    owner: str
    share: float  # cuota de participación, en %


@dataclass
class Community:
    key: str
    name: str
    folder: str
    units: list = field(default_factory=list)
    president: str = ""
    cif: str = ""

    @property
    def full_name(self):
        return f"Comunidad de Propietarios {self.name}"


def seeded(*parts):
    """Un `random.Random` estable para una clave (no depende del orden en que se genera lo demás)."""
    return random.Random(zlib.crc32("|".join(map(str, parts)).encode("utf-8")))


def eur(amount):
    """1234.5 -> «1.234,50 €»."""
    whole, cents = f"{amount:,.2f}".split(".")
    return whole.replace(",", ".") + "," + cents + " €"


def long_date(day):
    return f"{day.day} de {MONTHS[day.month - 1]} de {day.year}"


def short_date(day):
    return day.strftime("%d/%m/%Y")


def person(rng):
    return f"{rng.choice(FIRST_NAMES)} {rng.choice(SURNAMES)} {rng.choice(SURNAMES)}"


def supplier(rng, trade):
    return rng.choice(SUPPLIERS[trade])


def random_day(rng, year, month=None):
    month = month or rng.randint(1, 12)
    return datetime.date(year, month, rng.randint(1, 28))


def units_from_minutes(text):
    """Viviendas y propietarios de la lista de asistentes de un acta del archivo ficticio."""
    return [Unit(label, owner, float(share.replace(",", "."))) for label, owner, share in ATTENDEE.findall(text)]


def invented_units(rng, count):
    labels = [f"{floor}º {door}" for floor in range(1, 9) for door in "ABCD"][:count]
    share = round(100 / count, 2)
    return [Unit(label, person(rng), share) for label in labels]


def community(key, name, folder, minutes_text=""):
    rng = seeded("comunidad", key)
    units = units_from_minutes(minutes_text) or invented_units(rng, rng.randint(12, 28))
    return Community(key, name, folder, units, rng.choice(units).owner, f"H-0000{zlib.crc32(key.encode()) % 9000 + 1000}")


SHORT_HEADS = {"Calle": "C/", "Avenida": "Avda.", "Residencial": "Res."}
ADDRESS = re.compile(r"^(Calle|Avenida|Residencial)\s+(.*?)(?:\s+(\d.*))?$")


def short_address(name):
    """La dirección como la escribe un proveedor: «Calle Abeto 16» -> «C/ Abeto, 16»."""
    match = ADDRESS.match(name)
    if not match:
        return name
    head, street, number = match.groups()
    return f"{SHORT_HEADS[head]} {street}" + (f", {number}" if number else "")
