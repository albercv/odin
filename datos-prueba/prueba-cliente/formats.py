"""Escritores de los formatos de un cliente, solo con la biblioteca estándar: PDF con texto, PDF mixto (páginas de texto
y páginas escaneadas), Word (.docx), hoja de cálculo (.xlsx), texto plano y ficheros de formatos que Odín no admite.
Cada página lógica es una página del fichero: si no cabe, se reduce la letra, nunca pasa a la página siguiente."""
import textwrap
import zipfile
import zlib
from pathlib import Path
from xml.sax.saxutils import escape

FICTITIOUS_FOOTER = "Documento ficticio para pruebas de Odín."
PAGE_WIDTH, PAGE_HEIGHT, MARGIN = 595, 842, 50
FONT_SIZE, LEADING_FACTOR = 10.0, 1.25
LINE_CHARS = 88
PRODUCER = "Business Digital Mind - datos ficticios de prueba"


def wrap(text, width=LINE_CHARS):
    """Parte cada línea del texto en líneas de como mucho `width` caracteres, sin romper palabras."""
    lines = []
    for line in text.split("\n"):
        lines.extend(textwrap.wrap(line, width, break_long_words=True, break_on_hyphens=False) or [""])
    return lines


def _pdf_string(text):
    raw = text.encode("cp1252", errors="replace")
    return b"(" + raw.replace(b"\\", b"\\\\").replace(b"(", b"\\(").replace(b")", b"\\)") + b")"


def _text_stream(page_text):
    lines = wrap(page_text) + ["", FICTITIOUS_FOOTER]
    usable = PAGE_HEIGHT - 2 * MARGIN
    size = min(FONT_SIZE, usable / (len(lines) * LEADING_FACTOR))
    leading = size * LEADING_FACTOR
    out = [b"BT", b"/F1 %.2f Tf" % size, b"%.2f TL" % leading, b"%d %.2f Td" % (MARGIN, PAGE_HEIGHT - MARGIN - size)]
    for line in lines:
        out.append(_pdf_string(line) + b" Tj T*")
    out.append(b"ET")
    return b"\n".join(out)


def _image_stream():
    return b"q %d 0 0 %d 0 0 cm /Im1 Do Q" % (PAGE_WIDTH, PAGE_HEIGHT)


class _PdfObjects:
    """Objetos de un PDF numerados en orden; el 1 es el catálogo y el 2 el árbol de páginas."""

    def __init__(self):
        self.bodies = [None, None]

    def add(self, body):
        self.bodies.append(body)
        return len(self.bodies)

    def stream(self, data, extra=b"", compress=True):
        payload = zlib.compress(data) if compress else data
        flate = b" /Filter /FlateDecode" if compress else b""
        return self.add(b"<< /Length %d%s%s >>\nstream\n" % (len(payload), flate, extra) + payload + b"\nendstream")

    def serialize(self, info):
        out, offsets = bytearray(b"%PDF-1.4\n%\xe2\xe3\xcf\xd3\n"), []
        for number, body in enumerate(self.bodies, 1):
            offsets.append(len(out))
            out += b"%d 0 obj\n" % number + body + b"\nendobj\n"
        xref = len(out)
        out += b"xref\n0 %d\n0000000000 65535 f \n" % (len(self.bodies) + 1)
        out += b"".join(b"%010d 00000 n \n" % o for o in offsets)
        out += b"trailer\n<< /Size %d /Root 1 0 R /Info %d 0 R >>\nstartxref\n%d\n%%%%EOF\n" % (
            len(self.bodies) + 1, info, xref)
        return bytes(out)


def _image_object(objects, jpeg):
    data, width, height = jpeg
    extra = b" /Type /XObject /Subtype /Image /Width %d /Height %d /ColorSpace /DeviceGray" \
            b" /BitsPerComponent 8 /Filter /DCTDecode" % (width, height)
    return objects.stream(data, extra, compress=False)


def _page_object(objects, font, content, image=None):
    resources = b"/Font << /F1 %d 0 R >>" % font
    if image:
        resources += b" /XObject << /Im1 %d 0 R >>" % image
    return objects.add(b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 %d %d] /Resources << %s >> /Contents %d 0 R >>"
                       % (PAGE_WIDTH, PAGE_HEIGHT, resources, content))


