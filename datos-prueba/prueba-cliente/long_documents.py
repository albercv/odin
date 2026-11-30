"""Documentos largos y muy largos de una comunidad, generados por programa: libro de actas, libro diario, registro de
avisos, informe de evaluación del edificio, contrato de mantenimiento con anexos, expediente de reclamación de deuda,
dossier de cuentas con sus facturas y proyecto de obra con mediciones. Cada tipo da bloques con datos que cambian
(fechas, importes, viviendas, proveedores) y unas agujas: datos que se preguntan, enterrados hacia la mitad, con
importes acabados en ,37 y números de la serie 9000 que no salen en el resto del texto. Los libros por años acaban en
LAST_YEAR y no empiezan antes de MIN_YEAR (importes en euros)."""
import datetime
import itertools
from dataclasses import dataclass

import pagination
import world as W
from pagination import PAGE_BREAK, Needle

LAST_YEAR, MIN_YEAR = 2026, 2002
COUNT_ALL = 10 ** 9


@dataclass
class LongDocument:
    kind: str
    title: str
    pages: list
    needles: list


def _share(units):
    return f"{sum(u.share for u in units):.2f}".replace(".", ",")


def _votes(c, rng):
    present = rng.sample(c.units, max(3, int(len(c.units) * rng.uniform(0.45, 0.8))))
    against = [u for u in present if rng.random() < 0.18]
    abstain = [u for u in present if u not in against and rng.random() < 0.08]
    return present, (f"Votos a favor: {len(present) - len(against) - len(abstain)} propietarios. En contra: "
                     f"{len(against)} ({_share(against)} %). Abstenciones: {len(abstain)} ({_share(abstain)} %).")


# ----------------------------------------------------------------------------------------- libro de actas
WORKS = ["la bajante del patio", "la puerta del garaje", "el portero automático", "el cuadro eléctrico de zonas comunes",
         "las humedades del sótano", "la barandilla de la escalera", "el pavimento del portal", "la red de saneamiento"]
OPINIONS = ["pide que se soliciten más presupuestos", "considera que el importe es excesivo",
            "recuerda que el problema viene de lejos", "propone esperar a la próxima junta",
            "pregunta si lo cubre el seguro", "solicita que conste en acta su desacuerdo", "apoya la propuesta"]


def _debate(c, rng):
    return [f"Toma la palabra el propietario de la vivienda {rng.choice(c.units).label}, que {rng.choice(OPINIONS)}."
            for _ in range(rng.randint(1, 3))]


def _agenda_point(c, rng, year):
    trade = rng.choice(list(W.SUPPLIERS))
    amount = rng.randint(8, 900) * 50 + rng.choice([0, 25])
    options = [
        f"Aprobación de las cuentas del ejercicio {year - 1}: gastos de {W.eur(amount * 9)} y saldo final en "
        f"{W.BANK} de {W.eur(amount * 1.3)}.",
        f"Presupuesto ordinario de {year}: {W.eur(amount * 11)}, repartido según la cuota de participación.",
        f"Reparación de {rng.choice(WORKS)} con {W.supplier(rng, trade)}, presupuesto de {W.eur(amount)}.",
        f"Renovación del contrato de {trade} con {W.supplier(rng, trade)} por {W.eur(amount / 10)} al mes más IVA.",
        f"Reclamación de la deuda de la vivienda {rng.choice(c.units).label}, que asciende a {W.eur(amount / 3)}: "
        "se faculta al presidente y a la administración para reclamarla por vía judicial.",
        f"Fondo de reserva: se fija en el {rng.choice([10, 12, 15])} % del presupuesto ordinario.",
        f"Renovación del seguro con {rng.choice(W.INSURERS)}, prima anual de {W.eur(amount / 2)}.",
    ]
    return rng.choice(options)


