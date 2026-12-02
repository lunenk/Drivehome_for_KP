#!/usr/bin/env python3
"""Validate the actual final nested USB, APK signature and preserved beta.8 assets."""
import hashlib
import io
import os
import re
import subprocess
import tempfile
import zipfile
from pathlib import Path
from package_kp_release import ROOT, RELEASE, PREFIX, VERSION

CERT = '2851e9bb4e82b5aea7aec30a0c0078efa55d2c67ae88f28e708630cc6c55f018'


def main():
    for line in (RELEASE / 'SHA256SUMS').read_text().splitlines():
        digest, name = line.split()
        assert hashlib.sha256((RELEASE / name).read_bytes()).hexdigest() == digest, name
    package = (RELEASE / (PREFIX + '-NEMESIS.zip')).read_bytes()
    with zipfile.ZipFile(RELEASE / (PREFIX + '-USB.zip')) as usb:
        assert usb.testzip() is None
        assert usb.read('packages/kr.drive.home.zip') == package
        assert [n for n in usb.namelist() if n.startswith('packages/') and n.endswith('.zip')] == ['packages/kr.drive.home.zip']
    with zipfile.ZipFile(io.BytesIO(package)) as nem:
        assert nem.testzip() is None
        metadata = nem.read('NEMESIS.data').decode()
        assert 'id=kr.drive.home\n' in metadata
        assert 'package-version=' + VERSION + '\n' in metadata
        assert 'depends="usb-handler@>=1.17.1"' in metadata
        for key, limit in [('short-desc', 64), ('detailed-desc', 256)]:
            value = re.search('^' + key + r'="(.*)"$', metadata, re.M).group(1)
            assert len(value) <= limit, (key, len(value))
        apk = nem.read('app/DriveHome.apk')
        assert apk == (ROOT / 'android-launcher/out/DriveHome-debug.apk').read_bytes()
    build_tools = Path(os.environ['BUILD_TOOLS'])
    with tempfile.TemporaryDirectory() as temp:
        path = Path(temp) / 'DriveHome.apk'; path.write_bytes(apk)
        cert = subprocess.check_output([str(build_tools / 'apksigner'), 'verify', '--verbose', '--min-sdk-version', '19', '--print-certs', str(path)], text=True)
        assert 'SHA-256 digest: ' + CERT in cert
        assert 'Verified using v1 scheme (JAR signing): true' in cert
        badging = subprocess.check_output([str(build_tools / 'aapt'), 'dump', 'badging', str(path)], text=True)
        assert "versionCode='24'" in badging and "versionName='" + VERSION + "'" in badging
        assert "sdkVersion:'19'" in badging
    with zipfile.ZipFile(io.BytesIO(apk)) as z:
        assert z.read('assets/kp-status.sh') == (ROOT / 'android-launcher/assets/kp-status.sh').read_bytes()
        blocker = 'assets/split-screen-blocker/hmgapi.gen5w-split-screen-blocker-1.3.0.zip'
        assert z.read(blocker) == (ROOT / 'android-launcher' / blocker).read_bytes()
        old = ROOT / 'releases/1.1.0-beta.8/DL3-DriveHome-1.0.99.8-NEMESIS.zip'
        with zipfile.ZipFile(old) as prev:
            with zipfile.ZipFile(io.BytesIO(prev.read('app/DriveHome.apk'))) as base:
                for name in base.namelist():
                    if name.startswith(('assets/', 'res/')):
                        assert z.read(name) == base.read(name), 'beta.8 asset changed: ' + name
    print('Final USB hashes, nested package equality, API19/v1 signature, certificate, versions, metadata limits and beta.8 assets: PASS')


if __name__ == '__main__': main()
