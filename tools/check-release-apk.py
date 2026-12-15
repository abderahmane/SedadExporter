#!/usr/bin/env python3
"""Fail closed on wrong signer, debug/test flags, missing ABI or Internet."""
import re
import sys
from pathlib import Path
from zipfile import ZipFile


def check(apk, signature, badging, permissions, manifest, expected):
    def require(ok, message):
        if not ok:
            raise ValueError(message)
    digests = re.findall(r'^Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]{64})\s*$', signature, re.M)
    require(re.fullmatch(r'[0-9a-fA-F]{64}', expected) and len(digests) == 1 and digests[0].lower() == expected.lower(), 'Unexpected signer certificate')
    require(re.search(r"^package: name='mr\.sedad\.exporter' versionCode='4' versionName='0\.3\.1'", badging, re.M), 'Wrong package or version')
    sdk = re.search(r"^sdkVersion:'(\d+)'", badging, re.M)
    require(sdk and int(sdk[1]) <= 34, 'Incompatible minSdk')
    require('application-debuggable' not in badging, 'Debuggable APK')
    require('android.permission.INTERNET' not in permissions and 'android.permission.INTERNET' not in manifest, 'Internet permission present')
    require(re.search(r'^\s*E: application\b', manifest, re.M), 'Invalid manifest dump')
    for flag in ('debuggable', 'testOnly'):
        for line in manifest.splitlines():
            if re.search(r'\bA: android:' + flag + r'\b', line):
                require(re.search(r'=\(type 0x12\)0x0+\s*$', line), f'{flag} is true or unrecognized')
    with ZipFile(apk) as archive:
        require(archive.testzip() is None, 'Corrupted ZIP entry')
        names = archive.namelist()
        require('AndroidManifest.xml' in names and 'classes.dex' in names, 'Missing manifest or classes')
        libs = {n.split('/')[1] for n in names if re.fullmatch(r'lib/[^/]+/[^/]+\.so', n)}
        require(not libs or {'arm64-v8a', 'x86_64'} <= libs, f'Missing ARM64 or emulator ABI: {sorted(libs)}')
    print('PASS: certificate, package/version, minSdk, release flags, Internet permission, ZIP and ABI checks')


if __name__ == '__main__':
    if len(sys.argv) != 7:
        raise SystemExit('Usage: check-release-apk.py APK SIGNATURE BADGING PERMISSIONS MANIFEST EXPECTED_SHA256')
    _, apk, *files, expected = sys.argv
    check(apk, *(Path(f).read_text(encoding='utf-8') for f in files), expected)