def _minutes(c, rng, day, kind):
    present, votes = _votes(c, rng)
    head = [f"ACTA DE LA JUNTA GENERAL {kind.upper()} DE PROPIETARIOS", c.full_name.upper(),
            f"Fecha: {W.long_date(day)}. Hora: {rng.randint(18, 20)}:{rng.choice(['00', '15', '30'])}, en segunda "
            f"convocatoria. Preside: {c.president}. Secretario: {W.COMPANY}."]
    attendees = ["ASISTENTES:"] + [f"{u.label}, {u.owner} ({u.share:.2f} %)".replace(".", ",") for u in present]
    points = [[f"{n}. {_agenda_point(c, rng, day.year)}"] + _debate(c, rng) + [votes]
              for n in range(1, rng.randint(4, 7))]
    requests = [["RUEGOS Y PREGUNTAS."] + _debate(c, rng)]
    close = [f"Sin más asuntos, se levanta la sesión. En {W.CITY}, a {W.long_date(day)}.", "El presidente. El secretario."]
    return [head, attendees] + points + requests + [close]


def minutes_blocks(c, rng, start):
    for year in range(start, LAST_YEAR + 1):
        for month, kind in [(3, "ordinaria")] + ([(rng.randint(5, 11), "extraordinaria")] if rng.random() < 0.6 else []):
            yield from _minutes(c, rng, W.random_day(rng, year, month), kind)


def minutes_needles(c, rng):
    supplier = W.supplier(rng, "pintura")
    amount = rng.randint(180, 420) * 100 + 0.37
    old, new = rng.randint(25, 40), rng.randint(41, 60)
    return [
        Needle("cubierta", [f"ACUERDO ESPECIAL: se aprueba la reparación integral de la cubierta y sus petos con "
                            f"{supplier}, por {W.eur(amount)}, a pagar en tres plazos."],
               f"reparación integral de la cubierta y sus petos con {supplier}",
               f"¿Quién repara la cubierta de {c.name} y por cuánto?", f"{supplier}, por {W.eur(amount)}, en tres plazos.",
               0.5),
        Needle("local-antes", [f"ACUERDO SOBRE EL LOCAL SOCIAL: la reserva del local social cuesta {old},00 € por día."],
               f"la reserva del local social cuesta {old},00 €", f"¿Cuánto cuesta reservar el local social de {c.name}?",
               f"{new},00 € por día; antes costaba {old},00 € (lo cambió una junta posterior, en el mismo libro).", 0.3,
               "valor cambiado dentro del mismo documento"),
        Needle("local-ahora", [f"ACUERDO SOBRE EL LOCAL SOCIAL: se modifica el precio de la reserva del local social, "
                               f"que pasa de {old},00 € a {new},00 € por día."],
               f"pasa de {old},00 € a {new},00 € por día", "", "", 0.75),
    ]


# ----------------------------------------------------------------------------------------- libro diario
def _ledger_entries(c, rng, year, month):
    entries = [(f"Cobro recibo cuota {W.MONTHS[month - 1]} vivienda {u.label}", 0, round(u.share * rng.uniform(9, 14), 2))
               for u in c.units if rng.random() < 0.95]
    for trade in rng.sample(list(W.SUPPLIERS), rng.randint(2, 5)):
        number = f"FAC-{year}-{rng.randint(1, 8999):04d}"
        entries.append((f"Factura {number} de {W.supplier(rng, trade)} ({trade})", round(rng.uniform(60, 2400), 2), 0))
    entries.append((f"Comisión de mantenimiento {W.BANK}", round(rng.uniform(4, 18), 2), 0))
    return entries


def _ledger_month(c, rng, year, month, balance):
    lines = [f"{W.MONTHS[month - 1].upper()} DE {year}", "Fecha | Asiento | Concepto | Debe | Haber | Saldo"]
    for n, (concept, debit, credit) in enumerate(_ledger_entries(c, rng, year, month), 1):
        balance += credit - debit
        day = W.short_date(datetime.date(year, month, min(28, n)))
        lines.append(f"{day} | {year}{month:02d}{n:03d} | {concept} | {W.eur(debit) if debit else '-'} | "
                     f"{W.eur(credit) if credit else '-'} | {W.eur(balance)}")
    return lines, balance


