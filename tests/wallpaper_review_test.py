"""교정 이력이 승인 원본·본 이미지·썸네일의 변조를 거부하는지 확인한다."""
import hashlib
import json
from pathlib import Path
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'tools'))
from check_vehicle_catalog import check_image_reviews


class ReviewTest(unittest.TestCase):
    def test_review_chain(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            digest = lambda data: hashlib.sha256(data).hexdigest()
            review = json.dumps({'approvedWallpaperSha256': {'car_a': digest(b'original')}}, indent=2).encode()
            record = {'id': 'car_a', 'originalSha256': digest(b'original'),
                      'correctedSha256': digest(b'corrected'), 'thumbnailSha256': digest(b'thumb')}
            manifest = {'originalApprovalRecordLfSha256': digest(review), 'images': [record]}

            def reset():
                (root / 'review-status.json').write_bytes(review)
                (root / 'corrections-20261204.json').write_text(json.dumps(manifest), encoding='utf-8')
                (root / 'wallpaper_car_a.webp').write_bytes(b'corrected')
                (root / 'wallpaper_car_a_thumb.webp').write_bytes(b'thumb')

            reset()
            check_image_reviews(root, root)
            (root / 'review-status.json').write_bytes(review.replace(b'\n', b'\r\n'))
            check_image_reviews(root, root)
            for name in ('review-status.json', 'wallpaper_car_a.webp', 'wallpaper_car_a_thumb.webp'):
                with self.subTest(file=name):
                    reset()
                    with (root / name).open('ab') as file:
                        file.write(b' ')
                    with self.assertRaises(AssertionError):
                        check_image_reviews(root, root)
            reset()
            record['originalSha256'] = digest(b'wrong-original')
            (root / 'corrections-20261204.json').write_text(json.dumps(manifest), encoding='utf-8')
            with self.assertRaises(AssertionError):
                check_image_reviews(root, root)


if __name__ == '__main__':
    unittest.main()
