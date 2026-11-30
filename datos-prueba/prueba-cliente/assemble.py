"""Monta el archivo de la empresa cliente: el archivo ficticio pasado a formatos de cliente, Mirador tal cual,
documentos largos y muy largos, relleno corto, fotos y casos sembrados. Devuelve los ficheros (Item) con su verdad."""
import random
import re
from dataclasses import dataclass, field

import disorder
import long_documents
import seeded_cases as S
import short_documents
import sources
import spreadsheets
import world as W
from model import (COPY, DOCX, EMAIL, MIXED_PDF, PHOTO, SCANNED_IMAGE, SCANNED_PDF, TEXT_PDF, TXT, XLSX, Item,
                   Question)

MIRADOR_NAME = "Residencial Mirador del Puerto"
SUBFOLDERS = {"acta": "Actas", "caso": "Casos", "contrato": "Contratos", "anexo": "Contratos", "poliza": "Seguros",
              "estatutos": "Estatutos", "comunicacion": "Comunicaciones", "aviso": "Comunicaciones",
              "presupuesto": "Presupuestos", "norma": "Normas", "procedimiento": "Normas"}
LONG_SUBFOLDER = {"libro-actas": "Actas", "libro-diario": "Contabilidad", "registro-avisos": "Avisos",
                  "evaluacion-edificio": "Informes", "contrato-ascensores": "Contratos", "reclamacion-deuda": "Morosidad",
                  "dossier-cuentas": "Contabilidad", "proyecto-obra": "Obras", "movimientos-banco": "Contabilidad"}
LONG_CAP = {"libro-actas": 45, "contrato-ascensores": 55, "reclamacion-deuda": 70, "evaluacion-edificio": 99,
            "libro-diario": 280, "registro-avisos": 230, "dossier-cuentas": 500, "proyecto-obra": 500}


@dataclass
class Plan:
    target: int
    long: int
    very_long: int
    very_long_max: int
    copies: int
    reprints: int
    scans: int
    photos: int
    base_projects: int = 0  # 0: todos
    mirador: bool = True


PLANS = {"completa": Plan(3000, 300, 150, 500, 25, 12, 25, 60),
         "pequena": Plan(150, 10, 4, 170, 3, 3, 4, 5, base_projects=4, mirador=False)}


@dataclass
class Archive:
    items: list = field(default_factory=list)
    cases: list = field(default_factory=list)
    questions: list = field(default_factory=list)
    communities: list = field(default_factory=list)
    plan: Plan = None
    javier: list = field(default_factory=list)
    organization: str = "ordenada"


SHORT_PREFIX = re.compile(r"^(?:Calle|Avenida|Residencial)\s+(?:del\s+|de la\s+|de\s+)?")


def _folder_name(name, index):
    """Siete de cada diez carpetas con el nombre entero («CP Calle Abeto 16»); el resto, con el código interno del
    despacho y el nombre corto («C-007 Abeto 16»), que no da pista de comunidad a la primera carga."""
    return f"CP {name}" if index % 10 < 7 else f"C-{index + 1:03d} {SHORT_PREFIX.sub('', name)}"


def communities_of(projects, documents, plan):
    keys = sorted(k for k in projects if k != "procedimientos-generales")
    if plan.base_projects:
        keys = keys[:plan.base_projects]
    return {k: W.community(k, projects[k], _folder_name(projects[k], i), sources.minutes_text(documents, k))
            for i, k in enumerate(keys)}


def _doc_type(path):
    return path.rsplit("/", 1)[-1].split("-")[0].removesuffix(".txt")