def ledger_blocks(c, rng, start):
    balance = rng.uniform(3000, 25000)
    for year in range(start, LAST_YEAR + 1):
        for month in range(1, 13):
            lines, balance = _ledger_month(c, rng, year, month, balance)
            for i in range(0, len(lines), 12):
                yield lines[i:i + 12]


def ledger_needles(c, rng):
    year = rng.randint(2019, 2025)
    supplier = W.supplier(rng, "fontanería")
    number = f"FAC-{year}-{rng.randint(9000, 9999)}"
    amount = rng.randint(1500, 7800) + 0.37
    unit = rng.choice(c.units)
    returned = round(unit.share * 11.3, 2) + 0.01
    return [
        Needle("bomba", [f"AJUSTE MANUAL | Factura {number} de {supplier}: sustitución de la bomba del aljibe | "
                         f"{W.eur(amount)}"],
               f"Factura {number} de {supplier}", f"¿Cuánto se pagó por cambiar la bomba del aljibe de {c.name}?",
               f"{W.eur(amount)} a {supplier} (factura {number}).", 0.45),
        Needle("devolucion", [f"Devolución por {W.BANK} del recibo de la vivienda {unit.label} ({unit.owner}): "
                              f"{W.eur(returned)}, motivo: cuenta cancelada."],
               f"recibo de la vivienda {unit.label} ({unit.owner})", f"¿Por qué se devolvió un recibo de la vivienda "
               f"{unit.label} de {c.name} y de cuánto era?", f"{W.eur(returned)}; la cuenta estaba cancelada.", 0.6),
    ]


# ----------------------------------------------------------------------------------------- registro de avisos
PROBLEMS = {
    "fontanería": ["fuga en el montante de agua fría", "atasco en la bajante de la cocina", "goteo en el contador general",
                   "humedad en el techo del garaje bajo la vivienda", "rotura de la llave de paso de la planta"],
    "electricidad": ["fallo del alumbrado de la escalera", "salta el diferencial del garaje",
                     "temporizador del portal averiado", "luz de emergencia que no enciende"],
    "ascensores": ["ascensor parado entre plantas", "puerta de cabina que no cierra", "ruido en la maniobra"],
    "cerrajería": ["cerradura del portal forzada", "muelle de la puerta del garaje roto", "llave del trastero perdida"],
    "limpieza": ["pintadas en la fachada", "restos de obra en el rellano", "excrementos en el jardín"],
    "jardinería": ["rama de pino caída sobre la acera", "riego por goteo roto", "plaga de procesionaria"],
}
ACTIONS = ["Se avisa al gremio el mismo día.", "Se informa al propietario afectado por correo.",
           "Se pide presupuesto previo.", "Se comunica al seguro de la comunidad.", "Se coloca aviso en el portal."]


def incident_blocks(c, rng, start):
    for year in range(start, LAST_YEAR + 1):
        for n in range(1, len(c.units) * rng.randint(4, 8)):
            trade = rng.choice(list(PROBLEMS))
            day = W.random_day(rng, year)
            yield [f"Aviso nº {year}-{n:04d} · {W.short_date(day)} · {rng.choice(c.units).label}",
                   f"Gremio: {trade}. Descripción: {rng.choice(PROBLEMS[trade])}. {rng.choice(ACTIONS)}",
                   f"Proveedor: {W.supplier(rng, trade)}. Coste: {W.eur(rng.uniform(40, 1900))}. "
                   f"Estado: resuelto en {rng.randint(1, 21)} días."]


def incident_needles(c, rng):
    year = rng.randint(2018, 2025)
    supplier = W.supplier(rng, "fontanería")
    place = rng.randint(3, 40)
    amount = rng.randint(2100, 9800) + 0.37
    day = W.random_day(rng, year)
    return [Needle("colector", [f"Aviso nº {year}-{rng.randint(9000, 9999)} · {W.short_date(day)} · Garaje",
                                f"Gremio: fontanería. Descripción: rotura del colector general bajo la plaza de garaje "
                                f"{place}; se inunda el foso. Proveedor: {supplier}. Coste: {W.eur(amount)}."],
                   f"rotura del colector general bajo la plaza de garaje {place}",
                   f"¿Cuándo se rompió el colector general del garaje de {c.name}, quién lo arregló y cuánto costó?",
                   f"El {W.long_date(day)}, bajo la plaza {place}; lo arregló {supplier} por {W.eur(amount)}.", 0.55)]


