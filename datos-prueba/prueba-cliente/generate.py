#!/usr/bin/env python3
"""Genera el archivo de una empresa cliente ficticia para probar Odín desde cero (encargo 31), sin IA ni red.

Uso:  python3 datos-prueba/prueba-cliente/generate.py --destino /ruta/nueva [--tamano completa|pequena]
      [--organizacion ordenada|desordenada] [--mirador /ruta/del/caso-mirador] [--semilla 31]

Escribe en el destino la carpeta que se sube («Archivo Administraciones Ribera») y, aparte, «verdad/» con la hoja de
verdad y las preguntas. No sobrescribe nada: el destino no puede existir con contenido."""
import argparse
import importlib.util
import shutil
import subprocess
import sys
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
sys.dont_write_bytecode = True
ARCHIVE = HERE.parent / "archivo-ficticio"
UPLOAD_FOLDER = "Archivo Administraciones Ribera"
NEEDED_BYTES = {"completa": 2 * 1024 ** 3, "pequena": 200 * 1024 ** 2}
MIRADOR_IN_WORKTREE = ".worktrees/mirador/experimentos/2026-11-14-caso-mirador"  # fuera de git (encargo 14)


def default_mirador():
    """Mirador en la worktree `mirador` de la copia principal del repositorio, si existe."""
    common = subprocess.run(["git", "-C", str(HERE), "rev-parse", "--path-format=absolute", "--git-common-dir"],
                            capture_output=True, text=True).stdout.strip()
    return Path(common).parent / MIRADOR_IN_WORKTREE if common else HERE / MIRADOR_IN_WORKTREE


def arguments(argv):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--destino", type=Path, required=True)
    parser.add_argument("--tamano", choices=("completa", "pequena"), default="completa")
    parser.add_argument("--mirador", type=Path, default=None, help="carpeta del caso Mirador (fuera de git)")
    parser.add_argument("--semilla", type=int, default=31)
    parser.add_argument("--organizacion", choices=("ordenada", "desordenada"), default="ordenada",
                        help="desordenada: documentos fuera de sitio, sueltos y con nombres genéricos")
    return parser.parse_args(argv)


def existing_ancestor(path):
    """La carpeta más cercana que ya existe: el destino puede ser una ruta nueva de varios niveles."""
    path = path.expanduser().absolute()
    while not path.exists():
        path = path.parent
    return path


def check(args):
    """Se niega antes de escribir nada si falta algo; devuelve los avisos que no impiden seguir."""
    if args.destino.exists() and any(args.destino.iterdir()):
        raise SystemExit(f"{args.destino} ya existe y tiene contenido: elige una carpeta nueva. No se ha escrito nada.")
    if importlib.util.find_spec("PIL") is None:
        raise SystemExit("Falta Pillow para los escaneos: usa un python que lo tenga (por ejemplo el del .venv del "
                         "repositorio OCR). No se ha escrito nada.")
    free = shutil.disk_usage(existing_ancestor(args.destino)).free
    if free < NEEDED_BYTES[args.tamano]:
        raise SystemExit(f"Hacen falta {NEEDED_BYTES[args.tamano] // 1024 ** 2} MB libres y hay {free // 1024 ** 2}. "
                         "No se ha escrito nada.")
    warnings = []
    if args.tamano == "completa" and not (args.mirador / "datos" / "manifiesto.json").exists():
        warnings.append(f"No encuentro Mirador en {args.mirador}: el archivo saldrá sin él (unos 270 ficheros menos).")
    return warnings


def ensure_archive():
    if not (ARCHIVE / "datos" / "manifiesto.json").exists():
        print("Genero antes el archivo ficticio (make archivo-ficticio)…")
        subprocess.run([sys.executable, str(ARCHIVE / "generar" / "generar.py")], check=True, capture_output=True)
    return ARCHIVE / "datos"


def main(argv=None):
    args = arguments(argv)
    args.mirador = args.mirador or default_mirador()
    for warning in check(args):
        print("Aviso:", warning)
    import assemble
    import truth
    import write
    started = time.time()
    archive = assemble.build_archive(ensure_archive(), args.mirador, args.tamano, args.semilla, args.organizacion)
    print(f"Escribiendo {len(archive.items)} ficheros en {args.destino / UPLOAD_FOLDER}…")
    write.write_all(archive.items, args.destino / UPLOAD_FOLDER, args.semilla)
    numbers = truth.write_truth(archive, args.destino / "verdad", args.tamano, args.semilla)
    print(f"Hecho en {time.time() - started:.0f} s: {numbers['ficheros']} ficheros, {numbers['paginas_fichero']} "
          f"páginas, {numbers['paginas_ocr']} para el OCR. Verdad y preguntas en {args.destino / 'verdad'}.")


if __name__ == "__main__":
    main()