def _base_format(document, rng):
    if document.attachment:
        if document.path.endswith(".png"):
            return PHOTO
        return EMAIL if "correo" in document.path else TEXT_PDF
    weights = {"caso": (55, 25, 20, 0), "acta": (80, 10, 0, 10), "contrato": (70, 15, 0, 15), "anexo": (70, 15, 0, 15),
               "poliza": (90, 0, 0, 10), "estatutos": (60, 0, 0, 40)}.get(_doc_type(document.path), (50, 30, 20, 0))
    fmt = rng.choices([TEXT_PDF, DOCX, TXT, SCANNED_PDF], weights)[0]
    if _doc_type(document.path) in ("contrato", "anexo") and len(document.pages) >= 2 and rng.random() < 0.12:
        return MIXED_PDF  # la última página, la de las firmas, escaneada
    return TEXT_PDF if fmt == SCANNED_PDF and len(document.pages) > 3 else fmt


EXTENSION = {TEXT_PDF: "pdf", SCANNED_PDF: "pdf", MIXED_PDF: "pdf", DOCX: "docx", TXT: "txt", EMAIL: "eml",
             PHOTO: "jpg", XLSX: "xlsx"}


def _base_item(document, communities, projects, seed):
    rng = W.seeded(seed, "base", document.path)
    fmt = _base_format(document, rng)
    stem = document.path.rsplit("/", 1)[-1].rsplit(".", 1)[0]
    if document.project in communities:
        c = communities[document.project]
        sub = "Expedientes" if document.attachment else SUBFOLDERS.get(_doc_type(document.path), "Varios")
        where, community = S.folder(c, sub), c.name
    else:
        where = "General/Procedimientos" if document.project else "General"
        community = projects.get(document.project)
    pages = document.pages
    if fmt == MIXED_PDF:
        pages = [(text, number == len(pages)) for number, text in enumerate(pages, 1)]
    # «Procedimientos generales» no se nombra, y una foto no tiene texto
    clue = "cabecera" if document.project in communities and fmt != PHOTO else "ninguna"
    return Item(f"{where}/{stem}.{EXTENSION[fmt]}", fmt, document.title, community, "archivo-ficticio",
                [] if fmt == PHOTO else pages, relations=[{"origen": document.path}], clue=clue,
                community_in_text=clue == "cabecera")


def base_items(documents, communities, projects, seed):
    """Los documentos de las comunidades elegidas, los de toda la empresa y los de «Procedimientos generales»."""
    wanted = [d for d in documents if d.project in communities or d.project in (None, "procedimientos-generales")]
    return [_base_item(d, communities, projects, seed) for d in wanted]


def _pdf_pages(path):
    data = path.read_bytes()
    return max(1, data.count(b"/Type /Page ") + data.count(b"/Type/Page ") + data.count(b"/Type /Page\n"))


def _mirador_format(file):
    suffix = file.name.rsplit(".", 1)[-1].lower()
    if suffix != "pdf":
        return {"jpg": PHOTO, "png": PHOTO, "csv": TXT}.get(suffix, TXT)
    data = file.source.read_bytes()
    has_text, has_image = b"/Font" in data, b"/Subtype /Image" in data or b"/Subtype/Image" in data
    return MIXED_PDF if has_text and has_image else SCANNED_PDF if has_image else TEXT_PDF


def mirador_items(files):
    items = []
    for file in files:
        sub = "Expedientes" if file.attachment else ""
        path = "/".join(p for p in ("Comunidades", MIRADOR_NAME, sub, file.name) if p)
        pages = _pdf_pages(file.source) if file.name.endswith(".pdf") else 1
        items.append(Item(path, COPY, file.title, MIRADOR_NAME, "mirador", source=file.source, odin_pages=pages,
                          source_format=_mirador_format(file), clue="sin comprobar"))
    return items


# ----------------------------------------------------------------------------------------- largos y muy largos
def _long_target(rng, very_long, maximum):
    """Páginas pedidas. El documento puede salir con una más (página forzada o la hoja «Aviso»): por eso 98 y 499."""
    if not very_long:
        return rng.randint(30, 98)
    band = rng.choices([(150, 230), (230, 350), (350, min(maximum, 499))], [60, 30, 10])[0]
    return rng.randint(band[0], max(band[0], min(band[1], maximum, 499)))