# ----------------------------------------------------------------------------------------- informe del edificio
ELEMENTS = ["cimentación", "estructura vertical", "forjados", "fachada principal", "fachada posterior", "cubierta",
            "carpinterías", "saneamiento", "abastecimiento de agua", "instalación eléctrica", "gas", "ascensores",
            "protección contra incendios", "accesibilidad"]
OBSERVATIONS = ["sin lesiones apreciables", "fisuras capilares sin movimiento", "desprendimiento puntual del revestimiento",
                "manchas de humedad por capilaridad", "oxidación superficial de elementos metálicos",
                "sellados envejecidos", "falta de señalización", "tubería de fibrocemento sin deterioro"]


def inspection_blocks(c, rng, start):
    yield [f"INFORME DE EVALUACIÓN DEL EDIFICIO (IEE) · {c.full_name}",
           f"Técnico: arquitecto {W.person(rng)}, colegiado nº {rng.randint(1000, 8999)}. Visitas desde "
           f"{W.long_date(W.random_day(rng, LAST_YEAR - 1, 1))}."]
    for round_ in itertools.count(1):
        for number, element in enumerate(ELEMENTS, 1):
            grade = rng.choice(["leve", "leve", "importante", "sin deficiencias"])
            yield [f"{round_}.{number} {element.upper()} (visita {round_})",
                   f"Observación: {rng.choice(OBSERVATIONS)}. Calificación: {grade}.",
                   f"Medida propuesta: {rng.choice(['seguimiento', 'reparación local', 'revisión por empresa autorizada'])}."]
        for unit in c.units:
            yield [f"Vivienda {unit.label} (visita {round_}): estancias revisadas {rng.randint(3, 7)}; "
                   f"humedades: {rng.choice(['no', 'no', 'sí, en baño', 'sí, en dormitorio'])}; "
                   f"fisuras: {rng.choice(['no', 'no', 'tabique de cocina', 'encuentro con techo'])}."]


def inspection_needles(c, rng):
    place, months = rng.randint(2, 30), rng.choice([3, 6, 9])
    return [Needle("deficiencia", [f"DEFICIENCIA GRAVE: armaduras vistas con corrosión en la viga del forjado del garaje "
                                   f"junto a la plaza {place}. Plazo de subsanación: {months} meses. Se recomienda apuntalar."],
                   f"armaduras vistas con corrosión en la viga del forjado del garaje junto a la plaza {place}",
                   f"¿Qué deficiencia grave encontró la evaluación del edificio de {c.name} y en qué plazo hay que "
                   "arreglarla?", f"Armaduras vistas con corrosión en la viga del garaje junto a la plaza {place}; "
                   f"{months} meses.", 0.5)]


# ----------------------------------------------------------------------------------------- contrato con anexos
CLAUSES = ["Objeto del contrato", "Duración y prórroga", "Precio y forma de pago", "Revisión de precios",
           "Obligaciones del mantenedor", "Obligaciones de la comunidad", "Seguros", "Subcontratación",
           "Protección de datos", "Resolución", "Jurisdicción"]


def _clause(rng, n, clause):
    return [f"CLÁUSULA {n}. {clause.upper()}"] + [
        f"{n}.{k} {rng.choice(['El mantenedor', 'La comunidad', 'Las partes'])} "
        f"{rng.choice(['se obliga a', 'podrá', 'deberá'])} "
        f"{rng.choice(['comunicar por escrito', 'conservar la documentación', 'revisar las condiciones', 'atender los avisos'])} "
        f"{rng.choice(['en un plazo de 15 días', 'con una antelación de dos meses', 'en cada visita', 'según la normativa vigente'])}."
        for k in range(1, rng.randint(3, 7))]


CHECKS = ["frenos", "cables y poleas", "puertas de piso", "puerta de cabina", "botoneras", "alumbrado de cabina",
          "foso", "cuarto de máquinas", "comunicación bidireccional", "nivelación de parada"]


