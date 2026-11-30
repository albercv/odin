"""Variante desordenada del archivo: los mismos documentos, pero como los tendría un despacho sin ordenar. Unos se
quedan en la carpeta de su comunidad, otros caen en la de otra comunidad y otros en carpetas genéricas (escaneos,
descargas, el escritorio de alguien), muchos con nombres que no dicen qué son. Odín tiene que encontrarles el sitio
por el texto: la clasificación mira la carpeta y el texto, no el nombre del fichero."""
import random
from dataclasses import dataclass

from model import COPY, SKIPPED

PLACEMENTS = (("bien", 50), ("fuera de sitio", 12), ("sin sitio", 38))
GENERIC_FOLDERS = ["Escaneos/2023", "Escaneos/2024", "Escaneos/2025", "Descargas", "Escritorio", "Correo/Adjuntos",
                   "Documentos de Marta", "Documentos de Raúl", "Pendiente de archivar", "Varios", "Nueva carpeta",
                   "Nueva carpeta (2)", "Copia USB 2022", "Archivo antiguo/Caja 3", "Archivo antiguo/Caja 7"]
GENERIC_NAMES = {"pdf": ["Scan_2024{n:04d}.pdf", "doc{n:04d}.pdf", "Documento ({k}).pdf", "escaneo{n:03d}.pdf",
                         "adjunto ({k}).pdf"],
                 "docx": ["Documento{n}.docx", "Doc{k}.docx", "copia de documento ({k}).docx"],
                 "xlsx": ["Libro{k}.xlsx", "Hoja de cálculo ({k}).xlsx"],
                 "jpg": ["IMG_{n:04d}.jpg", "WhatsApp Image {n:04d}.jpg"], "png": ["Captura {n:04d}.png"],
                 "eml": ["Mensaje ({k}).eml", "RE asunto ({k}).eml"], "txt": ["nota {k}.txt", "texto ({k}).txt"]}
FILLER_CLUES = (("cabecera", 60), ("direccion", 12), ("cif", 10), ("propietario", 8), ("ninguna", 10))


@dataclass
class Scatter:
    folders: dict  # nombre de comunidad -> carpeta
    rng: random.Random

    def placement(self):
        names, weights = zip(*PLACEMENTS)
        return self.rng.choices(names, weights)[0]

    def folder_for(self, item, placement):
        if placement == "bien":
            return item.path.rsplit("/", 1)[0]
        if placement == "fuera de sitio":
            others = [f for name, f in self.folders.items() if name != item.community]
            sub = item.path.split("/")[2] if item.path.count("/") >= 3 else "Varios"
            return f"{self.rng.choice(others)}/{sub}"
        return self.rng.choice(GENERIC_FOLDERS)

    def name_for(self, item, placement, number):
        current = item.path.rsplit("/", 1)[1]
        ext = current.rsplit(".", 1)[-1].lower()
        chance = 0.7 if placement == "sin sitio" else 0.2
        if ext not in GENERIC_NAMES or self.rng.random() >= chance:
            return current, False
        return self.rng.choice(GENERIC_NAMES[ext]).format(n=number, k=self.rng.randint(1, 40)), True


def filler_clue(rng):
    names, weights = zip(*FILLER_CLUES)
    return rng.choices(names, weights)[0]


def movable(item):
    """Se mueven los documentos de una comunidad; no lo que se salta ni las copias exactas, que ya están sueltas."""
    return item.community and item.fmt not in SKIPPED and not (item.fmt == COPY and not item.source)


def _unique(path, taken):
    stem, _, ext = path.rpartition(".")
    candidate, count = path, 1
    while candidate.lower() in taken:
        count += 1
        candidate = f"{stem} ({count}).{ext}"
    taken.add(candidate.lower())
    return candidate


def scatter(items, community_folders, seed):
    """Desordena las rutas de `items` (in situ) y devuelve {ruta vieja: ruta nueva} de las que cambian."""
    scatter_ = Scatter(community_folders, random.Random(seed + 7))
    taken = {i.path.lower() for i in items if not movable(i)}
    moved = {}
    for number, item in enumerate(items, 1):
        if not movable(item):
            continue
        placement = scatter_.placement()
        name, generic = scatter_.name_for(item, placement, number)
        new_path = _unique(f"{scatter_.folder_for(item, placement)}/{name}", taken)
        item.placement, item.generic_name = placement, generic
        if new_path != item.path:
            moved[item.path], item.path = new_path, new_path
    return moved


def remap(archive, moved):
    """Pone las rutas nuevas en las relaciones, los casos sembrados y las fuentes de las preguntas."""
    for item in archive.items:
        item.relations = [{k: moved.get(v, v) if isinstance(v, str) else v for k, v in r.items()} for r in item.relations]
    for case in archive.cases:
        case.files = [moved.get(f, f) for f in case.files]
    for question in archive.questions:
        question.sources = [(moved.get(path, path), page) for path, page in question.sources]


TEXT_CLUES = {"cabecera", "direccion"}  # las que las reglas de Odín reconocen si la comunidad está en la lista


def _folder_names_a_community(path):
    parts = path.split("/")
    return len(parts) > 2 and parts[0] == "Comunidades" and not parts[1].startswith("C-")


def expected_proposal(item):
    """Qué debería proponer la primera carga para el proyecto, según las reglas (ProjectRules.match) y con la lista de
    comunidades completa. Los escaneos, después del OCR. La carpeta sola da confianza baja (D-129, encargo 32)."""
    if not movable(item):
        return ""
    if item.clue == "sin comprobar":
        return "sin comprobar (Mirador se copia tal cual)"
    textual, named = item.clue in TEXT_CLUES, _folder_names_a_community(item.path)
    if textual:
        if item.placement == "fuera de sitio" and named:
            return "baja: el texto y la carpeta no coinciden (dos candidatos)"
        return "alta, por el texto" + (" y la carpeta" if item.placement == "bien" and named else "")
    if named:
        return "baja, solo por la carpeta" + (" (equivocada)" if item.placement == "fuera de sitio" else "")
    return "sin pista: el modelo local o «Sin ubicar»"
