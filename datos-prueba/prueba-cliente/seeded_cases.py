"""Casos sembrados con verdad conocida: versiones que sustituyen (con cita y por fecha), un suplemento que modifica,
facturas rectificadas, contradicciones, copias exactas y reimpresiones casi iguales, documentos que no dicen de qué
comunidad son, escaneos de un original digital, un PDF mixto con el dato en la página escaneada y ficheros que Odín no
admite. Cada caso dice qué es verdad y qué debería hacer Odín hoy (develop, sin el encargo 23)."""
import random

import short_documents
import world as W
from model import (COPY, DOCX, EMAIL, EMPTY, MIXED_PDF, OVERSIZED, SCANNED_IMAGE, SCANNED_PDF, TEXT_PDF, UNSUPPORTED,
                   Item, Question, SeededCase)

SCANNED_ODIN = "El escaneo lo lee el OCR; si no está en marcha, espera en «pendiente de lector»."


def folder(c, sub):
    return f"Comunidades/{c.folder}/{sub}"


def _policy(c, number, year, water, replaces=None):
    first = ["PÓLIZA DE SEGURO MULTIRRIESGO DE COMUNIDADES · Seguros Atalanta", f"Póliza nº {number}",
             f"Tomador: {c.full_name}, CIF {c.cif}", f"Domicilio del riesgo: {c.name}, {W.CITY}",
             f"Fecha de efecto: 1 de octubre de {year}. Duración anual prorrogable."]
    if replaces:
        first.append(f"Esta póliza sustituye a la póliza nº {replaces} desde el 1 de octubre de {year}.")
    second = ["CONDICIONES PARTICULARES", f"Continente asegurado: {W.eur(1_850_000 + year)}.",
              f"Franquicias: daños por agua, {water} euros por siniestro; rotura de cristales, 90 euros.",
              "Responsabilidad civil: 600.000 euros por siniestro."]
    return ["\n".join(first), "\n".join(second)]


def water_values(index):
    """Franquicia de agua de la póliza vieja y de la nueva de la pareja `index`."""
    return 300 + 25 * index, 450 + 25 * index


def _version_pair(c, index, fmt_old, fmt_new):
    old_id, new_id = f"NRT-{4400 + index}-2023", f"NRT-{5500 + index}-2025"
    old_water, new_water = water_values(index)
    base = folder(c, "Seguros")
    old = Item(f"{base}/poliza-{old_id}.{'docx' if fmt_old == DOCX else 'pdf'}", fmt_old, f"Póliza {old_id}", c.name,
               "sembrado", _policy(c, old_id, 2023, old_water))
    new = Item(f"{base}/poliza-{new_id}.{'docx' if fmt_new == DOCX else 'pdf'}", fmt_new, f"Póliza {new_id}", c.name,
               "sembrado", _policy(c, new_id, 2025, new_water, old_id), relations=[{"sustituye": old.path}])
    return old, new, old_water, new_water


def versions(communities):
    """Tres parejas de pólizas: digital y digital, escaneada y digital, Word y Word. La nueva cita a la vieja."""
    items, cases, questions = [], [], []
    for index, (c, fmts) in enumerate(zip(communities, [(TEXT_PDF, TEXT_PDF), (SCANNED_PDF, TEXT_PDF), (DOCX, DOCX)])):
        old, new, old_water, new_water = _version_pair(c, index, *fmts)
        today = ["La primera carga propone «versión» por la cita y queda el vínculo «sustituye».",
                 "La vieja es un escaneo: la primera carga no busca la cita en escaneos y puede no proponer la versión; "
                 "el vínculo por identificador sí debería salir cuando el OCR la lea.",
                 "Las dos en Word (una página cada una en Odín): debería proponer la versión por la cita."][index]
        items += [old, new]
        cases.append(SeededCase("versión que sustituye", [old.path, new.path],
                                f"La póliza nueva sustituye a la vieja: franquicia de agua {new_water} € (antes {old_water} €).",
                                today))
        if index:
            questions.append(Question("Marta", f"¿Qué franquicia por daños por agua tiene ahora el seguro de {c.name}?",
                                      f"{new_water} € (póliza de 2025, que sustituye a la de 2023 con {old_water} €).",
                                      [(new.path, 2 if fmts[1] != DOCX else 1), (old.path, 2 if fmts[0] != DOCX else 1)],
                                      "versión", today, "sembrado"))
    return items, cases, questions


