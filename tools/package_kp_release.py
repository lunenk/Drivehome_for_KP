#!/usr/bin/env python3
"""Codex: package KP variant using beta.8's installation contract and existing APK key."""
import hashlib
import io
import json
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
VERSION = '1.1.0'
RELEASE = ROOT / 'releases/1.1.0'
PREFIX = 'DriveHome-KP-' + VERSION


def main():
    from check_vehicle_catalog import check
    from package_release import rebuild
    pending = check()
    if pending:
        raise SystemExit('USB 제작 전 연결해야 할 공식 펌웨어: ' + ', '.join(pending))
    review = json.loads((ROOT / 'docs/vehicle-catalog/review-status.json').read_text(encoding='utf-8'))
    reviewed = {**review.get('reviewedWallpaperSha256', {}), **review['approvedWallpaperSha256']}
    catalog = json.loads((ROOT / 'android-launcher/assets/wallpapers.json').read_text(encoding='utf-8'))
    images = [scene['image'] for brand in catalog['brands'] for model in brand['children']
              for variant in model['children'] for scene in variant['children']]
    folder = ROOT / 'android-launcher/res/drawable-nodpi'
    waiting = [key for key in images if reviewed.get(key) != hashlib.sha256((folder / ('wallpaper_' + key + '.webp')).read_bytes()).hexdigest()]
    if waiting:
        raise SystemExit(f'USB 제작 보류 · 화면 검수 또는 원본 해시 확인 필요 {len(waiting)}장')
    apk = (ROOT / 'android-launcher/out/DriveHome-debug.apk').read_bytes()
    source = ROOT / 'releases/1.1.0-beta.8'
    template = (source / 'DL3-DriveHome-1.0.99.8-NEMESIS.zip').read_bytes()
    def change(name, data):
        if name == 'app/DriveHome.apk':
            return apk
        if name != 'NEMESIS.data':
            return data
        text = data.decode().replace('package-version=1.0.99.8', 'package-version=' + VERSION)
        lines = []
        for line in text.splitlines():
            if line.startswith('name='): line = 'name=드라이브 홈 for KP'
            if line.startswith('short-desc='): line = 'short-desc="KP용 드라이브 홈 · 차량별 배경"'
            if line.startswith('detailed-desc='): line = 'detailed-desc="KP 1.8.2 동글 AP와 폰 연결 상태를 표시합니다. 폰 프로젝션은 직접 눌러 실행합니다. 안전 안내는 성공 응답까지 재시도하며, 프로필 이름을 길게 누르면 CPU·메모리 실험실이 열립니다. 기존 Drivehome beta.8 기능을 유지합니다. 실차 미확인."'
            lines.append(line)
            if line == '[nemesis]':
                lines.extend(['preinstall=scripts/identify-vehicle.sh', 'preuninstall=scripts/preserve-vehicle.sh'])
        return ('\n'.join(lines) + '\n').encode()
    nemesis = rebuild(template, change)
    buffer = io.BytesIO(nemesis)
    with zipfile.ZipFile(buffer, 'a', zipfile.ZIP_DEFLATED) as package:
        for name in ('scripts/identify-vehicle.sh', 'scripts/preserve-vehicle.sh', 'vehicle-map.txt'):
            info = zipfile.ZipInfo(name)
            info.create_system = 3
            info.external_attr = (0o100755 if name.endswith('.sh') else 0o100644) << 16
            info.compress_type = zipfile.ZIP_DEFLATED
            package.writestr(info, (ROOT / 'package' / name).read_text(encoding='utf-8').encode())
    nemesis = buffer.getvalue()
    usb_template = (source / 'DL3-DriveHome-1.0.99.8-USB.zip').read_bytes()
    readme = '''Drive Home for KP 1.1.0 (Codex)

FAT32 USB 최상위에 압축을 풀고 NEMESIS에서 드라이브 홈을 업데이트하세요.
기존 Drivehome과 같은 앱 ID와 서명을 사용합니다. 차량 기록이 없는 구버전에서 업데이트하면 내 차량은 미확인으로 표시되며 제조사 메뉴에서 배경을 선택할 수 있습니다.
이 USB는 Drivehome만 설치합니다. Korea Projection 공식 1.8.2는 별도로 설치되어 있어야 합니다.
Drivehome 패키지: 1.1.0 / APK: 1.1.0 (versionCode 30)
Drivehome 설치 조건: NEMESIS >=1.17.1. KP 1.8.2 사용 조건: NEMESIS >=1.17.2, HMG-API >=1.1.0.
HMG-API나 KP 무선 모드를 제거/교체하지 않습니다. 실차 설치·재부팅 후 검증은 아직 하지 않았습니다.
'''
    usb = rebuild(usb_template, lambda n, b: nemesis if n == 'packages/kr.drive.home.zip' else readme.encode() if n.lower().endswith('.txt') else b)
    RELEASE.mkdir(exist_ok=True)
    files = {PREFIX + '-NEMESIS.zip': nemesis, PREFIX + '-USB.zip': usb}
    for name, data in files.items(): (RELEASE / name).write_bytes(data)
    (RELEASE / 'SHA256SUMS').write_text(''.join(f'{hashlib.sha256(data).hexdigest()}  {name}\n' for name, data in files.items()))
    print((RELEASE / 'SHA256SUMS').read_text(), end='')


if __name__ == '__main__': main()
