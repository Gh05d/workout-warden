#!/usr/bin/env python3
"""Bump the app version in app/build.gradle.kts: versionName X.Y.Z by patch|minor|major,
versionCode + 1. Prints the new versionName.

Usage: python3 scripts/bump-version.py patch|minor|major
Bump before every install to the phone: versionName in `dumpsys package` is the proof of
which build is on the device. versionCode only ever goes up (a downgrade = uninstall =
losing warden.db).
"""
import re
import sys
from pathlib import Path

GRADLE = Path(__file__).resolve().parent.parent / 'app/build.gradle.kts'
NAME = re.compile(r'versionName = "([^"]*)"')
CODE = re.compile(r'versionCode = (\d+)')


def bump(text: str, part: str) -> tuple[str, str]:
    name, code = NAME.search(text), CODE.search(text)
    if not name or not code:
        raise ValueError('versionName / versionCode not found')
    m = re.fullmatch(r'(\d+)\.(\d+)\.(\d+)', name.group(1))
    if not m:
        raise ValueError(f'versionName {name.group(1)!r} is not X.Y.Z')
    major, minor, patch = map(int, m.groups())
    if part == 'major':
        major, minor, patch = major + 1, 0, 0
    elif part == 'minor':
        minor, patch = minor + 1, 0
    elif part == 'patch':
        patch += 1
    else:
        raise ValueError(f'unknown part {part!r} (patch|minor|major)')
    new = f'{major}.{minor}.{patch}'
    text = NAME.sub(f'versionName = "{new}"', text, count=1)
    text = CODE.sub(f'versionCode = {int(code.group(1)) + 1}', text, count=1)
    return text, new


if __name__ == '__main__':
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    try:
        updated, version = bump(GRADLE.read_text(encoding='utf-8'), sys.argv[1])
    except ValueError as e:
        sys.exit(str(e))
    GRADLE.write_text(updated, encoding='utf-8')
    print(version)
