"""Lo que ya existía y se reutiliza: el archivo ficticio (datos-prueba/archivo-ficticio, en git) y el caso Mirador
(fuera de git, en la carpeta que se indique). Del archivo ficticio salen las comunidades, sus documentos y una parte
de su batería de preguntas; de Mirador, sus ficheros tal cual y sus preguntas para probar a mano."""
import json
import re
from dataclasses import dataclass
from pathlib import Path

import world as W

PAGE_MARK = re.compile(r"^=== Página (\d+) ===\s*$", re.M)
FOLD = (("Gestión Albar", W.COMPANY), ("GESTIÓN ALBAR", W.COMPANY.upper()))  # una sola empresa cliente


@dataclass
class BaseDocument:
    path: str
    project: str
    title: str
    pages: list
    attachment: bool = False


def pages_of(text):
    parts = PAGE_MARK.split(text)
    if len(parts) < 3:
        return [text.strip()]
    return [parts[i + 1].strip() for i in range(1, len(parts) - 1, 2)]


def _fold(text):
    for old, new in FOLD:
        text = text.replace(old, new)
    return text


def load_archive(folder):
    """(proyectos {clave: nombre}, documentos, batería) del archivo ficticio generado en `folder`."""
    manifest = json.loads((folder / "manifiesto.json").read_text(encoding="utf-8"))
    projects = {p["clave"]: p["nombre"] for p in manifest["proyectos"]}
    documents = [BaseDocument(d["ruta"], d["proyecto"], d["titulo"],
                              pages_of(_fold((folder / "corpus" / d["ruta"]).read_text(encoding="utf-8"))))
                 for d in manifest["documentos"]]
    for case in json.loads((folder / "expedientes.json").read_text(encoding="utf-8")):
        for path in case["documentos"]:
            source = folder / "expedientes" / path
            pages = pages_of(_fold(source.read_text(encoding="utf-8"))) if path.endswith(".txt") else []
            documents.append(BaseDocument(path, case["proyecto"], Path(path).stem, pages, attachment=True))
    battery = json.loads((folder / "bateria.json").read_text(encoding="utf-8"))
    return projects, documents, battery


def minutes_text(documents, project):
    """El texto de un acta del proyecto, para sacar sus viviendas y propietarios."""
    for document in documents:
        if document.project == project and "/acta-" in document.path:
            return "\n".join(document.pages)
    return ""


@dataclass
class MiradorFile:
    source: Path
    name: str
    title: str
    attachment: bool


def load_mirador(folder):
    """Ficheros y preguntas del caso Mirador, o ([], []) si la carpeta no existe."""
    data = folder / "datos"
    if not (data / "manifiesto.json").exists():
        return [], []
    manifest = json.loads((data / "manifiesto.json").read_text(encoding="utf-8"))
    files = [MiradorFile(data / "corpus" / d["ruta"], Path(d["ruta"]).name, d["titulo"], False)
             for d in manifest["documentos"]]
    for case in json.loads((data / "expedientes.json").read_text(encoding="utf-8")):
        files += [MiradorFile(data / "expedientes" / p, Path(p).name, Path(p).stem, True) for p in case["documentos"]]
    return files, mirador_questions((folder / "entrega" / "preguntas.md").read_text(encoding="utf-8"))


SOURCE = re.compile(r"`([^`]+)`(?:, pág\. (\d+))?")


def _field(block, label):
    match = re.search(rf"\*\*{label}:\*\* (.+)", block)
    return match.group(1).strip() if match else ""


def mirador_questions(markdown):
    """Las preguntas de `entrega/preguntas.md` de Mirador: (pregunta, quién, trampa, respuesta, [(fichero, página)])."""
    questions = []
    for block in re.split(r"^## ", markdown, flags=re.M)[1:]:
        title = block.splitlines()[0]
        if not re.match(r"\d+\. ", title):
            continue
        who = _field(block, "Quién pregunta").split(".")[0]
        trap = re.search(r"\*\*Trampa:\*\* ([^\n]+)", block)
        sources = [(name, int(page) if page else 1) for name, page in SOURCE.findall(_field(block, "Fuentes"))]
        questions.append((title.split(". ", 1)[1], who, trap.group(1).rstrip(".") if trap else "",
                          _field(block, "Respuesta esperada"), sources))
    return questions