def _visit(rng, number, day):
    checks = [f"  - {item}: {rng.choice(['correcto', 'correcto', 'correcto', 'ajustado', 'engrasado', 'pendiente de pieza'])}"
              for item in rng.sample(CHECKS, rng.randint(4, 7))]
    return [f"ANEXO III. Parte de visita nº {number:04d} · {W.short_date(day)} · Técnico: {W.person(rng)}"] + checks + [
        f"  Observaciones: {rng.choice(['ninguna', 'se avisa al presidente', 'se deja nota en el cuarto de máquinas'])}."]


def contract_blocks(c, rng, start):
    company = W.supplier(rng, "ascensores")
    yield ["CONTRATO DE MANTENIMIENTO INTEGRAL DE ASCENSORES", f"Entre la {c.full_name} y {company}.",
           f"En {W.CITY}, a {W.long_date(W.random_day(rng, start, 1))}."]
    for n, clause in enumerate(CLAUSES, 1):
        yield _clause(rng, n, clause)
    for visit in range(1, 12 * (LAST_YEAR - start + 1) + 1):
        yield _visit(rng, visit, W.random_day(rng, start + (visit - 1) // 12, (visit - 1) % 12 + 1))


def contract_needles(c, rng):
    hours, penalty = rng.choice([2, 3, 4]), rng.randint(60, 240) + 0.37
    return [Needle("penalizacion", [f"CLÁUSULA ADICIONAL. En los avisos con personas atrapadas, el mantenedor acudirá en "
                                    f"un plazo de {hours} horas; por cada hora de retraso abonará {W.eur(penalty)}."],
                   f"por cada hora de retraso abonará {W.eur(penalty)}",
                   f"¿Qué penalización paga la empresa de ascensores de {c.name} si tarda en rescatar a alguien atrapado?",
                   f"{W.eur(penalty)} por hora de retraso sobre un plazo de {hours} horas.", 0.5)]


# ----------------------------------------------------------------------------------------- reclamación de deuda
REMINDERS = ["no se recoge", "se recoge sin respuesta", "contesta pidiendo aplazamiento", "paga una parte y deja el resto"]


def _debtor_year(rng, unit, year, debt):
    lines = [f"{unit.label} · {unit.owner} · ejercicio {year}"]
    for month in range(1, 13):
        if rng.random() < 0.7:
            fee = round(unit.share * rng.uniform(10, 13), 2)
            debt += fee
            lines.append(f"  Recibo de {W.MONTHS[month - 1]} de {year}: {W.eur(fee)}, devuelto por {W.BANK}; gastos "
                         f"de devolución {W.eur(rng.uniform(2, 6))}. Deuda acumulada: {W.eur(debt)}.")
    lines.append(f"  Requerimiento por burofax de {year}: {rng.choice(REMINDERS)}.")
    return lines, debt


def court_blocks(c, rng, start):
    debtors = rng.sample(c.units, min(len(c.units), rng.randint(3, 6)))
    yield [f"EXPEDIENTE DE RECLAMACIÓN DE DEUDAS · {c.full_name}",
           "Deudores: " + "; ".join(f"{u.owner} ({u.label})" for u in debtors) + "."]
    debts = {u.label: 0.0 for u in debtors}
    for year in range(start, LAST_YEAR + 1):
        for unit in debtors:
            lines, debts[unit.label] = _debtor_year(rng, unit, year, debts[unit.label])
            yield lines


def court_needles(c, rng):
    number, court = f"{rng.randint(100, 999)}/{rng.randint(2021, 2025)}", rng.randint(1, 9)
    amount = rng.randint(3000, 14000) + 0.37
    return [Needle("monitorio", [f"Procedimiento monitorio nº {number} del Juzgado de Primera Instancia nº {court} de "
                                 f"{W.CITY}. Cantidad reclamada: {W.eur(amount)}."],
                   f"Procedimiento monitorio nº {number}",
                   f"¿Por cuánto y en qué juzgado se reclamó la deuda del moroso de {c.name}?",
                   f"{W.eur(amount)}; Juzgado de Primera Instancia nº {court} de {W.CITY}, monitorio {number}.", 0.5)]


# ----------------------------------------------------------------------------------------- dossier de cuentas
ITEMS = {"fontanería": ["Desatasco con equipo de presión", "Sustitución de tramo de tubería", "Mano de obra de oficial"],
         "electricidad": ["Sustitución de luminaria LED", "Revisión del cuadro", "Cambio de detector de presencia"],
         "limpieza": ["Servicio mensual de limpieza", "Limpieza de cristales del portal", "Productos de limpieza"],
         "jardinería": ["Mantenimiento mensual del jardín", "Poda de arbolado", "Reposición de plantas"],
         "ascensores": ["Cuota de mantenimiento", "Sustitución de pulsador", "Rescate fuera de horario"],
         "cerrajería": ["Cambio de bombín", "Ajuste de muelle", "Copias de llave"]}


def _invoice(c, rng, year, number):
    trade = rng.choice(list(ITEMS))
    lines = [(item, rng.randint(1, 6), round(rng.uniform(12, 380), 2)) for item in rng.sample(ITEMS[trade], 2)]
    base = sum(q * p for _, q, p in lines)
    return [PAGE_BREAK, f"FACTURA Nº {year}-{number:04d} · {W.supplier(rng, trade)} · CIF B-0000{rng.randint(1000, 8999)}",
            f"Cliente: {c.full_name}, CIF {c.cif}", f"Fecha: {W.long_date(W.random_day(rng, year))}"] + [
        f"{item} · {qty} ud · {W.eur(price)} · {W.eur(qty * price)}" for item, qty, price in lines] + [
        f"Base imponible: {W.eur(base)}. IVA 21 %: {W.eur(base * 0.21)}. Total: {W.eur(base * 1.21)}.",
        f"Forma de pago: transferencia a la cuenta ES00 0000 {rng.randint(1000, 9999)} …"]


def dossier_blocks(c, rng, start):
    year = LAST_YEAR - 1
    yield [f"DOSSIER DE CUENTAS DEL EJERCICIO {year} · {c.full_name}",
           "Contiene el resumen de gastos e ingresos y una copia de cada factura y justificante del ejercicio."]
    for number in itertools.count(1):
        yield _invoice(c, rng, year, number)


def dossier_needles(c, rng):
    year, supplier = LAST_YEAR - 1, W.supplier(rng, "seguridad")
    amount = rng.randint(900, 4800) + 0.37
    return [Needle("camaras", [PAGE_BREAK, f"FACTURA Nº {year}-9{rng.randint(100, 999)} · {supplier}",
                               f"Cliente: {c.full_name}, CIF {c.cif}",
                               f"Instalación de cámaras de videovigilancia en el garaje y el portal. Total: {W.eur(amount)}."],
                   "Instalación de cámaras de videovigilancia en el garaje y el portal",
                   f"¿Cuánto costó instalar las cámaras de {c.name} y quién las instaló?", f"{W.eur(amount)}, {supplier}.",
                   0.5)]


# ----------------------------------------------------------------------------------------- proyecto de obra
CHAPTERS = ["Actuaciones previas", "Demoliciones", "Andamios y medios auxiliares", "Revestimientos de fachada",
            "Impermeabilizaciones", "Carpintería metálica", "Pinturas", "Gestión de residuos", "Seguridad y salud"]
WORK_ITEMS = ["Picado de revestimiento existente", "Enfoscado maestreado con mortero de cemento",
              "Malla de fibra de vidrio en encuentros", "Pintura pétrea en paramentos verticales",
              "Lámina impermeabilizante bituminosa", "Sellado de juntas con masilla de poliuretano",
              "Andamio tubular homologado (alquiler mensual)", "Retirada de escombros a vertedero autorizado"]
UNITS = ["m²", "ml", "ud", "m³", "kg", "mes"]


def project_blocks(c, rng, start):
    yield [f"PROYECTO DE REHABILITACIÓN DE FACHADAS Y CUBIERTA · {c.full_name}",
           f"Arquitecto redactor: {W.person(rng)}. Memoria, pliego de condiciones, mediciones y presupuesto."]
    for round_ in itertools.count(1):
        for number, chapter in enumerate(CHAPTERS, 1):
            yield [PAGE_BREAK, f"CAPÍTULO {number:02d}.{round_:02d} · {chapter.upper()} (fase {round_})"]
            for item in range(1, rng.randint(14, 30)):
                quantity, price = round(rng.uniform(1, 900), 2), round(rng.uniform(3, 95), 2)
                yield [f"C{number:02d}.{round_:02d}.{item:03d} {rng.choice(WORK_ITEMS)}, zona "
                       f"{rng.choice(['portal A', 'portal B', 'patio de luces', 'fachada a calle', 'cubierta'])}. "
                       f"{quantity} {rng.choice(UNITS)} × {W.eur(price)} = {W.eur(quantity * price)}"]


def project_needles(c, rng):
    months, amount = rng.randint(7, 16), rng.randint(250, 690) * 1000 + 0.37
    return [Needle("plazo", [f"PLAZO Y PRESUPUESTO GLOBAL: el plazo de ejecución de la obra es de {months} meses y el "
                             f"presupuesto de ejecución por contrata asciende a {W.eur(amount)}."],
                   f"el plazo de ejecución de la obra es de {months} meses",
                   f"¿Cuánto dura y cuánto cuesta la obra de rehabilitación de fachadas de {c.name} según el proyecto?",
                   f"{months} meses y {W.eur(amount)} de presupuesto de ejecución por contrata.", 0.5)]


KINDS = {
    "libro-actas": ("Libro de actas", minutes_blocks, minutes_needles),
    "libro-diario": ("Libro diario de contabilidad", ledger_blocks, ledger_needles),
    "registro-avisos": ("Registro de avisos e incidencias", incident_blocks, incident_needles),
    "evaluacion-edificio": ("Informe de evaluación del edificio", inspection_blocks, inspection_needles),
    "contrato-ascensores": ("Contrato de mantenimiento de ascensores con anexos", contract_blocks, contract_needles),
    "reclamacion-deuda": ("Expediente de reclamación de deuda", court_blocks, court_needles),
    "dossier-cuentas": ("Dossier de cuentas con facturas", dossier_blocks, dossier_needles),
    "proyecto-obra": ("Proyecto de rehabilitación de fachadas", project_blocks, project_needles),
}
BY_YEAR = {"libro-actas", "libro-diario", "registro-avisos", "contrato-ascensores", "reclamacion-deuda"}


def _attempt(kind, c, target_pages, seed, layout, start, cap=True):
    label, blocks, needles_of = KINDS[kind]
    rng = W.seeded(seed, kind, c.key, target_pages)
    needles = needles_of(c, rng)
    paginator = pagination.Paginator([f"{label} · {c.full_name}"], target_pages if cap else COUNT_ALL, needles, layout)
    return LongDocument(kind, f"{label} · {c.name}", pagination.fill(paginator, blocks(c, rng, start)), needles)


def _start_year(kind, c, target_pages, seed, layout):
    """El año más reciente desde el que el libro, entero hasta LAST_YEAR, llega a las páginas pedidas."""
    start = LAST_YEAR
    while start > MIN_YEAR:
        covered = len(_attempt(kind, c, target_pages, seed, layout, start, cap=False).pages)
        if covered >= target_pages:
            return start
        years = LAST_YEAR - start + 1
        start = max(MIN_YEAR, start - max(1, round(years * (target_pages - covered) / max(covered, 1))))
    return MIN_YEAR


def build(kind, c, target_pages, seed, layout=None):
    """El documento `kind` de la comunidad `c`, de unas `target_pages` páginas (menos si un libro por años no llega
    desde MIN_YEAR)."""
    layout = layout or pagination.Layout()
    start = _start_year(kind, c, target_pages, seed, layout) if kind in BY_YEAR else LAST_YEAR - 2
    return _attempt(kind, c, target_pages, seed, layout, start)
