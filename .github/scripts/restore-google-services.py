"""Restore Android client configuration from Actions Secrets without logging its contents."""
import json
import importlib.util
import os
from pathlib import Path
import subprocess
import sys


LOCAL_VALIDATION_DOCUMENT = {
    'project_info': {
        'project_number': '1234567890',
        'project_id': 'coach-validation-local',
    },
    'client': [{
        'client_info': {
            'mobilesdk_app_id': '1:1234567890:android:0000000000000000',
            'android_client_info': {'package_name': 'com.wrcoach'},
        },
        'api_key': [{'current_key': 'local-validation-test-only'}],
    }],
    'configuration_version': '1',
}

SCRIPT_DIR = Path(__file__).resolve().parent
signing_spec = importlib.util.spec_from_file_location(
    'private_signing_for_google_services', SCRIPT_DIR / 'restore-private-signing.py'
)
private_signing = importlib.util.module_from_spec(signing_spec)
signing_spec.loader.exec_module(private_signing)


def is_local_validation(environment):
    """Allow only GitHub's non-production validation jobs to use a fixture."""
    return (
        environment.get('GITHUB_ACTIONS') == 'true'
        and environment.get('COACH_ALLOW_LOCAL_VALIDATION_CONFIG') == 'true'
    )


def parse_google_services(value):
    """Parse and validate the Android client configuration without exposing it."""
    try:
        document = json.loads(value)
        clients = document['client']
        project = document['project_info']
        valid = isinstance(project['project_id'], str) and bool(project['project_id'].strip()) and any(
            client['client_info']['android_client_info']['package_name'] == 'com.wrcoach'
            and any(isinstance(key.get('current_key'), str) and key['current_key'].strip()
                    for key in client.get('api_key', []))
            for client in clients)
        if not valid:
            raise ValueError()
        return document
    except (ValueError, TypeError, KeyError, AttributeError):
        raise ValueError('El Secret debe contener un google-services.json válido para com.wrcoach.') from None


def read_private_google_services(environment):
    """Read the Android config from the validated private draft store."""
    try:
        manifest = json.loads((SCRIPT_DIR.parent / 'coach-signing.json').read_text())
        result = subprocess.run(
            ['gh', 'api', f"repos/{manifest['repository']}/releases/{manifest['release_id']}"],
            stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True, check=False
        )
        if result.returncode:
            raise ValueError()
        document = json.loads(result.stdout)
        private_signing.private_environment(document, manifest)
        body = json.loads(document.get('body', ''))
        config = body.get('google_services_json')
        if not isinstance(config, dict):
            raise ValueError()
        return parse_google_services(json.dumps(config))
    except (OSError, TypeError, ValueError, KeyError, AttributeError):
        raise ValueError('No se pudo restaurar la configuración Android privada prevista.') from None


def restore(root, environment, private_reader=None):
    value = environment.get('COACH_GOOGLE_SERVICES_JSON', '')
    # Forked pull requests cannot receive repository secrets, so their
    # validation build may use the harmless fixture. A supplied Secret must
    # always win, however; otherwise a trusted validation APK would silently
    # point at a different Firebase project than production.
    if is_local_validation(environment) and not value.strip():
        document = LOCAL_VALIDATION_DOCUMENT
    else:
        if not value.strip():
            if environment.get('GITHUB_ACTIONS') == 'true' and \
                    environment.get('COACH_ALLOW_PRIVATE_GOOGLE_SERVICES') == 'true':
                document = (private_reader(environment) if private_reader is not None
                            else read_private_google_services(environment))
            else:
                raise ValueError('Falta el Secret COACH_GOOGLE_SERVICES_JSON en GitHub Actions.')
        else:
            document = parse_google_services(value)
    target = root / 'app' / 'google-services.json'
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(json.dumps(document, indent=2) + '\n')
    target.chmod(0o600)
    return target


if __name__ == '__main__':
    try:
        restore(Path.cwd(), os.environ)
        if is_local_validation(os.environ) and not os.environ.get('COACH_GOOGLE_SERVICES_JSON', '').strip():
            print('Configuración Android local de validación restaurada; no se usó el Secret de producción.')
        elif (os.environ.get('COACH_ALLOW_PRIVATE_GOOGLE_SERVICES') == 'true'
              and not os.environ.get('COACH_GOOGLE_SERVICES_JSON', '').strip()):
            print('Configuración Android restaurada desde el almacenamiento privado de firma.')
        else:
            print('Configuración Android restaurada desde el Secret de Actions.')
    except ValueError as error:
        print(str(error), file=sys.stderr)
        raise SystemExit(1)
