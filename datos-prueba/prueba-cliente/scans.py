"""Escaneos y fotos ficticios con Pillow: páginas de texto rasterizadas con giro, ruido y algo de desenfoque, en JPEG
gris sin capa de texto (las lee el OCR), y fotos sin texto. Deterministas por la semilla del `random.Random` que se pasa.
`escaneos.py` de la instalación usa ImageMagick y da unos 5 MB por página: no sirve para cientos de páginas."""
import io
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

import formats

A4_INCHES = (8.27, 11.69)
FONT_FILES = ("/System/Library/Fonts/Supplemental/Times New Roman.ttf",
              "/System/Library/Fonts/Supplemental/Georgia.ttf")
PAPER, INK = 248, 28


def _font(pixels, rng):
    for path in rng.sample(FONT_FILES, len(FONT_FILES)):
        if Path(path).exists():
            return ImageFont.truetype(path, pixels)
    return ImageFont.load_default(pixels)


def _draw_lines(img, lines, dpi, rng):
    margin = int(dpi * 0.6)
    usable = img.height - 2 * margin
    size = min(int(dpi * 0.15), int(usable / (len(lines) * 1.22)))
    font, draw, y = _font(size, rng), ImageDraw.Draw(img), margin
    for line in lines:
        draw.text((margin + rng.randint(-4, 4), y), line, font=font, fill=INK)
        y += int(size * 1.22)


def _noise(size, rng, mode="L"):
    """Ruido de la semilla (Image.effect_noise usa un generador global y no sería determinista)."""
    bands = len(mode)
    return Image.frombytes(mode, size, rng.randbytes(size[0] * size[1] * bands))


def _degrade(img, rng):
    img = img.rotate(rng.uniform(-1.3, 1.3), resample=Image.BICUBIC, fillcolor=PAPER)
    return Image.blend(img, _noise(img.size, rng), rng.uniform(0.04, 0.07)).filter(ImageFilter.GaussianBlur(rng.uniform(0.4, 0.8)))


def scan_image(text, rng, dpi=200):
    """La página como imagen escaneada (modo L), con el pie de documento ficticio."""
    size = (int(A4_INCHES[0] * dpi), int(A4_INCHES[1] * dpi))
    img = Image.new("L", size, PAPER)
    _draw_lines(img, formats.wrap(text) + ["", formats.FICTITIOUS_FOOTER], dpi, rng)
    return _degrade(img, rng)


def _jpeg(img, quality=55):
    out = io.BytesIO()
    img.save(out, "JPEG", quality=quality, optimize=True)
    return out.getvalue()


def scanned_page(rng, dpi=200):
    """Función para `formats.write_mixed_pdf`: texto -> (JPEG, ancho, alto)."""
    def render(text):
        img = scan_image(text, rng, dpi)
        return _jpeg(img), img.width, img.height
    return render


def write_scanned_pdf(pages, path, title, rng, dpi=200):
    formats.write_mixed_pdf([(text, True) for text in pages], path, title, scanned_page(rng, dpi))


def write_scanned_image(text, path, rng, dpi=200):
    """Una página escaneada o fotografiada, en PNG o JPEG según la extensión de `path`."""
    img = scan_image(text, rng, dpi)
    if Path(path).suffix.lower() == ".png":
        img.save(path, "PNG", optimize=True)
    else:
        Path(path).write_bytes(_jpeg(img, 70))


def write_photo(path, rng):
    """Foto sin texto (una pared, una tubería, un garaje): manchas y formas sobre un fondo, 1200 x 900."""
    img = Image.new("RGB", (1200, 900), tuple(rng.randint(90, 200) for _ in range(3)))
    draw = ImageDraw.Draw(img)
    for _ in range(rng.randint(6, 14)):
        box = sorted(rng.sample(range(0, 1200), 2)) + sorted(rng.sample(range(0, 900), 2))
        color = tuple(rng.randint(20, 230) for _ in range(3))
        shape = draw.ellipse if rng.random() < 0.5 else draw.rectangle
        shape((box[0], box[2], box[1], box[3]), fill=color)
    img = Image.blend(img, _noise(img.size, rng, "RGB"), 0.12)
    img.filter(ImageFilter.GaussianBlur(2)).save(path, "JPEG", quality=72)


def oversized_scan(path, rng, pages=8):
    """Planos y fotos de obra en color a 300 ppp: un PDF que pasa de 50 MB (Odín lo salta por tamaño)."""
    def render(_text):
        img = _noise((2480, 3508), rng)
        return _jpeg(img, 95), img.width, img.height
    formats.write_mixed_pdf([(f"Plano {n}", True) for n in range(1, pages + 1)], path,
                            "Planos y fotografías de obra", render)

