"""차종표, 설치 식별자, 메뉴 및 실제 WebP 리소스의 관계를 검사한다."""
import json
import hashlib
from pathlib import Path
from struct import unpack_from

ROOT = Path(__file__).resolve().parents[1]
EVIDENCE = ROOT / 'docs/vehicle-catalog'


def check_image_reviews(folder, evidence):
    review_bytes = (evidence / 'review-status.json').read_bytes()
    review = json.loads(review_bytes)
    expected = {**review.get('reviewedWallpaperSha256', {}), **review['approvedWallpaperSha256']}
    corrections = json.loads((evidence / 'corrections-20261204.json').read_text(encoding='utf-8'))
    assert hashlib.sha256(review_bytes.replace(b'\r\n', b'\n')).hexdigest() == corrections['originalApprovalRecordLfSha256'], '원본 승인 기록 변경'
    seen = set()
    for item in corrections['images']:
        key = item['id']
        assert key in expected and key not in seen, '알 수 없거나 중복된 교정 ID: ' + key
        seen.add(key)
        assert item['originalSha256'] == expected[key], '교정 원본 불일치: ' + key
        expected[key] = item['correctedSha256']
        thumb = folder / ('wallpaper_' + key + '_thumb.webp')
        assert hashlib.sha256(thumb.read_bytes()).hexdigest() == item['thumbnailSha256'], '교정 썸네일 불일치: ' + key
    for key, digest in expected.items():
        image = folder / ('wallpaper_' + key + '.webp')
        assert hashlib.sha256(image.read_bytes()).hexdigest() == digest, '검수 이미지 불일치: ' + key


def dimensions(file):
    data = file.read_bytes()[:32]
    if data[:4] != b'RIFF' or data[8:12] != b'WEBP':
        raise ValueError(file)
    if data[12:16] == b'VP8 ' and data[23:26] == b'\x9d\x01\x2a':
        return unpack_from('<HH', data, 26)
    if data[12:16] == b'VP8X':
        return tuple(int.from_bytes(data[i:i + 3], 'little') + 1 for i in (24, 27))
    if data[12:16] == b'VP8L' and data[20] == 47:
        size, = unpack_from('<I', data, 21)
        return (size & 16383) + 1, ((size >> 14) & 16383) + 1
    raise ValueError(file)


def check():
    def load(path):
        return json.loads(path.read_text(encoding='utf-8'))

    catalog = load(ROOT / 'android-launcher/assets/wallpapers.json')
    evidence = {s['model']: s for s in load(EVIDENCE / 'appearance-sources.json')}
    folder = ROOT / 'android-launcher/res/drawable-nodpi'
    models = {}
    owners = {}
    ids = set()

    def add(node):
        key = node['id']
        if key in ids:
            raise ValueError('중복 메뉴 ID ' + key)
        ids.add(key)

    for brand in catalog['brands']:
        add(brand)
        assert dimensions(folder / ('wallpaper_' + brand['image'] + '_thumb.webp')) == (240, 86)
        titles = [m['title'].casefold() for m in brand['children']]
        assert titles == sorted(titles), brand['id']
        for model in brand['children']:
            add(model)
            key = model['id']
            models[key] = brand['id']
            variants = model['children']
            assert set(evidence[key]['pages']) == {v['id'] for v in variants}, key
            for variant in variants:
                add(variant)
                pictures = variant['children']
                assert [p['id'] for p in pictures] == [variant['id'] + '_' + scene for scene in 'abc'], variant
                for picture in pictures:
                    add(picture)
                    image = picture['image']
                    assert picture['id'] == image, picture
                    owners[image] = key
                    for suffix, size in [('', (1280, 456)), ('_thumb', (240, 86))]:
                        assert dimensions(folder / ('wallpaper_' + image + suffix + '.webp')) == size, image
                assert variant['image'] in {p['id'] for p in pictures}, variant
            assert owners.get(model['image']) == key, key
    defaults = {p['image'].replace('-', '_') for p in catalog['defaults']['children']}
    expected = {'wallpaper_' + key + suffix + '.webp' for key in owners.keys() | defaults for suffix in ('', '_thumb')}
    expected.update('wallpaper_' + brand['image'] + '_thumb.webp' for brand in catalog['brands'])
    actual = {p.name for p in folder.glob('wallpaper_*.webp')}
    assert actual == expected, sorted(actual.symmetric_difference(expected))
    assert set(evidence) == set(models)
    mapped = {}
    for line in (ROOT / 'package/vehicle-map.txt').read_text().splitlines():
        code, model, image = line.split('|')
        assert code not in mapped and owners[image] == model and image.endswith('_a'), line
        mapped[code] = model
    rows = load(EVIDENCE / 'official-kr-gen5w.json')
    excluded = set(load(EVIDENCE / 'review-status.json')['excludedCommercialProducts'])
    assert not excluded.intersection(mapped), '상용 모델이 설치 매핑에 남아 있습니다'
    rows = [row for row in rows if row['software'].split('.')[0] not in excluded]
    missing = []
    for row in rows:
        code = row['software'].split('.')[0]
        if code not in mapped:
            missing.append(code)
        else:
            assert models[mapped[code]] == row['brand'], row
    check_image_reviews(folder, EVIDENCE)
    print(f"차종 {len(models)}개, 차량 배경 {len(owners)}장, 공식 펌웨어 행 {len(rows)-len(missing)}/{len(rows)} 연결 · 승인/교정 해시 일치")
    return sorted(set(missing))


if __name__ == '__main__':
    missing = check()
    if missing:
        raise SystemExit('외관 제작 또는 연결 대기: ' + ', '.join(missing))