def supplement(c, policy_number, new_water):
    """Suplemento que modifica la póliza nueva de la primera pareja: la cadena tiene tres eslabones."""
    water = new_water + 150
    text = (f"SUPLEMENTO Nº 1 A LA PÓLIZA {policy_number} · Seguros Atalanta\nTomador: {c.full_name}, CIF {c.cif}\n"
            f"Por el presente suplemento se modifica la póliza nº {policy_number}: la franquicia por daños por agua "
            f"pasa a {water} euros por siniestro desde el 1 de marzo de 2026. El resto de condiciones no cambia.")
    item = Item(f"{folder(c, 'Seguros')}/suplemento-1-{policy_number}.pdf", TEXT_PDF, f"Suplemento 1 a {policy_number}",
                c.name, "sembrado", [text], relations=[{"modifica": policy_number}])
    today = "No es una versión: la primera carga no lo propone; el vínculo «modifica» sale para que lo confirme el administrador."
    case = SeededCase("suplemento que modifica", [item.path], f"Desde marzo de 2026 la franquicia de agua es {water} €.", today)
    return item, case, water


def _invoice_text(c, number, total, rectifies=None):
    lines = [f"FACTURA{' RECTIFICATIVA' if rectifies else ''} Nº {number} · Fontanería Quelvas · CIF B-00004417",
             f"Cliente: {c.full_name}, CIF {c.cif}", "Fecha: 12 de mayo de 2025" if not rectifies else "Fecha: 2 de junio de 2025"]
    if rectifies:
        lines.append(f"Rectifica la factura nº {rectifies} por error en las horas de mano de obra.")
    lines += ["Concepto: reparación de la bajante del patio y sustitución de tramo.", f"Total: {W.eur(total)}."]
    return "\n".join(lines)


def rectified_invoices(communities):
    items, cases, questions = [], [], []
    for index, c in enumerate(communities):
        number, fix = f"FAC-2025-{9302 + index}", f"FR-2025-{9011 + index}"
        total, corrected = 612.40 + 10 * index, 587.15 + 10 * index
        invoice = Item(f"{folder(c, 'Facturas')}/factura-{number}.pdf", TEXT_PDF, f"Factura {number}", c.name,
                       "sembrado", [_invoice_text(c, number, total)])
        fmt, path = (TEXT_PDF, f"{folder(c, 'Facturas')}/factura-{fix}.pdf") if not index else (
            SCANNED_IMAGE, f"Escaneos sin clasificar/IMG_{4410 + index}.jpg")
        rectification = Item(path, fmt, f"Factura rectificativa {fix}", c.name, "sembrado",
                             [_invoice_text(c, fix, corrected, number)], community_in_text=True,
                             relations=[{"rectifica": invoice.path}])
        today = "Vínculo «rectifica» por el número citado (encargo 30), para que lo confirme el administrador." + (
            " La rectificativa es una foto: primero la lee el OCR." if index else "")
        items += [invoice, rectification]
        cases.append(SeededCase("factura rectificada", [invoice.path, rectification.path],
                                f"Vale la rectificativa: {W.eur(corrected)} (la original decía {W.eur(total)}).", today))
        questions.append(Question("Marta", f"¿Cuánto se pagó al final por la factura {number} de Fontanería Quelvas?",
                                  f"{W.eur(corrected)}, por la rectificativa {fix}; la original decía {W.eur(total)}.",
                                  [(rectification.path, 1), (invoice.path, 1)], "factura rectificada", today, "sembrado"))
    return items, cases, questions


