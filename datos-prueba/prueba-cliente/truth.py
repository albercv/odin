"""La verdad del archivo generado, fuera de la carpeta que se sube: verdad.json (todo), verdad.md (resumen y casos
sembrados), preguntas.md (para probar a mano) y comunidades.txt (la lista real de comunidades)."""
import json
from collections import Counter
from pathlib import Path

import disorder
from model import COPY, SKIPPED

CHUNK = 6000  # ODIN_TAGGER_CHUNK_CHARS por defecto


def _document(item):
    return {"ruta": item.path, "formato": item.real_format, "origen": item.origin, "tamano": item.size_class,
            "comunidad": item.community, "comunidad_en_el_texto": item.community_in_text,
            "paginas_fichero": item.file_pages, "paginas_odin": item.expected_odin_pages, "paginas_ocr": item.ocr_pages,
            "paginas_escaneadas_sin_leer": item.unread_scanned_pages, "caracteres": item.text_characters,
            "relaciones": item.relations, "odin_hoy": item.expected, "ubicacion": item.placement,
            "pista_de_comunidad": item.clue, "nombre_generico": item.generic_name,
            "propuesta_de_proyecto_esperada": disorder.expected_proposal(item),
            "agujas": [{"clave": n.key, "pagina_odin": n.page, "frase": n.phrase, "pregunta": n.question,
                        "respuesta": n.answer} for n in item.needles]}


def stats(items):
    uploaded = [i for i in items if i.fmt not in SKIPPED]
    counted = [i for i in uploaded if i.fmt != COPY]
    return {
        "ficheros": len(items), "se_saltan": len(items) - len(uploaded),
        "por_formato": dict(Counter(i.real_format for i in items).most_common()),
        "por_tamano": dict(Counter(i.size_class for i in items)),
        "por_origen": dict(Counter(i.origin for i in items)),
        "paginas_fichero": sum(i.file_pages for i in uploaded),
        "paginas_odin": sum(i.expected_odin_pages for i in uploaded),
        "paginas_ocr": sum(i.ocr_pages for i in uploaded),
        "paginas_escaneadas_sin_leer": sum(i.unread_scanned_pages for i in uploaded),
        "caracteres_de_texto": sum(i.text_characters for i in counted),
        "tramos_de_etiquetado": sum(-(-i.text_characters // CHUNK) for i in counted if i.text_characters),
        "copias_sin_contar": len(uploaded) - len(counted),
    }


def _question_lines(number, q):
    sources = "; ".join(f"`{path}`, pág. {page}" for path, page in q.sources) or "ninguna (no debe dar datos)"
    lines = [f"## {number}. {q.text}", "", f"- **Quién pregunta:** {q.who}. **Trampa:** {q.trap or '—'}. "
             f"**Origen:** {q.origin}.", f"- **Respuesta esperada:** {q.answer}", f"- **Fuentes (página en Odín):** {sources}"]
    if q.odin_today:
        lines.append(f"- **Qué debería hacer Odín hoy:** {q.odin_today}")
    return lines + [""]


def questions_markdown(archive):
    head = ["# Preguntas para probar a mano", "",
            "- Todo es ficticio. Pregunta desde tu IA con el conector de la instancia de prueba, entrando como la persona "
            "que se indica.", f"- Javier solo es miembro de {' y '.join(archive.javier)}; Marta, de todas.",
            "- La página es la de Odín: en Word y en texto todo el documento es la página 1; en una hoja de cálculo, cada "
            "página son 100 filas.", ""]
    body = [line for n, q in enumerate(archive.questions, 1) for line in _question_lines(n, q)]
    return "\n".join(head + body) + "\n"


def _thousands(number):
    return f"{number:,}".replace(",", ".")


def _table(counter):
    return ["| Qué | Cuántos |", "|---|---|"] + [f"| {k} | {_thousands(v)} |" for k, v in counter.items()]


def organization_lines(archive):
    """Tabla de la variante desordenada: dónde está cada documento y qué debería proponer Odín."""
    if archive.organization != "desordenada":
        return []
    moved = [i for i in archive.items if disorder.movable(i)]
    by_place = Counter((i.placement, disorder.expected_proposal(i)) for i in moved)
    rows = [f"| {place} | {proposal} | {_thousands(n)} |" for (place, proposal), n in sorted(by_place.items())]
    clues = Counter(i.clue for i in moved)
    return ["## Organización (variante desordenada)", "",
            f"{_thousands(sum(i.generic_name for i in moved))} ficheros con un nombre que no dice qué son. Cómo nombra "
            "el texto su comunidad: " + ", ".join(f"{k} {_thousands(v)}" for k, v in clues.most_common()) + ".", "",
            "| Dónde está | Qué debería proponer Odín hoy (reglas, con la lista completa) | Documentos |",
            "|---|---|---|"] + rows + ["", "Los escaneos solo tienen texto después del OCR.", ""]


def summary_markdown(archive, numbers, size, seed):
    cases = ["| Caso | Ficheros | Verdad | Qué debería hacer Odín hoy |", "|---|---|---|---|"] + [
        f"| {c.kind} | {len(c.files)}: {', '.join(f'`{f}`' for f in c.files[:3])}{' …' if len(c.files) > 3 else ''} | "
        f"{c.truth} | {c.odin_today} |" for c in archive.cases]
    lines = [f"# Verdad del archivo de prueba como cliente ({size}, semilla {seed})", "",
             "Todo es ficticio y está marcado: cada página lleva «Documento ficticio para pruebas de Odín.».", "",
             "## Formatos", ""] + _table(numbers["por_formato"]) + ["", "## Tamaños", ""] + _table(
        numbers["por_tamano"]) + ["", "## Volumen", ""] + _table({k: v for k, v in numbers.items()
                                                                     if isinstance(v, int)}) + [
        "", "Las copias de Mirador no entran en los caracteres ni en los tramos de etiquetado: no se leen al generar.",
        "", *organization_lines(archive), "## Casos sembrados", ""] + cases
    return "\n".join(lines) + "\n"


def write_truth(archive, folder, size, seed):
    folder = Path(folder)
    folder.mkdir(parents=True, exist_ok=True)
    numbers = stats(archive.items)
    data = {"tamano": size, "semilla": seed, "organizacion": archive.organization, "resumen": numbers,
            "javier": archive.javier,
            "comunidades": sorted(c.name for c in archive.communities),
            "documentos": [_document(i) for i in archive.items],
            "casos": [vars(c) for c in archive.cases], "preguntas": [vars(q) for q in archive.questions]}
    (folder / "verdad.json").write_text(json.dumps(data, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    (folder / "verdad.md").write_text(summary_markdown(archive, numbers, size, seed), encoding="utf-8")
    (folder / "preguntas.md").write_text(questions_markdown(archive), encoding="utf-8")
    names = sorted({c.name for c in archive.communities} | {"Residencial Mirador del Puerto"} if archive.plan.mirador
                   else {c.name for c in archive.communities})
    (folder / "comunidades.txt").write_text("\n".join(names) + "\n", encoding="utf-8")
    return numbers
