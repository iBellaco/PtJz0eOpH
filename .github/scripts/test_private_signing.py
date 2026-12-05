import importlib.util
import json
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location('private_signing', Path(__file__).with_name('restore-private-signing.py'))
private = importlib.util.module_from_spec(spec)
spec.loader.exec_module(private)


class PrivateSigningTest(unittest.TestCase):
    manifest = {'certificate_sha256': 'a' * 64}

    def bundle(self, **changes):
        return json.dumps({'schema': 1, 'certificate_sha256': 'a' * 64,
                           'keystore_base64': 'test-only-value',
                           'key_alias': 'test-alias',
                           'store_password': 'test-store-password',
                           'key_password': 'test-key-password',
                           'google_services_json': {'client': []}, **changes})

    def test_private_identity_comes_from_one_secret(self):
        result = private.resolve_environment({'COACH_PRIVATE_BUILD_CONFIG': self.bundle()}, self.manifest)
        self.assertEqual('true', result['COACH_REQUIRE_PERSISTENT_SIGNING'])
        self.assertEqual('a' * 64, result['COACH_SIGNING_CERT_SHA256'])
        self.assertEqual('test-alias', result['COACH_SIGNING_KEY_ALIAS'])
        self.assertEqual('test-store-password', result['STORE_PASSWORD'])
        self.assertEqual('test-key-password', result['KEY_PASSWORD'])

    def test_different_fingerprint_and_invalid_body_are_rejected(self):
        for body in ['not-json', self.bundle(certificate_sha256='b' * 64),
                     self.bundle(keystore_base64=''), self.bundle(google_services_json=None)]:
            with self.assertRaises(RuntimeError):
                private.private_environment(body, self.manifest)

    def test_private_identity_without_credentials_is_rejected(self):
        with self.assertRaises(RuntimeError):
            private.private_environment(self.bundle(store_password=''), self.manifest)

    def test_restored_credentials_are_exported_without_the_private_key(self):
        environment = private.resolve_environment({'COACH_PRIVATE_BUILD_CONFIG': self.bundle()}, self.manifest)
        with tempfile.NamedTemporaryFile() as env_file:
            with patch.dict(os.environ, {'GITHUB_ENV': env_file.name}, clear=False):
                private.persist_environment(environment)
            env_file.seek(0)
            content = env_file.read().decode()
        self.assertIn('COACH_SIGNING_KEY_ALIAS=test-alias\n', content)
        self.assertIn('STORE_PASSWORD=test-store-password\n', content)
        self.assertIn('KEY_PASSWORD=test-key-password\n', content)
        self.assertNotIn('COACH_DEBUG_KEYSTORE_BASE64', content)

    def test_publication_never_falls_back_to_temporary_or_deleted_draft(self):
        with self.assertRaisesRegex(RuntimeError, 'COACH_PRIVATE_BUILD_CONFIG'):
            private.resolve_environment({'COACH_REQUIRE_PERSISTENT_SIGNING': 'true',
                                         'COACH_ALLOW_EPHEMERAL_TEST_SIGNING': 'true'}, self.manifest)

    def test_validation_without_secret_uses_ephemeral_key(self):
        result = private.resolve_environment({'COACH_ALLOW_EPHEMERAL_TEST_SIGNING': 'true'}, self.manifest)
        self.assertEqual({'COACH_REQUIRE_PERSISTENT_SIGNING': 'false'}, result)


if __name__ == '__main__':
    unittest.main()
