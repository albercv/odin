import unittest
from pathlib import Path

import try_local

EXAMPLE = (Path(__file__).resolve().parents[1] / ".env.example").read_text(encoding="utf-8")
INSTALLATION_PORTS = {"8080", "8088", "8090"}


def values(env_text):
    return dict(line.split("=", 1) for line in env_text.splitlines() if "=" in line and not line.startswith("#"))


class TryEnvTest(unittest.TestCase):
    """The env file of the local trial stack: random secrets, its own ports, everything else as in .env.example."""

    def setUp(self):
        self.example, self.env = values(EXAMPLE), values(try_local.try_env(EXAMPLE))

    def test_secrets_are_random_and_not_the_example_ones(self):
        other = values(try_local.try_env(EXAMPLE))
        for key in ("ODIN_DB_OWNER_PASSWORD", "ODIN_DB_APP_PASSWORD", "ODIN_SETUP_TOKEN"):
            self.assertNotEqual(self.env[key], self.example[key], key)
            self.assertNotEqual(self.env[key], other[key], key)
            self.assertGreaterEqual(len(self.env[key]), 32, key)

    def test_app_password_only_uses_characters_the_migration_accepts(self):
        self.assertRegex(self.env["ODIN_DB_APP_PASSWORD"], r"^[A-Za-z0-9_-]+$")

    def test_never_uses_the_installation_ports(self):
        ports = {self.env[k] for k in ("ODIN_API_PORT", "ODIN_PANEL_PORT", "ODIN_MCP_PORT")}
        self.assertFalse(ports & INSTALLATION_PORTS)

    def test_panel_origin_and_public_url_point_to_its_panel_port(self):
        panel = f"http://127.0.0.1:{self.env['ODIN_PANEL_PORT']}"
        self.assertEqual(self.env["ODIN_PANEL_ORIGIN"], panel)
        self.assertEqual(self.env["ODIN_PUBLIC_URL"], panel)

    def test_keeps_the_rest_of_the_example(self):
        self.assertEqual(self.env["ODIN_DB_NAME"], self.example["ODIN_DB_NAME"])
        self.assertEqual(self.env["ODIN_UPLOAD_MAX_BYTES"], self.example["ODIN_UPLOAD_MAX_BYTES"])
        comments = [line for line in EXAMPLE.splitlines() if line.startswith("#")]
        self.assertEqual(comments, [line for line in try_local.try_env(EXAMPLE).splitlines() if line.startswith("#")])

    def test_every_secret_and_port_of_the_example_is_replaced(self):
        replaced = {k for k in self.example if self.env[k] != self.example[k]}
        self.assertEqual(replaced, set(try_local.SECRETS) | set(try_local.PORTS) | {"ODIN_PANEL_ORIGIN", "ODIN_PUBLIC_URL"})


if __name__ == "__main__":
    unittest.main()
