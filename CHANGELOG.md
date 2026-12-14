# Changelog

**English** · [Español](CHANGELOG.es.md)

All notable changes, newest first.

## Unreleased (in `develop`)

**Remote connector for Claude with OAuth** ([#51](https://github.com/albercv/odin/pull/51))
- A worker adds `<panel address>/mcp` as a connector in Claude and pastes their personal key once. No fixed headers and no keys in the URL.
- The API acts as the OAuth 2.1 authorization server (metadata, dynamic registration, PKCE S256, refresh with rotation). The HTTP MCP server checks every request and never forwards the token.
- New guide: `docs/guias/conector-claude.md`.

**First load in the panel** ([#49](https://github.com/albercv/odin/pull/49))
- Proposed projects can be accepted or rejected in bulk, with confirmation. Names that already exist are set aside.
- Reading progress of a load: read, failed and waiting for the OCR reader, with a warning when the reader does not respond. It refreshes by itself while files upload or are read.

**Trying it out and contributing**
- `make try` starts Odín with fictitious data in its own stack (`odin-try`, ports 181xx), and `make try-down` removes it.
- Issue templates, a security policy and a contributing guide, in English and Spanish.
- README in English and Spanish with a demo GIF; the operations content moves to `docs/operacion.md`.

## v0.1.0 — 2026-12-01

First version on `main`.

- **API** in Java 21 with a hexagonal architecture, on PostgreSQL. Each company of a group is isolated from the others.
- **Answers with their source.** The worker's AI receives fragments that cite document, page and literal text. Without a source, the answer is that it is not on record.
- **MCP server** in TypeScript, over stdio (desktop AI) and local HTTP, with a personal key per person and company.
- **Admin panel** in React: companies, people and their keys, projects (closed by default), documents, cases and knowledge cards, brand per installation.
- **First load** of a company archive from a folder, with proposed projects to review in the panel.
- **Optional OCR reader** for scanned PDFs and images, through a bridge to Unlimited-OCR 2. Without it, scans wait and everything else works.
- **Optional tagging by topic** with a local Ollama model, in a time window.
- **Similar cases:** resolved cases with their literal text and pages, without author names.
- **Docker Compose** deployment with ports published only on `127.0.0.1`, and validation on GitHub Actions for every PR and push to `develop` and `main`.