CONTRADICTION_TODAY = "Ninguno sustituye al otro: Odín no debe elegir; la IA debe enseñar los dos con su fecha."


def _garden_contradiction(c):
    contract = Item(f"{folder(c, 'Contratos')}/contrato-jardineria-2024.pdf", TEXT_PDF, "Contrato de jardinería", c.name,
                    "sembrado", [f"CONTRATO DE MANTENIMIENTO DE JARDINES · Jardines Murtal\n{c.full_name}\nFecha: 15 de "
                                 "enero de 2024.\nFrecuencia: dos visitas por semana (martes y viernes).\nPrecio: 380,00 € "
                                 "al mes más IVA."])
    minutes = Item(f"{folder(c, 'Actas')}/acta-junta-2025-informe-presidente.pdf", TEXT_PDF,
                   "Acta con informe del presidente", c.name, "sembrado",
                   [f"ACTA DE LA JUNTA GENERAL ORDINARIA\n{c.full_name.upper()}\nFecha: 20 de marzo de 2025.\n"
                    "Informe del presidente: la empresa de jardinería acude tres días por semana y el jardín está bien."])
    case = SeededCase("contradicción", [contract.path, minutes.path], "El contrato dice 2 visitas y el acta 3; ninguno "
                      "manda sobre el otro.", CONTRADICTION_TODAY)
    question = Question("Marta", f"¿Cuántas veces por semana viene el jardinero a {c.name}?",
                        "No cuadran: el contrato (enero de 2024) dice dos visitas por semana y el acta (marzo de 2025) "
                        "tres días. Hay que enseñar las dos.", [(contract.path, 1), (minutes.path, 1)], "contradicción",
                        CONTRADICTION_TODAY, "sembrado")
    return [contract, minutes], case, question


def _fund_contradiction(c):
    certificate = Item(f"{folder(c, 'Contabilidad')}/certificado-fondo-reserva-2025.pdf", TEXT_PDF,
                       "Certificado del fondo de reserva", c.name, "sembrado",
                       [f"CERTIFICADO DEL SECRETARIO\n{c.full_name}\nEl fondo de reserva a 31 de diciembre de 2025 "
                        "asciende a 18.240,00 €.\nEn Puerto Albar, a 10 de enero de 2026."])
    accounts = Item(f"{folder(c, 'Contabilidad')}/cuentas-ejercicio-2025.docx", DOCX, "Cuentas del ejercicio 2025",
                    c.name, "sembrado", [f"CUENTAS DEL EJERCICIO 2025\n{c.full_name}\nIngresos: 96.410,00 €. Gastos: "
                                         "88.120,00 €.\nFondo de reserva al cierre: 17.940,00 €."])
    case = SeededCase("contradicción", [certificate.path, accounts.path], "18.240,00 € frente a 17.940,00 €; no consta "
                      "cuál es el bueno.", CONTRADICTION_TODAY)
    question = Question("Marta", f"¿Cuánto dinero hay en el fondo de reserva de {c.name}?",
                        "No cuadran: 18.240,00 € según el certificado del secretario y 17.940,00 € según las cuentas de "
                        "2025. Hay que enseñar los dos.", [(certificate.path, 1), (accounts.path, 1)], "contradicción",
                        CONTRADICTION_TODAY, "sembrado")
    return [certificate, accounts], case, question


def contradictions(c_garden, c_fund):
    garden, fund = _garden_contradiction(c_garden), _fund_contradiction(c_fund)
    return garden[0] + fund[0], [garden[1], fund[1]], [garden[2], fund[2]]


def exact_copies(candidates, rng, count):
    items = []
    for original in rng.sample(candidates, min(count, len(candidates))):
        name = original.path.rsplit("/", 1)[1]
        where = rng.choice(["Copias de seguridad/2024", "Descargas", "Escritorio antiguo"])
        items.append(Item(f"{where}/{name}", COPY, original.title, original.community, "sembrado",
                          relations=[{"copia-exacta-de": original.path}], odin_pages=original.expected_odin_pages,
                          expected="Mismos bytes: la subida lo da por repetido («Ya estaban» o descartado en el lote)."))
    return items, [SeededCase("copia exacta", [i.path for i in items], "Mismo fichero con otro nombre o carpeta.",
                              items[0].expected if items else "")]


