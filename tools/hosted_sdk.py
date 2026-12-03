"""Verify the provisioned Android SDK before hosted Gradle starts."""
from __future__ import annotations

import os
import re
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

API_LEVEL = '37'
MINOR_API_LEVEL = '1'
PLATFORM_ID = f'android-{API_LEVEL}.{MINOR_API_LEVEL}'
PLATFORM_PACKAGE = f'platforms;{PLATFORM_ID}'
BUILD_TOOLS = '36.0.0'
CMDLINE_VERSION = '22.0'


class Refused(ValueError):
    pass


def require(condition, message):
    if not condition:
        raise Refused(message)


def properties(path):
    require(path.is_file() and not path.is_symlink() and path.stat().st_size <= 1024 * 1024,
            f'missing or unsafe SDK package metadata: {path}')
    result = {}
    for line in path.read_text(encoding='utf-8').splitlines():
        if '=' in line and not line.lstrip().startswith(('#', '!')):
            key, value = line.split('=', 1)
            key = key.strip()
            require(key not in result, f'duplicate SDK metadata key: {key[:80]!r}')
            result[key] = value.strip()
    return result


# Package identity is taken from the installed SDK Manager localPackage record,
# as in MikeysHookLab's verified SDK cache admission. Platform source.properties
# has changed across SDK releases; it is not the package identity authority.
def package_identity(path, package, expected_revision=None):
    require(path.is_dir() and not path.is_symlink(), f'missing or unsafe SDK package: {package}')
    xml = path / 'package.xml'
    require(xml.is_file() and not xml.is_symlink() and 0 < xml.stat().st_size <= 1024 * 1024,
            f'missing or unsafe SDK package metadata: {package}')
    raw = xml.read_bytes()
    require(b'<!DOCTYPE' not in raw.upper() and b'<!ENTITY' not in raw.upper(),
            f'unsafe SDK XML: {package}')
    try:
        root = ET.fromstring(raw)
    except ET.ParseError as exc:
        raise Refused(f'invalid SDK package XML: {package}') from exc
    for node in root.iter():
        node.tag = node.tag.rsplit('}', 1)[-1]
    entries = list(root.iter('localPackage'))
    require(len(entries) == 1 and entries[0].get('path') == package,
            f'unexpected SDK package identity: {package}')
    entry = entries[0]
    require(entry.get('obsolete', 'false') == 'false', f'obsolete SDK package: {package}')
    revisions = entry.findall('revision')
    require(len(revisions) == 1 and revisions[0].find('preview') is None,
            f'unsupported SDK package revision: {package}')
    rev = revisions[0]
    parts = []
    for key in ('major', 'minor', 'micro'):
        nodes = rev.findall(key)
        require(len(nodes) <= 1 and (key != 'major' or nodes),
                f'invalid SDK package revision: {package}')
        value = (nodes[0].text or '').strip() if nodes else '0'
        require(re.fullmatch(r'[0-9]{1,8}', value) is not None,
                f'invalid SDK package revision: {package}')
        parts.append(int(value))
    require(parts[0] > 0, f'invalid SDK package revision: {package}')
    actual = '.'.join(map(str, parts))
    require(expected_revision is None or actual == expected_revision,
            f'unexpected SDK package revision: {package}, expected {expected_revision}, got {actual}')
    # The full package path already binds the minor API level. If SDK Manager
    # supplies type details, reject contradictions without requiring a redundant
    # field or a particular historical split/combined representation.
    if package == PLATFORM_PACKAGE:
        details = entry.findall('type-details')
        require(len(details) <= 1, 'ambiguous Android platform metadata')
        if details:
            for tag, allowed in (('api-level', {API_LEVEL, f'{API_LEVEL}.{MINOR_API_LEVEL}'}),
                                 ('minor-api-level', {MINOR_API_LEVEL}),
                                 ('codename', {'', 'REL'})):
                nodes = details[0].findall(tag)
                require(len(nodes) <= 1 and (not nodes or (nodes[0].text or '').strip() in allowed),
                        f'conflicting Android platform {tag}')
    print(f'SDK package verified: {package} revision {actual}', flush=True)
    return actual


def executable(path):
    require(path.is_file() and not path.is_symlink() and path.stat().st_size > 0 and os.access(path, os.X_OK),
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
    platform = sdk / 'platforms' / PLATFORM_ID
    package_identity(platform, PLATFORM_PACKAGE)
    jar = platform / 'android.jar'
    require(jar.is_file() and not jar.is_symlink() and jar.stat().st_size > 0,
            'Android platform android.jar missing or empty')
    build = sdk / 'build-tools' / BUILD_TOOLS
    package_identity(build, f'build-tools;{BUILD_TOOLS}', BUILD_TOOLS)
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
