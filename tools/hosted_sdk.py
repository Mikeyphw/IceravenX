"""Verify the provisioned Android SDK before hosted Gradle starts."""
from __future__ import annotations

import os
from pathlib import Path
import shutil
import subprocess
import sys

API_LEVEL = '37'
MINOR_API_LEVEL = '0'
PLATFORM_ID = f'android-{API_LEVEL}.{MINOR_API_LEVEL}'
PLATFORM_PACKAGE = f'platforms;{PLATFORM_ID}'
BUILD_TOOLS = '37.0.0'
CMDLINE_VERSION = '22.0'


class Refused(ValueError):
    pass


def require(condition, message):
    if not condition:
        raise Refused(message)


def properties(path):
    require(path.is_file(), f'missing SDK package metadata: {path}')
    result = {}
    for line in path.read_text(encoding='utf-8').splitlines():
        if '=' in line and not line.lstrip().startswith(('#', '!')):
            key, value = line.split('=', 1)
            result[key.strip()] = value.strip()
    return result


def executable(path):
    require(path.is_file() and path.stat().st_size > 0 and os.access(path, os.X_OK),
            f'missing or non-executable SDK tool: {path}')


def verify(environ=None):
    env = os.environ if environ is None else environ
    require(env.get('GITHUB_ACTIONS') == 'true' and env.get('CI') == 'true',
            'Android SDK verification is hosted CI only')
    home, root = env.get('ANDROID_HOME'), env.get('ANDROID_SDK_ROOT')
    require(bool(home and root), 'SDK setup did not export ANDROID_HOME and ANDROID_SDK_ROOT')
    sdk = Path(home).resolve(strict=True)
    require(sdk.is_dir() and sdk == Path(root).resolve(strict=True), 'Android SDK roots disagree')
    found = shutil.which('sdkmanager', path=env.get('PATH', ''))
    require(bool(found), 'SDK setup did not add sdkmanager to PATH')
    manager = Path(found).resolve(strict=True)
    require(manager.parent.name == 'bin' and manager.parent.parent.parent == sdk / 'cmdline-tools',
            'sdkmanager does not belong to the provisioned SDK')
    executable(manager)
    require(properties(manager.parent.parent / 'source.properties').get('Pkg.Revision') == CMDLINE_VERSION,
            'unexpected command-line tools revision')
    # API 37+ SDK package and directory identities include the minor API level.
    # Do not accept a legacy android-37 directory or a different minor API.
    platform = sdk / 'platforms' / PLATFORM_ID
    platform_props = properties(platform / 'source.properties')
    require(platform_props.get('AndroidVersion.ApiLevel') == API_LEVEL,
            'unexpected Android platform API level')
    require(platform_props.get('Pkg.Path', PLATFORM_PACKAGE) == PLATFORM_PACKAGE,
            'unexpected Android platform package identity')
    require(platform_props.get('AndroidVersion.MinorApiLevel', MINOR_API_LEVEL) == MINOR_API_LEVEL,
            'unexpected Android platform minor API level')
    jar = platform / 'android.jar'
    require(jar.is_file() and jar.stat().st_size > 0, 'Android platform android.jar missing or empty')
    build = sdk / 'build-tools' / BUILD_TOOLS
    require(properties(build / 'source.properties').get('Pkg.Revision') == BUILD_TOOLS,
            'unexpected Android build-tools revision')
    for tool in ('aapt2', 'apksigner', 'd8', 'zipalign'):
        executable(build / tool)
    # Do not rely on filesystem presence alone: execute the actual resolved CLI.
    result = subprocess.run([str(manager), '--version'], env=dict(env), check=False, timeout=30)
    require(result.returncode == 0, f'sdkmanager --version exited {result.returncode}')
    print(f'Android SDK ready: API {API_LEVEL}.{MINOR_API_LEVEL}, build-tools {BUILD_TOOLS}, command-line tools {CMDLINE_VERSION}', flush=True)


if __name__ == '__main__':
    try:
        verify()
    except (Refused, OSError, subprocess.SubprocessError) as exc:
        print(f'REFUSED: {exc}', file=sys.stderr)
        sys.exit(1)