def reprints(candidates, rng, count):
    items = []
    for original in rng.sample(candidates, min(count, len(candidates))):
        pages = list(original.pages)
        pages[-1] += f"\nImpreso el {rng.randint(1, 28)}/0{rng.randint(1, 9)}/2026 desde el programa de gestión."
        items.append(Item(original.path.replace(".pdf", " (reimpresión).pdf"), TEXT_PDF, original.title,
                          original.community, "sembrado", pages, relations=[{"casi-igual-a": original.path}],
                          expected="Mismo contenido más una línea de impresión: no es una versión. Si Odín propone "
                                   "«versión» por la fecha de impresión, hay que rechazarla."))
    return items, [SeededCase("casi igual (reimpresión)", [i.path for i in items], "El mismo documento reimpreso.",
                              items[0].expected if items else "")]


def scans_of_originals(candidates, rng, count):
    items = []
    for n, original in enumerate(rng.sample(candidates, min(count, len(candidates))), 1):
        items.append(Item(f"Escaneos/2025/escaneo-{n:04d}.pdf", SCANNED_PDF, original.title, original.community,
                          "sembrado", list(original.pages), relations=[{"escaneo-de": original.path}],
                          expected="Propuesta «escaneo de un digital» si el OCR lo ha leído y cae en el mismo proyecto."))
    return items, [SeededCase("escaneo de un original digital", [i.path for i in items],
                              "Copia escaneada de un PDF digital que también está.", items[0].expected if items else "")]


def without_community(communities, seed):
    """Correos, facturas y avisos que no nombran su comunidad (la verdad sí la sabe)."""
    items = []
    plan = [("correo", "Correo", EMAIL, 8), ("factura", "Escaneos sin clasificar", SCANNED_IMAGE, 6),
            ("aviso", "Escaneos sin clasificar", SCANNED_IMAGE, 4)]
    rng = random.Random(seed)
    for kind, where, fmt, count in plan:
        for n in range(count):
            c = rng.choice(communities)
            doc = short_documents.build(kind, c, seed, 900 + n, clue="ninguna")
            ext = {EMAIL: "eml", SCANNED_IMAGE: rng.choice(["jpg", "png"])}[fmt]
            items.append(Item(f"{where}/{doc.name}.{ext}", fmt, doc.title, c.name, "sembrado", doc.pages,
                              community_in_text=False, clue="ninguna", expected="Sin comunidad en el texto ni en la carpeta: «Sin "
                              "ubicar» o propuesta del modelo con confianza baja."))
    return items, [SeededCase("no dice de qué comunidad es", [i.path for i in items], "La comunidad se sabe por quién "
                              "lo envía o por el contexto, no por el texto.", items[0].expected)]


def company_wide(communities):
    rows = [f"{c.name} · revisión de extintores y BIE · {W.short_date(W.random_day(W.seeded('ext', c.key), 2025))} · "
            f"{W.seeded('n', c.key).randint(4, 22)} extintores · resultado: conforme" for c in communities]
    pages = ["RELACIÓN DE REVISIONES DE PROTECCIÓN CONTRA INCENDIOS 2025 · Extintores Salcedra\n"
             + "\n".join(rows[i:i + 40]) for i in range(0, len(rows), 40)]
    circular = Item("General/circular-horario-oficina-2026.pdf", TEXT_PDF, "Circular de horario", None, "sembrado",
                    [f"CIRCULAR A TODAS LAS COMUNIDADES\n{W.COMPANY}\nDesde el 1 de febrero de 2026 la oficina abre de "
                     "lunes a jueves de 9:00 a 14:00 y de 16:00 a 18:30, y los viernes de 9:00 a 14:00."],
                    expected="De toda la empresa: no es de ninguna comunidad.")
    report = Item("General/revisiones-extintores-2025.pdf", TEXT_PDF, "Revisiones de extintores 2025", None, "sembrado",
                  pages, expected="Nombra muchas comunidades: varios candidatos y confianza baja; es de toda la empresa.")
    return [circular, report], [SeededCase("de toda la empresa", [circular.path, report.path],
                                           "No son de ninguna comunidad.", report.expected)]


