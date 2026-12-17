#!/usr/bin/env python3
import importlib.util
import tempfile
from pathlib import Path
from zipfile import ZipFile
import unittest

spec = importlib.util.spec_from_file_location('check_release', Path(__file__).with_name('check-release-apk.py'))
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)
CERT = 'a' * 64
SIG = f'Signer #1 certificate SHA-256 digest: {CERT}\n'
BAD = "package: name='mr.sedad.exporter' versionCode='5' versionName='0.3.2'\nsdkVersion:'26'\n"
MAN = '  E: application (line=1)\n'

class ReleaseChecks(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.apk = Path(self.temp.name) / 'fixture.apk'
        self.make_apk(['arm64-v8a','x86_64'])

    def make_apk(self, abis):
        with ZipFile(self.apk, 'w') as z:
            z.writestr('AndroidManifest.xml', 'fixture')
            z.writestr('classes.dex', 'fixture')
            for abi in abis:
                z.writestr(f'lib/{abi}/test.so', 'fixture')

    def check(self, signature=SIG, badging=BAD, permissions='', manifest=MAN, expected=CERT):
        module.check(self.apk, signature, badging, permissions, manifest, expected)

    def test_valid_fixture(self): self.check()
    def test_java_only(self): self.make_apk([]); self.check()
    def test_wrong_signature(self): self.assertRaises(ValueError, self.check, expected='b'*64)
    def test_multiple_signers(self): self.assertRaises(ValueError, self.check, signature=SIG+SIG.replace('#1','#2'))
    def test_wrong_package(self): self.assertRaises(ValueError, self.check, badging=BAD.replace('mr.sedad.exporter','other'))
    def test_wrong_version(self): self.assertRaises(ValueError, self.check, badging=BAD.replace("versionCode='5'","versionCode='4'"))
    def test_sdk(self): self.assertRaises(ValueError, self.check, badging=BAD.replace("'26'","'35'"))
    def test_debug(self): self.assertRaises(ValueError, self.check, badging=BAD+'application-debuggable\n')
    def test_test_only(self): self.assertRaises(ValueError, self.check, manifest=MAN+' A: android:testOnly(0x01010272)=(type 0x12)0xffffffff\n')
    def test_false_flag(self): self.check(manifest=MAN+' A: android:testOnly(0x01010272)=(type 0x12)0x0\n')
    def test_internet(self): self.assertRaises(ValueError, self.check, permissions='android.permission.INTERNET')
    def test_missing_arm(self): self.make_apk(['x86_64']); self.assertRaises(ValueError, self.check)
    def test_missing_emulator(self): self.make_apk(['arm64-v8a']); self.assertRaises(ValueError, self.check)
    def test_invalid_manifest_dump(self): self.assertRaises(ValueError, self.check, manifest='')

if __name__ == '__main__': unittest.main(verbosity=2)