def write_mixed_pdf(pages, path, title, scanned_page=None):
    """`pages`: lista de (texto, escaneada). Una página escaneada es una imagen JPEG sin capa de texto, que da
    `scanned_page(texto)` como (bytes, ancho, alto) en escala de grises."""
    objects = _PdfObjects()
    font = objects.add(b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>")
    kids = []
    for text, scanned in pages:
        if scanned:
            image = _image_object(objects, scanned_page(text))
            kids.append(_page_object(objects, font, objects.stream(_image_stream()), image))
        else:
            kids.append(_page_object(objects, font, objects.stream(_text_stream(text))))
    objects.bodies[0] = b"<< /Type /Catalog /Pages 2 0 R >>"
    objects.bodies[1] = b"<< /Type /Pages /Kids [%s] /Count %d >>" % (
        b" ".join(b"%d 0 R" % k for k in kids), len(kids))
    info = objects.add(b"<< /Title " + _pdf_string(title) + b" /Subject " + _pdf_string(FICTITIOUS_FOOTER)
                       + b" /Producer " + _pdf_string(PRODUCER) + b" >>")
    Path(path).write_bytes(objects.serialize(info))


def write_text_pdf(pages, path, title):
    write_mixed_pdf([(text, False) for text in pages], path, title)


def write_plain_text(pages, path):
    Path(path).write_text("\n\n".join(pages).rstrip() + "\n\n" + FICTITIOUS_FOOTER + "\n", encoding="utf-8")


DOCX_TYPES = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
              '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
              '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
              '<Default Extension="xml" ContentType="application/xml"/>'
              '<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.'
              'wordprocessingml.document.main+xml"/></Types>')
ROOT_RELS = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
             '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
             '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/'
             'officeDocument" Target="%s"/></Relationships>')
W_NS = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"


ZIP_DATE = (2026, 1, 1, 0, 0, 0)  # fecha fija dentro del zip: el mismo contenido da los mismos bytes


def _zip_write(archive, name, data):
    archive.writestr(zipfile.ZipInfo(name, ZIP_DATE), data, compress_type=zipfile.ZIP_DEFLATED)


def _docx_paragraphs(page_text):
    return "".join(f'<w:p><w:r><w:t xml:space="preserve">{escape(line)}</w:t></w:r></w:p>'
                   for line in page_text.split("\n"))


def write_docx(pages, path, title):
    """Un párrafo por línea y un salto de página entre páginas (Word las ve; Odín lee el documento entero)."""
    page_break = '<w:p><w:r><w:br w:type="page"/></w:r></w:p>'
    body = page_break.join(_docx_paragraphs(p) for p in pages) + _docx_paragraphs("\n" + FICTITIOUS_FOOTER)
    document = (f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:document xmlns:w="{W_NS}">'
                f'<w:body>{body}<w:sectPr/></w:body></w:document>')
    with zipfile.ZipFile(path, "w") as z:
        _zip_write(z, "[Content_Types].xml", DOCX_TYPES)
        _zip_write(z, "_rels/.rels", ROOT_RELS % "word/document.xml")
        _zip_write(z, "word/document.xml", document)
        _zip_write(z, "docProps/core.xml", _core_properties(title))


def _core_properties(title):
    return ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?><cp:coreProperties '
            'xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" '
            f'xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>{escape(title)}</dc:title>'
            f'<dc:description>{escape(FICTITIOUS_FOOTER)}</dc:description></cp:coreProperties>')


XLSX_TYPES = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
              '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
              '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
              '<Default Extension="xml" ContentType="application/xml"/>'
              '<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.'
              'spreadsheetml.sheet.main+xml"/>'
              '<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.'
              'spreadsheetml.styles+xml"/>'
              '<Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-officedocument.'
              'spreadsheetml.sharedStrings+xml"/>%s</Types>')
SHEET_TYPE = ('<Override PartName="/xl/worksheets/sheet%d.xml" ContentType="application/vnd.openxmlformats-'
              'officedocument.spreadsheetml.worksheet+xml"/>')
S_NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
R_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
STYLES = (f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><styleSheet xmlns="{S_NS}">'
          '<fonts count="1"><font><sz val="11"/><name val="Calibri"/></font></fonts>'
          '<fills count="1"><fill><patternFill patternType="none"/></fill></fills>'
          '<borders count="1"><border/></borders><cellStyleXfs count="1"><xf/></cellStyleXfs>'
          '<cellXfs count="1"><xf xfId="0"/></cellXfs></styleSheet>')