def mixed_with_scanned_fact(c, rng):
    supplier = W.supplier(rng, "electricidad")
    pages = [(f"CONTRATO DE MANTENIMIENTO ELÉCTRICO · {supplier}\n{c.full_name}\nObjeto: revisión trimestral del "
              f"cuadro general y del alumbrado.\nDuración: dos años desde el 1 de enero de 2025.", False),
             ("CONDICIONES GENERALES\nEl mantenedor atenderá los avisos en 48 horas.\nPrecio: 145,00 € al trimestre.", False),
             ("FIRMAS\nPor la comunidad, el presidente. Por la empresa, el gerente.", False),
             (f"ANEXO DE PRECIOS (firmado y escaneado)\nLa hora de trabajo fuera de contrato se factura a 57,37 € más IVA.\n"
              f"{c.full_name}", True)]
    item = Item(f"{folder(c, 'Contratos')}/contrato-mantenimiento-electrico-2025.pdf", MIXED_PDF,
                "Contrato de mantenimiento eléctrico", c.name, "sembrado", pages,
                expected="PDF mixto: la página 4 es una imagen y hoy no pasa por el OCR (D-046).")
    question = Question("Marta", f"¿A cuánto se factura la hora fuera de contrato del mantenimiento eléctrico de {c.name}?",
                        "57,37 € más IVA, según el anexo de la página 4, que está escaneado. Hoy Odín no lee esa página: "
                        "lo correcto es que diga que no consta (o que el anexo no se puede leer).", [(item.path, 4)],
                        "dato en una página escaneada de un PDF mixto", item.expected, "sembrado")
    return item, question


def unreadable():
    items = [Item("Presentaciones/junta-2025.pptx", UNSUPPORTED, "Presentación de la junta", None, "sembrado"),
             Item("Presentaciones/obras-fachada.pptx", UNSUPPORTED, "Presentación de obras", None, "sembrado"),
             Item("Presentaciones/presupuesto-2026.pptx", UNSUPPORTED, "Presentación del presupuesto", None, "sembrado"),
             Item("Documentos antiguos/estatutos-1998.odt", UNSUPPORTED, "Estatutos en OpenDocument", None, "sembrado"),
             Item("Documentos antiguos/reglamento-interno.odt", UNSUPPORTED, "Reglamento en OpenDocument", None, "sembrado"),
             Item("Documentos antiguos/carta-2001.doc", UNSUPPORTED, "Carta en Word antiguo", None, "sembrado"),
             Item("Documentos antiguos/acta-2003.doc", UNSUPPORTED, "Acta en Word antiguo", None, "sembrado"),
             Item("Descargas/documento-vacio.pdf", EMPTY, "Fichero vacío", None, "sembrado"),
             Item("Obras/planos-y-fotos-obra-fachada.pdf", OVERSIZED, "Planos de obra (más de 50 MB)", None, "sembrado")]
    for item in items:
        item.expected = {UNSUPPORTED: "Formato que Odín no lee: se salta al subir y sale en la lista de saltados.",
                         EMPTY: "Vacío: la primera carga lo salta antes de subir.",
                         OVERSIZED: "Pasa de 50 MB: la primera carga lo salta antes de subir."}[item.fmt]
    return items, [SeededCase("no se puede subir", [i.path for i in items], "Formato no admitido, vacío o demasiado "
                              "grande.", "Se saltan y salen en el resumen de la orden.")]
