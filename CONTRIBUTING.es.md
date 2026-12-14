# Cómo contribuir

[English](CONTRIBUTING.md) · **Español**

Odín es software propietario: el repositorio es público para leerlo, pero la [licencia](LICENSE) no da derecho a usarlo, modificarlo ni distribuirlo. Eso marca cómo puedes ayudar.

## Bienvenido

- **Fallos e ideas**, con las [plantillas de incidencias](https://github.com/albercv/odin/issues/new/choose), en español o en inglés.
- **Fallos de seguridad**, en privado, como explica [SECURITY.md](SECURITY.md). Nunca en una incidencia pública.

## Un buen informe de fallo

- Reprodúcelo con datos ficticios, mejor sobre la pila de `make try` (mira el [README](README.es.md#pruébalo)).
- Indica el commit (`git rev-parse --short HEAD`), tu sistema operativo y `docker --version`.
- Añade las líneas del registro que importen, por ejemplo `docker compose -p odin-try logs --tail 50 api`.
- No adjuntes nunca documentos reales, datos personales, `deploy/.env` ni claves (`odin_...`).

## Código

No se aceptan pull requests de fuera sin un acuerdo previo y por escrito con el titular. Si quieres proponer un cambio en el código, abre antes una incidencia y descríbelo. El contacto para acuerdos está al final de [`LICENSE`](LICENSE).

Quien colabore por invitación del propietario sigue el flujo de ramas y validación de la [guía de operación](docs/operacion.md) («Repositorio» y «Validación y puerta de la instalación»), y pasa `make check` antes de abrir un pull request.
