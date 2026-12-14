# Registro de cambios

[English](CHANGELOG.md) · **Español**

Los cambios importantes, del más reciente al más antiguo.

## Sin versión todavía (en `develop`)

**Conector remoto para Claude con OAuth** ([#51](https://github.com/albercv/odin/pull/51))
- El trabajador añade en Claude `<dirección del panel>/mcp` como conector y pega una vez su clave personal. Sin cabeceras fijas ni claves en la URL.
- La API hace de servidor de autorización OAuth 2.1 (metadatos, registro dinámico, PKCE S256, refresco con rotación). El MCP por HTTP comprueba cada petición y nunca reenvía el token.
- Guía nueva: `docs/guias/conector-claude.md`.

**Primera carga en el panel** ([#49](https://github.com/albercv/odin/pull/49))
- Los proyectos propuestos se aceptan o se rechazan en bloque, con confirmación. Los nombres que ya existen quedan apartados.
- Avance de la lectura de una carga: leídos, fallidos y esperando al lector OCR, con aviso si el lector no responde. Se pone al día solo mientras se suben o se leen los ficheros.

**Probarlo y contribuir**
- `make try` arranca Odín con datos ficticios en una pila propia (`odin-try`, puertos 181xx), y `make try-down` la quita.
- Plantillas de incidencias, política de seguridad y guía para contribuir, en inglés y en español.
- README en inglés y en español con un GIF de demostración; lo operativo pasa a `docs/operacion.md`.

## v0.1.0 — 2026-12-01

Primera versión en `main`.

- **API** en Java 21 con arquitectura hexagonal, sobre PostgreSQL. Cada empresa de un grupo está aislada de las demás.
- **Respuestas con su fuente.** La IA del trabajador recibe fragmentos que citan documento, página y texto literal. Si no hay fuente, la respuesta es que no consta.
- **Servidor MCP** en TypeScript, por stdio (IA de escritorio) y por HTTP local, con una clave personal por persona y empresa.
- **Panel de administración** en React: empresas, personas y sus claves, proyectos (cerrados por defecto), documentos, casos y fichas de conocimiento, y marca de cada instalación.
- **Primera carga** del archivo de una empresa desde una carpeta, con proyectos propuestos para revisar en el panel.
- **Lector OCR opcional** para PDF escaneados e imágenes, mediante un puente a Unlimited-OCR 2. Sin él, los escaneos esperan y todo lo demás funciona.
- **Etiquetado por tema opcional** con un modelo local de Ollama, en una ventana horaria.
- **Casos parecidos:** casos resueltos con su texto literal y sus páginas, sin nombres de autores.
- **Despliegue con Docker Compose**, con los puertos publicados solo en `127.0.0.1`, y validación en GitHub Actions en cada PR y cada push a `develop` y `main`.
