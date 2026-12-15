<p align="center"><b>English</b> · <a href="README.es.md">Español</a></p>

# Odín

**A company's documents and know-how, answered through the AI its people already use, always with the source: document, page and literal text. No source, no answer.**

<p>
<a href="https://github.com/albercv/odin/actions/workflows/validacion.yml"><img src="https://github.com/albercv/odin/actions/workflows/validacion.yml/badge.svg?branch=develop" alt="Validation"></a>
<a href="LICENSE"><img src="https://img.shields.io/badge/license-proprietary-lightgrey" alt="License: proprietary"></a>
<a href="CHANGELOG.md"><img src="https://img.shields.io/badge/version-v0.1.0-blue" alt="v0.1.0"></a>
</p>

<p align="center"><img src="docs/img/demo.gif" alt="Odín admin panel with fictitious data: sign in, search documents and review a knowledge card drafted by a worker's AI" width="880"></p>

<p align="center"><sub>The admin panel with fictitious data. The interface is in Spanish.</sub></p>

## What it does

- **Centralises** each company's documents, resolved cases and knowledge cards.
- **Answers the worker's AI** over [MCP](https://modelcontextprotocol.io) (for example Claude Desktop) with fragments that cite document, page and literal text. Without a source, the answer is that it is not on record.
- **Keeps the original apart from what an AI wrote:** a card drafted by a worker's AI is marked as such and waits for review in the panel.
- **Isolates** every company of a group. Projects are closed by default, and each person has a personal key per company.
- **Runs on the company's own server** with Docker. Documents stay in the installation; only the fragments needed for each answer go to the worker's AI.

## What the AI receives

Two real `searchKnowledge` responses from the fictitious data, one search each with `limit: 1`. Only ids and dates are removed.

`queries: ["avería del ascensor"]` finds a page of an original document:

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

`queries: ["puerta del garaje"]` finds a knowledge card, marked as drafted with AI:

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

## Try it

You need Docker with Compose, Python 3.9 or later, `make` and `git`. Read the [license](#license) first.

```sh
git clone https://github.com/albercv/odin.git && cd odin && make try
```

`make try` starts Odín in its own stack (`odin-try`, ports 18180, 18188 and 18190) with random keys and loads fictitious data: two companies, their projects, documents, cases and cards. The first run builds the images and takes a few minutes.

- Panel: http://127.0.0.1:18188. Use `127.0.0.1`, not `localhost`.
- Test users and keys: `data/pilas/odin-try/datos-prueba/credenciales.local.md`.
- Stop it and delete its data: `make try-down`.

Scanned PDFs and images need an OCR reader service, which `make try` does not include: they wait for it and everything else works. To connect a desktop AI, see «MCP por stdio» in the [operations guide](docs/operacion.md) and use the API at `http://127.0.0.1:18180` with a worker key from the credentials file.

## How it is built

| Folder | What it is |
|---|---|
| `api/` | Central API in Java 21 with a hexagonal architecture, on PostgreSQL. Layers checked by ArchUnit tests, contract in OpenAPI. |
| `mcp/` | MCP server in TypeScript, over stdio (desktop AI) and HTTP with OAuth. |
| `panel/` | Admin panel in React. |
| `deploy/` | Docker Compose with PostgreSQL, the API, the panel and the HTTP MCP server. Ports published only on `127.0.0.1`. |

Every pull request and push to `develop` and `main` runs the same checks as `make check` on GitHub Actions: tests, Checkstyle, ArchUnit, ESLint and types.

## Documentation

The documentation is in Spanish:

- [Operations guide](docs/operacion.md): installation, configuration, test data, OCR reader, tagging and maintenance.
- [Guides](docs/guias/): Claude connector, first load of a company archive.
- [Changelog](CHANGELOG.md).

## Issues and security

Report bugs and ideas with the [issue templates](https://github.com/albercv/odin/issues/new/choose), using fictitious data only. Do not report vulnerabilities in public: see [SECURITY.md](SECURITY.md). How to help, and why outside pull requests need an agreement: [CONTRIBUTING.md](CONTRIBUTING.md).

## License

Proprietary software, all rights reserved: see [`LICENSE`](LICENSE). The repository is public to read, but using, running, copying or distributing the code needs prior written permission from the copyright holder. Permission requests go to the contact in `LICENSE`.
