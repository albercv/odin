"""Lo que se escribe en la carpeta del cliente y lo que se sabe de cada fichero (la verdad)."""
from dataclasses import dataclass, field
from pathlib import Path
from typing import Optional

# Formatos que escribe el montaje. «copia» copia un fichero tal cual (Mirador, copias exactas).
TEXT_PDF, SCANNED_PDF, MIXED_PDF = "pdf", "pdf-escaneado", "pdf-mixto"
DOCX, XLSX, TXT, EMAIL = "docx", "xlsx", "txt", "eml"
SCANNED_IMAGE, PHOTO, UNSUPPORTED, EMPTY, OVERSIZED, COPY = "imagen", "foto", "no-admitido", "vacio", "grande", "copia"
SKIPPED = {UNSUPPORTED, EMPTY, OVERSIZED}


@dataclass
class Item:
    path: str
    fmt: str
    title: str
    community: Optional[str]
    origin: str
    pages: list = field(default_factory=list)  # textos; en un PDF mixto, (texto, escaneada)
    community_in_text: bool = True
    relations: list = field(default_factory=list)
    expected: str = ""
    needles: list = field(default_factory=list)
    source: Optional[Path] = None
    sheets: Optional[list] = None
    odin_pages: Optional[int] = None  # si no se puede deducir de `pages` (copias, hojas)
    source_format: Optional[str] = None  # formato real de una copia (Mirador)
    size_class: str = "corto"  # corto, largo (30-99 páginas) o muy largo (150 o más)
    placement: str = "bien"  # bien, fuera de sitio (carpeta de otra comunidad) o sin sitio (carpeta genérica)
    clue: str = "cabecera"  # cómo nombra el texto su comunidad: cabecera, direccion, cif, propietario o ninguna
    generic_name: bool = False  # nombre de fichero que no dice qué es («Scan_0412.pdf»)

    @property
    def file_pages(self):
        return len(self.pages) if self.pages else (self.odin_pages or 1)

    @property
    def expected_odin_pages(self):
        """Páginas que debería tener en Odín: Word y texto, una; hojas, las suyas; lo que se salta, ninguna."""
        if self.fmt in SKIPPED:
            return 0
        if self.fmt in (DOCX, TXT, EMAIL):
            return 1
        return self.odin_pages or self.file_pages

    @property
    def real_format(self):
        return self.source_format or self.fmt

    @property
    def ocr_pages(self):
        return self.file_pages if self.real_format in (SCANNED_PDF, SCANNED_IMAGE, PHOTO) else 0

    @property
    def unread_scanned_pages(self):
        """Páginas escaneadas de un PDF mixto: hoy Odín no las pasa por el OCR."""
        return sum(1 for _, scanned in self.pages if scanned) if self.fmt == MIXED_PDF else 0

    @property
    def text_characters(self):
        if self.fmt in SKIPPED or self.fmt == PHOTO:
            return 0
        if self.fmt == MIXED_PDF:
            return sum(len(text) for text, scanned in self.pages if not scanned)
        if self.sheets:
            return sum(len(" ".join(map(str, row))) for _, rows in self.sheets for row in rows)
        return sum(len(page) for page in self.pages)


@dataclass
class Question:
    who: str
    text: str
    answer: str
    sources: list  # [(ruta, página de Odín)]
    trap: str = ""
    odin_today: str = ""
    origin: str = ""


@dataclass
class SeededCase:
    kind: str
    files: list
    truth: str
    odin_today: str
