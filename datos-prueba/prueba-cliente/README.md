# Archivo de la prueba como cliente (encargo 31)

Genera el archivo de una empresa cliente ficticia, Administraciones Ribera, para instalar Odín desde cero y hacer la primera carga como la haría un cliente. Cómo se usa, paso a paso: [`docs/guias/prueba-cliente.md`](../../docs/guias/prueba-cliente.md).

```
python3 datos-prueba/prueba-cliente/generate.py --destino /ruta/nueva [--tamano completa|pequena]
    [--organizacion ordenada|desordenada] [--semilla 31]
```

- **Completa:** unos 3.000 ficheros, el 10 % largos (30 a 99 páginas) y el 5 % muy largos (150 a 500), en unos 3 minutos. **Pequeña:** unos 180, para ensayar.
- **Desordenada:** los mismos documentos, unos en la carpeta de su comunidad, otros en la de otra y otros en carpetas genéricas, muchos con nombres genéricos y algunos sin el nombre de su comunidad en el texto (`disorder.py`).
- Sin IA y sin red, y determinista: la misma semilla da los mismos ficheros. Necesita Pillow para los escaneos; el resto usa solo la biblioteca estándar.
- No sobrescribe: el destino tiene que ser nuevo. La verdad (`verdad/`) se escribe fuera de la carpeta que se sube.
- Mirador está fuera de git. Por defecto se copia de `.worktrees/mirador/experimentos/2026-11-14-caso-mirador`, o de la carpeta que diga `--mirador`. Si no está, sale sin él.

| Módulo | Qué hace |
|---|---|
| `generate.py` | La orden: comprobaciones previas, montaje, escritura y verdad |
| `assemble.py` | Reparto: archivo ficticio en formatos de cliente, Mirador, largos, relleno, fotos y casos sembrados |
| `long_documents.py`, `pagination.py` | Los ocho tipos de documento largo y el reparto en páginas con los datos enterrados |
| `spreadsheets.py`, `short_documents.py` | Extractos bancarios largos y documentos cortos (facturas, correos, hojas de cuotas…) |
| `disorder.py` | La variante desordenada y la propuesta de proyecto que debería salir |
| `seeded_cases.py` | Casos con verdad conocida: versiones, suplemento, rectificativas, contradicciones, copias… |
| `formats.py`, `scans.py`, `write.py` | Escritura de PDF, Word, hoja, texto, escaneos y fotos |
| `sources.py`, `world.py`, `model.py`, `truth.py` | Lo que se reutiliza, el mundo ficticio, el modelo de datos y la hoja de verdad |

Las pruebas (`test_*.py`) entran en `make check-instalacion`. Las de escaneos se saltan si falta Pillow.
