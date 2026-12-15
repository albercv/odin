# Contributing

**English** · [Español](CONTRIBUTING.es.md)

Odín is proprietary software: the repository is public to read, but the [license](LICENSE) grants no rights to use, modify or distribute it. That shapes how you can help.

## Welcome

- **Bug reports and ideas**, through the [issue templates](https://github.com/albercv/odin/issues/new/choose), in English or Spanish.
- **Security issues**, privately, as [SECURITY.md](SECURITY.md) explains. Never in a public issue.

## A useful bug report

- Reproduce it with fictitious data, ideally on the `make try` stack (see the [README](README.md#try-it)).
- Give the commit (`git rev-parse --short HEAD`), your operating system and `docker --version`.
- Add the relevant log lines, for example `docker compose -p odin-try logs --tail 50 api`.
- Never attach real documents, personal data, `deploy/.env` or keys (`odin_...`).

## Code

Pull requests from outside are not accepted without a prior written agreement with the copyright holder. If you want to propose a change in code, open an issue first and describe it; the contact for agreements is at the end of [`LICENSE`](LICENSE).

Collaborators invited by the owner follow the branch and validation flow in the [operations guide](docs/operacion.md) («Repositorio» and «Validación y puerta de la instalación»), and run `make check` before opening a pull request.
