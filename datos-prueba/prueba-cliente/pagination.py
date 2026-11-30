"""Reparte bloques de líneas en páginas y coloca los datos enterrados («agujas») en la página que les toca.
Un bloque no se parte entre dos páginas salvo que sea más largo que una página entera."""
from dataclasses import dataclass, field

import formats

PAGE_BREAK = "\f"  # primer elemento de un bloque que empieza en página nueva (una factura, un capítulo)


@dataclass
class Needle:
    """Un dato que se pregunta, enterrado en mitad de un documento. `phrase` es el literal que debe salir en su página."""
    key: str
    lines: list
    phrase: str
    question: str
    answer: str
    position: float = 0.5
    trap: str = ""
    page: int = 0


@dataclass
class Layout:
    page_lines: int = 52
    line_chars: int = formats.LINE_CHARS


@dataclass
class Paginator:
    running_header: list
    target_pages: int
    needles: list = field(default_factory=list)
    layout: Layout = field(default_factory=Layout)
    pages: list = field(default_factory=list)

    def __post_init__(self):
        self._new_page()

    @property
    def page_count(self):
        return len(self.pages)

    @property
    def full(self):
        return self.page_count > self.target_pages or (
            self.page_count == self.target_pages and self._free() < self.layout.page_lines // 4)

    def _new_page(self):
        # la página va en su línea: tras el nombre de la comunidad, Odín la tomaría como parte del nombre
        header = list(self.running_header) + [f"Página {len(self.pages) + 1}"] if self.running_header else []
        self.pages.append(header + [""] if header else [])

    def _free(self):
        return self.layout.page_lines - len(self.pages[-1])

    def _put(self, lines):
        wrapped = [w for line in lines for w in formats.wrap(line, self.layout.line_chars)]
        if len(wrapped) > self._free() and len(wrapped) <= self.layout.page_lines - len(self.running_header) - 1:
            self._new_page()
        for line in wrapped:
            if self._free() <= 0:
                self._new_page()
            self.pages[-1].append(line)

    def _place(self, needle):
        self._put(needle.lines + [""])
        needle.page = self.page_count

    def add(self, lines):
        for needle in self.needles:
            if not needle.page and self.page_count >= max(1, round(needle.position * self.target_pages)):
                self._place(needle)
        lines = list(lines)
        if lines and lines[0] == PAGE_BREAK:
            lines = lines[1:]
            if len(self.pages[-1]) > len(self.running_header) + 1:
                self._new_page()
        self._put(lines + [""])

    def finish(self):
        for needle in self.needles:
            if not needle.page:
                self._place(needle)
        return ["\n".join(page).rstrip() for page in self.pages]


def fill(paginator, blocks):
    """Añade bloques del generador `blocks` hasta llegar a las páginas pedidas y devuelve las páginas."""
    for block in blocks:
        if paginator.full:
            break
        paginator.add(block)
    return paginator.finish()