class _SharedStrings:
    def __init__(self):
        self.index = {}

    def ref(self, text):
        return self.index.setdefault(text, len(self.index))

    def xml(self):
        items = "".join(f"<si><t xml:space=\"preserve\">{escape(t)}</t></si>" for t in self.index)
        return (f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><sst xmlns="{S_NS}" '
                f'count="{len(self.index)}" uniqueCount="{len(self.index)}">{items}</sst>')


def _column(index):
    name = ""
    index += 1
    while index:
        index, rest = divmod(index - 1, 26)
        name = chr(65 + rest) + name
    return name


def _cell(row, col, value, strings):
    ref = f"{_column(col)}{row}"
    if isinstance(value, (int, float)) and not isinstance(value, bool):
        return f'<c r="{ref}"><v>{value}</v></c>'
    return f'<c r="{ref}" t="s"><v>{strings.ref(str(value))}</v></c>'


def _sheet_xml(rows, strings):
    body = "".join(f'<row r="{r}">' + "".join(_cell(r, c, v, strings) for c, v in enumerate(row)) + "</row>"
                   for r, row in enumerate(rows, 1))
    return f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="{S_NS}"><sheetData>{body}' \
           '</sheetData></worksheet>'


def _workbook_xml(names):
    sheets = "".join(f'<sheet name="{escape(n)}" sheetId="{i}" r:id="rId{i}"/>' for i, n in enumerate(names, 1))
    return f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="{S_NS}" xmlns:r="{R_NS}">' \
           f'<sheets>{sheets}</sheets></workbook>'


def _workbook_rels(count):
    rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships/"
    items = "".join(f'<Relationship Id="rId{i}" Type="{rel}worksheet" Target="worksheets/sheet{i}.xml"/>'
                    for i in range(1, count + 1))
    items += f'<Relationship Id="rId{count + 1}" Type="{rel}styles" Target="styles.xml"/>'
    items += f'<Relationship Id="rId{count + 2}" Type="{rel}sharedStrings" Target="sharedStrings.xml"/>'
    return '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships ' \
           f'xmlns="http://schemas.openxmlformats.org/package/2006/relationships">{items}</Relationships>'


def write_xlsx(sheets, path):
    """`sheets`: lista de (nombre, filas). Se añade al final una hoja «Aviso» que dice que los datos son ficticios."""
    sheets = list(sheets) + [("Aviso", [[FICTITIOUS_FOOTER]])]
    strings = _SharedStrings()
    with zipfile.ZipFile(path, "w") as z:
        _zip_write(z, "[Content_Types].xml", XLSX_TYPES % "".join(SHEET_TYPE % i for i in range(1, len(sheets) + 1)))
        _zip_write(z, "_rels/.rels", ROOT_RELS % "xl/workbook.xml")
        _zip_write(z, "xl/workbook.xml", _workbook_xml([name for name, _ in sheets]))
        _zip_write(z, "xl/_rels/workbook.xml.rels", _workbook_rels(len(sheets)))
        _zip_write(z, "xl/styles.xml", STYLES)
        for i, (_, rows) in enumerate(sheets, 1):
            _zip_write(z, f"xl/worksheets/sheet{i}.xml", _sheet_xml(rows, strings))
        _zip_write(z, "xl/sharedStrings.xml", strings.xml())


OLE2_SIGNATURE = bytes.fromhex("D0CF11E0A1B11AE1")


def write_unsupported(kind, path, title):
    """Ficheros de formatos que Odín no lee (presentación, OpenDocument de texto y Word antiguo), para ver cómo los
    trata la primera carga. El .doc es una cabecera OLE2 sin contenido legible: basta para el detector de formato."""
    if kind == "doc":
        Path(path).write_bytes(OLE2_SIGNATURE + bytes(504) + title.encode("utf-8"))
        return
    first = ("mimetype", "application/vnd.oasis.opendocument.text") if kind == "odt" else None
    part = "content.xml" if kind == "odt" else "ppt/presentation.xml"
    with zipfile.ZipFile(path, "w") as z:
        if first:
            z.writestr(zipfile.ZipInfo(first[0], ZIP_DATE), first[1])
        _zip_write(z, part, f'<?xml version="1.0" encoding="UTF-8"?><doc><title>{escape(title)}</title>'
                         f'<note>{escape(FICTITIOUS_FOOTER)}</note></doc>')
