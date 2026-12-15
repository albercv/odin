<p align="center"><a href="README.md">English</a> · <b>Español</b></p>

# Odín

**Los documentos y lo que sabe una empresa, al alcance de la IA que ya usa su gente, siempre con la fuente: documento, página y texto literal. Sin fuente, no hay respuesta.**

<p>
<a href="https://github.com/albercv/odin/actions/workflows/validacion.yml"><img src="https://github.com/albercv/odin/actions/workflows/validacion.yml/badge.svg?branch=develop" alt="Validación"></a>
<a href="LICENSE"><img src="https://img.shields.io/badge/licencia-propietaria-lightgrey" alt="Licencia: propietaria"></a>
<a href="CHANGELOG.es.md"><img src="https://img.shields.io/badge/versi%C3%B3n-v0.1.0-blue" alt="v0.1.0"></a>
</p>

<p align="center"><img src="docs/img/demo.gif" alt="Panel de administración de Odín con datos ficticios: entrar, buscar documentos y revisar una ficha redactada por la IA de una trabajadora" width="880"></p>

<p align="center"><sub>El panel de administración con datos ficticios.</sub></p>

## Qué hace

- **Centraliza** los documentos, los casos resueltos y las fichas de conocimiento de cada empresa.
- **Responde a la IA del trabajador** por [MCP](https://modelcontextprotocol.io) (por ejemplo, Claude Desktop) con fragmentos que citan documento, página y texto literal. Si no hay fuente, la respuesta es que no consta.
- **Separa el original de lo que escribe una IA:** una ficha redactada por la IA de un trabajador queda marcada como tal y espera su revisión en el panel.
- **Aísla** cada empresa de un grupo. Los proyectos nacen cerrados y cada persona tiene una clave personal por empresa.
- **Funciona en el servidor de la propia empresa** con Docker. Los documentos se quedan en la instalación; a la IA del trabajador solo van los fragmentos necesarios para cada respuesta.

## Qué recibe la IA

Dos respuestas reales de `searchKnowledge` con los datos ficticios, una búsqueda cada una con `limit: 1`. Solo se han quitado los identificadores y las fechas.

`queries: ["avería del ascensor"]` encuentra una página de un documento original:

```json
{
  "hits": [
    {
      "sourceType": "ORIGINAL_DOCUMENT",
      "title": "Anexo 1 contrato ascensor",
      "pageNumber": 1,
      "paginated": false,
      "caseDocument": false,
      "projectName": "Calle Abeto 16",
      "authorName": "Administración de prueba",
      "superseded": false,
      "replacement": null,
      "excerpt": "Página 1 ===\nANEXO Nº 1 AL CONTRATO DE MANTENIMIENTO DE ASCENSOR\n\nEn Puerto Albar, a 20 de febrero de 2025.\n\nREUNIDOS\n\nDe una parte, la Comunidad de Propietarios Calle Abeto 16, de Puerto Albar, representada",
      "versions": [],
      "corrections": [],
      "incomplete": false
    }
  ]
}
```

`queries: ["puerta del garaje"]` encuentra una ficha de conocimiento, marcada como redactada con IA:

```json
{
  "hits": [
    {
      "sourceType": "KNOWLEDGE_CARD",
      "title": "Aviso de vecino",
      "authorName": "Javier Bermúdez Lara",
      "projectName": "Calle Pino 26",
      "excerpt": "inquilina del 1º A comunicó que la puerta del garaje hace un ruido metálico al abrir. Se anotó en el parte de la semana",
      "origin": "Ficha aportada por Javier Bermúdez Lara, redactada con IA",
      "reviewStatus": "APPROVED"
    }
  ]
}
```

## Pruébalo

Necesitas Docker con Compose, Python 3.9 o posterior, `make` y `git`. Lee antes la [licencia](#licencia).

```sh
git clone https://github.com/albercv/odin.git && cd odin && make try
```

`make try` arranca Odín en una pila propia (`odin-try`, puertos 18180, 18188 y 18190) con claves al azar y carga datos ficticios: dos empresas con sus proyectos, documentos, casos y fichas. La primera vez construye las imágenes y tarda unos minutos.

- Panel: http://127.0.0.1:18188. Usa `127.0.0.1`, no `localhost`.
- Usuarios y claves de prueba: `data/pilas/odin-try/datos-prueba/credenciales.local.md`.
- Para pararlo y borrar sus datos: `make try-down`.

Los PDF escaneados y las imágenes necesitan un servicio lector OCR, que `make try` no incluye: esperan a que llegue y todo lo demás funciona. Para conectar una IA de escritorio, mira «MCP por stdio» en la [guía de operación](docs/operacion.md) y usa la API en `http://127.0.0.1:18180` con la clave de un trabajador del fichero de credenciales.

## Cómo está hecho

| Carpeta | Qué es |
|---|---|
| `api/` | API central en Java 21 con arquitectura hexagonal, sobre PostgreSQL. Capas comprobadas con pruebas de ArchUnit y contrato en OpenAPI. |
| `mcp/` | Servidor MCP en TypeScript, por stdio (IA de escritorio) y por HTTP con OAuth. |
| `panel/` | Panel de administración en React. |
| `deploy/` | Docker Compose con PostgreSQL, la API, el panel y el MCP por HTTP. Puertos publicados solo en `127.0.0.1`. |

Cada pull request y cada push a `develop` y `main` pasa en GitHub Actions las mismas comprobaciones que `make check`: pruebas, Checkstyle, ArchUnit, ESLint y tipos.

## Documentación

- [Guía de operación](docs/operacion.md): instalación, configuración, datos de prueba, lector OCR, etiquetado y mantenimiento.
- [Guías](docs/guias/): conector de Claude y primera carga del archivo de una empresa.
- [Registro de cambios](CHANGELOG.es.md).

## Incidencias y seguridad

Comunica fallos e ideas con las [plantillas de incidencias](https://github.com/albercv/odin/issues/new/choose), solo con datos ficticios. Las vulnerabilidades no se comunican en público: mira [SECURITY.md](SECURITY.md). Cómo ayudar, y por qué los pull requests de fuera necesitan un acuerdo: [CONTRIBUTING.es.md](CONTRIBUTING.es.md).

## Licencia

Software propietario, con todos los derechos reservados: mira [`LICENSE`](LICENSE). El repositorio es público para leerlo, pero usar, ejecutar, copiar o distribuir el código necesita permiso previo y por escrito del titular. Las peticiones de permiso van al contacto de `LICENSE`.
