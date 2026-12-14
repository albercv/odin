#!/usr/bin/env python3
"""Prueba Odín en este equipo con datos ficticios, en una pila propia (odin-try) que nunca toca una instalación.

  make try       crea data/pilas/odin-try/try.env con claves al azar (solo la primera vez), arranca la pila
                 y carga los datos ficticios (solo si aún no están).
  make try-down  para la pila y borra sus datos.
"""
import os
import secrets
import shutil
import subprocess
import sys
from pathlib import Path

from datos_prueba import copia_principal, datos_de

ROOT = Path(__file__).resolve().parents[2]
PROJECT = "odin-try"
SECRETS = ("ODIN_DB_OWNER_PASSWORD", "ODIN_DB_APP_PASSWORD", "ODIN_SETUP_TOKEN")
PORTS = {"ODIN_API_PORT": "18180", "ODIN_PANEL_PORT": "18188", "ODIN_MCP_PORT": "18190"}  # nunca 8080, 8088 ni 8090
PANEL = f"http://127.0.0.1:{PORTS['ODIN_PANEL_PORT']}"


def try_env(example):
    """El .env de la pila de prueba: el de ejemplo con claves al azar y los puertos de la pila de prueba."""
    values = {**{key: secrets.token_hex(24) for key in SECRETS}, **PORTS,
              "ODIN_PANEL_ORIGIN": PANEL, "ODIN_PUBLIC_URL": PANEL}
    lines = []
    for line in example.splitlines():
        key = line.split("=", 1)[0]
        lines.append(f"{key}={values[key]}" if not line.startswith("#") and key in values else line)
    return "\n".join(lines) + "\n"


def compose(env_file, *args):
    command = ["docker", "compose", "-p", PROJECT, "-f", str(ROOT / "deploy/compose.yaml"), "--env-file", str(env_file)]
    subprocess.run([*command, *args], check=True)


def up(data, env_file):
    if not env_file.exists():
        data.mkdir(parents=True, exist_ok=True)
        env_file.write_text(try_env((ROOT / "deploy/.env.example").read_text(encoding="utf-8")), encoding="utf-8")
        env_file.chmod(0o600)
    compose(env_file, "up", "-d", "--build", "--wait")
    credentials = data / "datos-prueba" / "credenciales.local.md"
    if not credentials.exists():
        loader = ROOT / "deploy/instalacion/datos_prueba.py"
        subprocess.run([str(ROOT / "deploy/instalacion/cerrojo.sh"), sys.executable, str(loader)], check=True,
                       env=os.environ | {"INSTALACION_PROYECTO": PROJECT, "INSTALACION_ENV": str(env_file)})
    print(f"\nOdín está en marcha con datos ficticios: {PANEL}\n"
          f"Usuarios y claves de prueba: {credentials}\n"
          "Para pararlo y borrar sus datos: make try-down")


def down(data, env_file):
    if env_file.exists():
        compose(env_file, "down", "-v", "--remove-orphans")
    shutil.rmtree(data, ignore_errors=True)
    print("Pila de prueba parada y borrada.")


def main():
    data = datos_de(copia_principal(), PROJECT)
    (down if sys.argv[1:] == ["down"] else up)(data, data / "try.env")


if __name__ == "__main__":
    main()
