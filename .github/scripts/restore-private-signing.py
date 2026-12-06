"""Restore Coach's signing identity from one GitHub Actions secret.

The JKS and passwords must never be committed, logged or uploaded as an
Actions artifact. The public certificate fingerprint remains in the manifest.
"""
import argparse
import importlib.util
import json
import os
from pathlib import Path
import re
import subprocess


SCRIPT_DIR = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location('coach_signing', SCRIPT_DIR / 'prepare-debug-signing.py')
signing = importlib.util.module_from_spec(spec)
spec.loader.exec_module(signing)


def private_environment(value, manifest):
    try:
        body = json.loads(value)
    except (TypeError, ValueError):
        raise RuntimeError('El secreto privado de publicación no tiene un formato válido.') from None
    expected = manifest['certificate_sha256']
    if not re.fullmatch(r'[0-9a-f]{64}', expected):
        raise RuntimeError('La huella pública de firma no es válida.')
    if not isinstance(body, dict) or body.get('schema') != 1 or body.get('certificate_sha256') != expected:
        raise RuntimeError('El secreto privado no corresponde a la identidad de firma prevista.')
    encoded = body.get('keystore_base64')
    if not isinstance(encoded, str) or not encoded.strip():
        raise RuntimeError('No está disponible la clave privada de firma.')
    credentials = {key: body.get(key) for key in ('key_alias', 'store_password', 'key_password')}
    if not all(isinstance(item, str) and item for item in credentials.values()):
        raise RuntimeError('El secreto privado no contiene las credenciales completas.')
    if not isinstance(body.get('google_services_json'), dict):
        raise RuntimeError('El secreto privado no contiene la configuración Android.')
    return {'COACH_REQUIRE_PERSISTENT_SIGNING': 'true',
            'COACH_DEBUG_KEYSTORE_BASE64': encoded,
            'COACH_SIGNING_CERT_SHA256': expected,
            'COACH_SIGNING_KEY_ALIAS': credentials['key_alias'],
            'STORE_PASSWORD': credentials['store_password'],
            'KEY_PASSWORD': credentials['key_password']}


def persist_environment(environment):
    """Pass non-base64 signing settings to later Actions steps without logs."""
    destination = os.environ.get('GITHUB_ENV')
    if not destination:
        return
    keys = ('COACH_REQUIRE_PERSISTENT_SIGNING', 'COACH_SIGNING_CERT_SHA256',
            'COACH_SIGNING_KEY_ALIAS', 'STORE_PASSWORD', 'KEY_PASSWORD')
    with Path(destination).open('a') as output:
        for key in keys:
            value = environment.get(key)
            if isinstance(value, str) and value:
                output.write(f'{key}={value}\n')


def resolve_environment(environment, manifest):
    value = environment.get('COACH_PRIVATE_BUILD_CONFIG', '').strip()
    if value:
        return private_environment(value, manifest)
    if (environment.get('COACH_ALLOW_EPHEMERAL_TEST_SIGNING') == 'true'
            and environment.get('COACH_REQUIRE_PERSISTENT_SIGNING') != 'true'):
        return {'COACH_REQUIRE_PERSISTENT_SIGNING': 'false'}
    raise RuntimeError('Falta el secreto COACH_PRIVATE_BUILD_CONFIG para la publicación.')


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--check-access', action='store_true')
    args = parser.parse_args()
    try:
        manifest = json.loads((SCRIPT_DIR.parent / 'coach-signing.json').read_text())
        environment = resolve_environment(os.environ, manifest)
        if args.check_access:
            print('Configuración privada de firma persistente disponible.')
        else:
            fingerprint = signing.prepare(Path.cwd(), Path.home() / '.android', environment)
            persist_environment(environment)
            print('SIGNING_CERT_SHA256=' + fingerprint)
            if os.environ.get('GITHUB_OUTPUT'):
                with Path(os.environ['GITHUB_OUTPUT']).open('a') as output:
                    output.write('certificate_sha256=' + fingerprint + '\n')
    except (RuntimeError, subprocess.CalledProcessError):
        print('No se pudo restaurar la firma persistente. Configura COACH_PRIVATE_BUILD_CONFIG con la firma y el certificado previstos.')
        raise SystemExit(1)
