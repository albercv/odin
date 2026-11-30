"""Escribe cada fichero del archivo en la carpeta del cliente, con su formato. Determinista: cada fichero usa un
generador aleatorio de su propia ruta."""
import shutil
from pathlib import Path

import formats
import world as W
from model import (COPY, DOCX, EMAIL, EMPTY, MIXED_PDF, OVERSIZED, PHOTO, SCANNED_IMAGE, SCANNED_PDF, TEXT_PDF, TXT,
                   UNSUPPORTED, XLSX)

LOW_DPI_FROM = 10  # páginas: los escaneos largos van a 150 ppp para no pasar de 50 MB


def _scans():
    import scans  # Pillow solo hace falta para escaneos, fotos y PDF mixtos
    return scans


def _write_scanned(item, target, rng):
    dpi = 150 if len(item.pages) > LOW_DPI_FROM else 200
    if item.fmt == SCANNED_PDF:
        _scans().write_scanned_pdf(item.pages, target, item.title, rng, dpi)
    elif item.fmt == MIXED_PDF:
        formats.write_mixed_pdf(item.pages, target, item.title, _scans().scanned_page(rng, 150))
    elif item.fmt == SCANNED_IMAGE:
        _scans().write_scanned_image(item.pages[0], target, rng)
    elif item.fmt == PHOTO:
        _scans().write_photo(target, rng)
    else:
        _scans().oversized_scan(target, rng)


def write_item(item, root, seed):
    target = Path(root) / item.path
    target.parent.mkdir(parents=True, exist_ok=True)
    rng = W.seeded(seed, "fichero", item.path)
    if item.fmt == TEXT_PDF:
        formats.write_text_pdf(item.pages, target, item.title)
    elif item.fmt == DOCX:
        formats.write_docx(item.pages, target, item.title)
    elif item.fmt == XLSX:
        formats.write_xlsx(item.sheets, target)
    elif item.fmt in (TXT, EMAIL):
        formats.write_plain_text(item.pages, target)
    elif item.fmt == UNSUPPORTED:
        formats.write_unsupported(target.suffix[1:], target, item.title)
    elif item.fmt == EMPTY:
        target.write_bytes(b"")
    elif item.fmt == COPY:
        shutil.copyfile(item.source or Path(root) / item.relations[0]["copia-exacta-de"], target)
    elif item.fmt in (SCANNED_PDF, MIXED_PDF, SCANNED_IMAGE, PHOTO, OVERSIZED):
        _write_scanned(item, target, rng)
    else:
        raise ValueError(f"Formato desconocido: {item.fmt}")


def write_all(items, root, seed, progress=print):
    """Escribe primero los originales y después las copias exactas, que copian ficheros ya escritos."""
    ordered = [i for i in items if not (i.fmt == COPY and not i.source)] + [i for i in items if i.fmt == COPY and not i.source]
    for number, item in enumerate(ordered, 1):
        write_item(item, root, seed)
        if number % 250 == 0:
            progress(f"  {number} de {len(ordered)} ficheros escritos")
    for junk in (".DS_Store", "Comunidades/.DS_Store", "Thumbs.db"):
        (Path(root) / junk).write_bytes(b"\x00\x00\x00\x01Bud1")  # basura del sistema: la primera carga la ignora
