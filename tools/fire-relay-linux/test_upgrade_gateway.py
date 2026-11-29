import json
import os
from pathlib import Path
import tempfile
import unittest
from upgrade_gateway import gateway_config, install


class GatewayUpgradeTests(unittest.TestCase):
    def setUp(self):
        self.gateway = {"local_port": 33880, "server_port": 33880, "allowed_ports": [37777]}
        self.original = {"active_target": "development", "listen": {"address": "10.5.90.50", "port": 2000},
                         "destinations": {"development": {"custom": "unchanged"}, "production": {
                             "ssh": {"enabled": True, "host": "218.94.2.84", "port": 18881, "private_key_file": "paired-key"},
                             "target": {"secret_file": "paired-secret"},
                             "intercom": {"enabled": True, "private_key_file": "paired-intercom", "cameras": [{"name": "legacy"}]}}}}

    def test_gateway_replaces_list_preserves_pairing_and_is_idempotent(self):
        updated = gateway_config(self.original, self.gateway)
        self.assertIn("cameras", self.original["destinations"]["production"]["intercom"])
        self.assertNotIn("cameras", updated["destinations"]["production"]["intercom"])
        self.assertEqual(updated["destinations"]["production"]["intercom"]["private_key_file"], "paired-intercom")
        self.assertEqual(updated["listen"], self.original["listen"])
        for name in ("ssh", "target"):
            self.assertEqual(updated["destinations"]["production"][name], self.original["destinations"]["production"][name])
        self.assertEqual(updated["destinations"]["development"], self.original["destinations"]["development"])
        self.assertEqual(gateway_config(updated, self.gateway), updated)

    @unittest.skipUnless(hasattr(os, "fchown"), "Requires Linux ownership APIs")
    def test_validation_failure_and_restart_failure_restore_both_files(self):
        for validation_failure in (True, False):
            with tempfile.TemporaryDirectory() as directory:
                path = Path(directory)
                config, binary = path / "config.json", path / "fire-relay"
                original = json.dumps(self.original).encode()
                config.write_bytes(original)
                binary.write_bytes(b"old program")
                config.chmod(0o640)
                binary.chmod(0o755)
                calls = []
                def validate(staged_binary, staged_config):
                    self.assertEqual(binary.read_bytes(), b"old program")
                    self.assertEqual(config.read_bytes(), original)
                    self.assertEqual(staged_binary.read_bytes(), b"new program")
                    if validation_failure:
                        raise RuntimeError("fixture validation failure")
                def restart():
                    calls.append((binary.read_bytes(), config.read_bytes()))
                    if len(calls) == 1:
                        raise RuntimeError("fixture restart failure")
                with self.assertRaises(RuntimeError):
                    install(path, b"new program", self.gateway, validate, restart)
                self.assertEqual(config.read_bytes(), original)
                self.assertEqual(binary.read_bytes(), b"old program")
                self.assertEqual(config.stat().st_mode & 0o777, 0o640)
                self.assertEqual(binary.stat().st_mode & 0o777, 0o755)
                self.assertFalse(list(path.glob(".gateway-upgrade-*")))
                self.assertEqual(len(calls), 0 if validation_failure else 2)


if __name__ == "__main__":
    unittest.main()