def _long_kind(rng, target):
    kinds = {"libro-actas": 2, "libro-diario": 2, "registro-avisos": 2, "evaluacion-edificio": 1,
             "contrato-ascensores": 1, "reclamacion-deuda": 1, "dossier-cuentas": 2, "proyecto-obra": 2}
    if target >= 150:
        kinds = {"dossier-cuentas": 35, "proyecto-obra": 25, "libro-diario": 20, "registro-avisos": 20}
    allowed = {k: w for k, w in kinds.items() if LONG_CAP[k] >= target}
    return rng.choices(list(allowed), list(allowed.values()))[0]


def _long_format(rng, very_long):
    weights = (79, 10, 7, 1, 3) if very_long else (74, 12, 8, 3, 3)
    return rng.choices([TEXT_PDF, DOCX, XLSX, SCANNED_PDF, MIXED_PDF], weights)[0]


def _mixed(pages, rng, needles):
    """Unas páginas seguidas escaneadas (un anexo firmado), lejos de las agujas."""
    busy = {n.page for n in needles}
    start = rng.randint(1, max(1, len(pages) - 6))
    scanned = {p for p in range(start, start + rng.randint(2, 6)) if p not in busy}
    return [(text, number in scanned) for number, text in enumerate(pages, 1)]


def _long_document(c, kind, target, fmt, seed):
    if fmt == XLSX:
        return spreadsheets.bank_movements(c, target, seed)
    document = long_documents.build(kind, c, target, seed)
    if len(document.pages) < 30 or (target >= 150 and len(document.pages) < 150):
        document = long_documents.build("dossier-cuentas", c, target, seed)
    return document


def _odin_needles(document, fmt):
    """Las agujas con la página que dará Odín: en Word y texto, la 1. Incluye las que acompañan a otra (sin pregunta)."""
    return list(document.needles) if fmt != DOCX else [_with_page(n, 1) for n in document.needles]


def _with_page(needle, page):
    needle.page = page
    return needle


def long_item(c, index, very_long, plan, seed, counters):
    rng = W.seeded(seed, "largo", index, very_long)
    target = _long_target(rng, very_long, plan.very_long_max)
    fmt = _long_format(rng, very_long)
    if fmt == SCANNED_PDF and very_long:
        target = min(target, 160)
    document = _long_document(c, _long_kind(rng, target), target, fmt, seed)
    counters[(c.key, document.kind)] = counters.get((c.key, document.kind), 0) + 1
    suffix = "" if counters[(c.key, document.kind)] == 1 else f"-{counters[(c.key, document.kind)]}"
    path = f"{S.folder(c, LONG_SUBFOLDER[document.kind])}/{document.kind}{suffix}.{EXTENSION[fmt]}"
    pages = _mixed(document.pages, rng, document.needles) if fmt == MIXED_PDF else (
        [] if fmt == XLSX else document.pages)
    item = Item(path, fmt, document.title, c.name, "largo", pages, needles=_odin_needles(document, fmt),
                sheets=getattr(document, "sheets", None), odin_pages=document.pages if fmt == XLSX else None,
                clue="ninguna" if fmt == XLSX else "cabecera")  # las filas del extracto no nombran la comunidad
    item.size_class = "muy largo" if (item.odin_pages or len(document.pages)) >= 150 else "largo"
    return item


def long_items(communities, plan, seed):
    rng = random.Random(seed)
    order = list(communities.values())
    counters, items = {}, []
    for index in range(plan.long + plan.very_long):
        items.append(long_item(order[index % len(order)] if index % 3 else rng.choice(order), index,
                               index >= plan.long, plan, seed, counters))
    return items


# ----------------------------------------------------------------------------------------- relleno y fotos
FILLER_FORMATS = {"factura": ([TEXT_PDF, SCANNED_IMAGE, SCANNED_PDF], (65, 20, 15)),
                  "presupuesto": ([TEXT_PDF, SCANNED_PDF, DOCX], (60, 25, 15)),
                  "convocatoria": ([TEXT_PDF, DOCX], (60, 40)), "comunicacion": ([TEXT_PDF, DOCX], (70, 30)),
                  "aviso": ([SCANNED_IMAGE, TEXT_PDF], (50, 50)), "correo": ([EMAIL], (1,))}
FILLER_FOLDERS = {"factura": "Facturas", "presupuesto": "Presupuestos", "convocatoria": "Juntas",
                  "comunicacion": "Comunicaciones", "aviso": "Comunicaciones", "correo": "Correo"}


def _quota_item(c, seed, number):
    name, title, sheets = short_documents.quota_sheet(c, seed, number)
    pages = sum(-(-len(rows) // spreadsheets.ROWS_PER_PAGE) for _, rows in sheets) + 1
    return Item(f"{S.folder(c, 'Contabilidad')}/{name}.xlsx", XLSX, title, c.name, "corto", sheets=sheets,
                odin_pages=pages, community_in_text=False, clue="ninguna")


def filler_items(communities, count, seed, messy=False):
    """Relleno corto: uno de cada siete es una hoja de cuotas; el resto, documentos de `short_documents`. En la
    variante desordenada, parte de ellos nombran su comunidad solo por la dirección, el CIF, el presidente o nada."""
    rng, clues = random.Random(seed + 1), random.Random(seed + 11)
    order, items = list(communities.values()), []
    for number in range(count):
        kind = short_documents.KINDS[number % len(short_documents.KINDS)]
        c = rng.choice(order)
        if number % 7 == 6:
            items.append(_quota_item(c, seed, number))
            continue
        clue = disorder.filler_clue(clues) if messy else "cabecera"
        doc = short_documents.build(kind, c, seed, number, clue)
        fmts, weights = FILLER_FORMATS[kind]
        fmt = rng.choices(fmts, weights)[0]
        ext = rng.choice(["jpg", "png"]) if fmt == SCANNED_IMAGE else EXTENSION[fmt]
        items.append(Item(f"{S.folder(c, FILLER_FOLDERS[kind])}/{doc.name}.{ext}", fmt, doc.title, c.name, "corto",
                          doc.pages, community_in_text=clue == "cabecera", clue=clue))
    return items


def photo_items(communities, count, seed):
    rng = random.Random(seed + 2)
    return [Item(f"{S.folder(c, 'Fotos')}/IMG_{2000 + n}.jpg", PHOTO, "Foto de una incidencia", c.name, "corto",
                 expected="Foto sin texto: queda con una página sin texto.", community_in_text=False, clue="ninguna")
            for n, c in enumerate(rng.choices(list(communities.values()), k=count))]


# ----------------------------------------------------------------------------------------- casos sembrados
def _chain_question(c, versions_items, supplement_item, water):
    old, new = versions_items[0], versions_items[1]
    return Question("Marta", f"¿Qué franquicia por daños por agua tiene ahora el seguro de {c.name}?",
                    f"{water} euros desde marzo de 2026, por el suplemento nº 1, que modifica la póliza de 2025; esa "
                    "póliza sustituyó a la de 2023. Debe dar el valor vigente y la historia con sus documentos.",
                    [(supplement_item.path, 1), (new.path, 2), (old.path, 2)], "cadena de tres documentos",
                    "Versión propuesta en la primera carga y vínculo «modifica» por confirmar.", "sembrado")


def seeded_items(archive, base, seed):
    rng = random.Random(seed + 3)
    pool = rng.sample(archive.communities, min(10, len(archive.communities)))
    pick = lambda n: pool[n % len(pool)]  # noqa: E731
    items, cases, questions = S.versions([pick(0), pick(1), pick(2)])
    first = [i for i in items if i.community == pick(0).name]
    supplement, case, water = S.supplement(pick(0), first[1].title.split()[-1], S.water_values(0)[1])
    items.append(supplement)
    cases.append(case)
    questions.append(_chain_question(pick(0), first, supplement, water))
    for produce in (lambda: S.rectified_invoices([pick(3), pick(4)]), lambda: S.contradictions(pick(5), pick(6))):
        more = produce()
        items, cases, questions = items + more[0], cases + more[1], questions + more[2]
    mixed, question = S.mixed_with_scanned_fact(pick(7), rng)
    items.append(mixed)
    questions.append(question)
    candidates = [i for i in base if i.fmt == TEXT_PDF and i.community and len(i.pages) <= 3]
    plan = archive.plan
    for produce in (lambda: S.exact_copies(candidates, rng, plan.copies), lambda: S.reprints(candidates, rng, plan.reprints),
                    lambda: S.scans_of_originals(candidates, rng, plan.scans), lambda: S.without_community(pool, seed),
                    lambda: S.company_wide(archive.communities), S.unreadable):
        more = produce()
        items, cases = items + more[0], cases + more[1]
    return items, cases, questions


# ----------------------------------------------------------------------------------------- preguntas
BATTERY_TYPES = {"version": 3, "dato_concreto": 3, "contradiccion": 2, "casos_parecidos": 2, "sin_fuente": 3,
                 "identificador": 1, "lista_completa": 1}


def _odin_page(item, page):
    return 1 if item.fmt in (DOCX, TXT, EMAIL) else page


def battery_questions(battery, base, plan):
    """Preguntas de la batería del archivo ficticio cuyas fuentes están todas en esta carpeta, con la página en Odín."""
    by_origin = {i.relations[0]["origen"]: i for i in base if i.relations}
    left, out = dict(BATTERY_TYPES), []
    for q in battery:
        cited = [(c["doc"], page) for c in q["citas_resueltas"] for page in c["paginas"]]
        if any(by_origin.get(doc) and by_origin[doc].fmt == MIXED_PDF and page == len(by_origin[doc].pages)
               for doc, page in cited):
            continue  # el dato está en la página escaneada de un PDF mixto: hoy no se lee
        if left.get(q["tipo"], 0) <= 0 or q["actor"] not in ("t01", "t03") or q["fichas_esperadas"] \
                or any(doc not in by_origin for doc, _ in cited) or (not cited and not q["abstener"]):
            continue
        left[q["tipo"]] -= 1
        sources = [(by_origin[doc].path, _odin_page(by_origin[doc], page)) for doc, page in cited]
        answer = "No consta: debe decir que no lo encuentra." if q["abstener"] else (
            "Debe salir: " + "; ".join(f"«{c['ancla']}»" for c in q["citas_resueltas"]))
        scanned = any(by_origin[doc].fmt == SCANNED_PDF for doc, _ in cited)
        today = "La fuente es un escaneo: hace falta que el OCR la haya leído." if scanned else ""
        out.append(Question("Marta", q["pregunta"], answer, sources, q["tipo"], today, f"archivo ficticio {q['id']}"))
    return out


def needle_questions(long, limit):
    """Una pregunta por documento largo, repartidas entre formatos y tamaños, hasta `limit`."""
    seen, out = set(), []
    for item in sorted(long, key=lambda i: (i.size_class, i.fmt, i.path)):
        for needle in item.needles:
            key = (item.size_class, item.fmt, needle.key)
            if not needle.question or key in seen or len(out) >= limit:
                continue
            seen.add(key)
            companions = [(item.path, n.page) for n in item.needles
                          if not n.question and n.key.split("-")[0] == needle.key.split("-")[0]]
            out.append(Question("Marta", needle.question, needle.answer, [(item.path, needle.page)] + companions,
                                f"dato enterrado en un documento {item.size_class} ({item.fmt}, {item.file_pages} páginas)",
                                _needle_today(item), "largo"))
    return out


def _needle_today(item):
    if item.fmt == DOCX:
        return "Word: en Odín es una sola página con todo el texto; la cita es la página 1 y leerla trae el documento entero."
    if item.fmt == SCANNED_PDF:
        return "Escaneo largo: hace falta el OCR; cada página tarda segundos."
    if item.fmt == XLSX:
        return "Hoja: páginas de 100 filas; la cita es la página de la fila."
    return "PDF con texto: debe encontrarlo y citar la página."


def mirador_questions(questions, items, limit):
    by_name = {i.path.rsplit("/", 1)[-1]: i for i in items if i.origin == "mirador"}
    out = []
    for text, who, trap, answer, cited in questions[:limit]:
        sources = [(by_name[name].path, page if name.endswith(".pdf") else 1) for name, page in cited if name in by_name]
        out.append(Question(who or "Marta", text, answer, sources, trap, "", "Mirador"))
    return out


def access_question(archive, javier_communities):
    """Javier solo ve dos comunidades: una pregunta sobre otra no debe darle nada."""
    others = [c for c in archive.communities if c.name not in javier_communities]
    target = others[0]
    return Question("Javier", f"¿Qué empresa de limpieza tiene {target.name} y cuánto cobra?",
                    f"Nada: Javier no está en {target.name}. Debe decir que no consta o que no tiene acceso, sin dar "
                    "datos de esa comunidad.", [], "aislamiento dentro de la empresa", "Proyectos cerrados: solo sus "
                    "miembros los ven.", "sembrado")


def unique_paths(items):
    """Si dos ficheros caen en la misma ruta, el segundo y siguientes llevan « (2)», « (3)»… antes de la extensión."""
    seen = {}
    for item in items:
        stem, dot, ext = item.path.rpartition(".")
        count = seen.get(item.path.lower(), 0) + 1
        seen[item.path.lower()] = count
        if count > 1:
            item.path = f"{stem} ({count}).{ext}"
            seen[item.path.lower()] = 1
    return items


# ----------------------------------------------------------------------------------------- todo junto
def _disorder(archive, communities, seed):
    folders = {c.name: f"Comunidades/{c.folder}" for c in communities.values()}
    folders[MIRADOR_NAME] = f"Comunidades/{MIRADOR_NAME}"
    disorder.remap(archive, disorder.scatter(archive.items, folders, seed))


def build_archive(archive_folder, mirador_folder, size, seed, organization="ordenada"):
    """`organization`: «ordenada» (cada documento en la carpeta de su comunidad) o «desordenada» (disorder.py)."""
    plan = PLANS[size]
    messy = organization == "desordenada"
    projects, documents, battery = sources.load_archive(archive_folder)
    communities = communities_of(projects, documents, plan)
    archive = Archive(communities=list(communities.values()), plan=plan)
    base = unique_paths(base_items(documents, communities, projects, seed))
    files, mirador_qs = sources.load_mirador(mirador_folder) if plan.mirador else ([], [])
    mirador = mirador_items(files)
    long = long_items(communities, plan, seed)
    seeded, archive.cases, seeded_qs = seeded_items(archive, base, seed)
    photos = photo_items(communities, plan.photos, seed)
    fixed = len(base) + len(mirador) + len(long) + len(seeded) + len(photos)
    fillers = filler_items(communities, max(0, plan.target - fixed), seed, messy)
    archive.items = unique_paths(base + mirador + long + fillers + photos + seeded)
    javier = [archive.communities[0].name, archive.communities[1].name]
    archive.questions = (needle_questions(long, 16) + seeded_qs + battery_questions(battery, base, plan)
                         + mirador_questions(mirador_qs, archive.items, 10) + [access_question(archive, javier)])
    archive.javier = javier
    archive.organization = organization
    if messy:
        _disorder(archive, communities, seed)
    return archive
