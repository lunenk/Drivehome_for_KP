"""공식 자료와 앱에 들어간 배경을 DriveHome 웹 홈 시안에서 함께 검수한다."""
import argparse
import shutil
import json
import os
from functools import partial
from html import escape
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from threading import Thread
from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / 'android-launcher/res/drawable-nodpi'


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('destination', type=Path)
    args = parser.parse_args()
    out = args.destination.resolve()
    out.mkdir(parents=True, exist_ok=True)
    catalog = json.loads((ROOT / 'android-launcher/assets/wallpapers.json').read_text(encoding='utf8'))
    sources = {s['model']: s for s in json.loads((ROOT / 'docs/vehicle-catalog/appearance-sources.json').read_text(encoding='utf8'))}

    images = out / 'images'
    images.mkdir(exist_ok=True)

    def figure(uri, label):
        return '<figure><a href="' + uri + '"><img loading="lazy" width="1280" height="456" src="' + uri + '" alt="' + escape(label) + '"></a><figcaption>' + escape(label) + '</figcaption></figure>'

    class Handler(SimpleHTTPRequestHandler):
        def log_message(self, *args):
            pass

    server = ThreadingHTTPServer(('127.0.0.1', 0), partial(Handler, directory=str(ROOT)))
    thread = Thread(target=server.serve_forever, daemon=True)
    thread.start()
    output = ['''<!doctype html><html lang="ko"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>DriveHome · 차종별 홈 화면</title><style>
*{box-sizing:border-box}body{margin:0 auto;padding:24px;max-width:1328px;background:#111b25;color:#e9f0f5;font:16px/1.5 system-ui,sans-serif}h1{font-size:32px}h2{margin:40px 0 10px;border-bottom:1px solid #536370}h3{margin:25px 0 0}p,figcaption{color:#c0cccf}figure{margin:0}img{display:block;width:100%;height:auto;border-radius:6px}figcaption{font-size:14px;padding:4px 0 8px}.pair{display:grid;gap:12px;grid-template-columns:repeat(2,minmax(0,1fr))}summary,a{color:#b8ddd9}summary{cursor:pointer;padding:8px 0}nav a{margin-right:14px}@media(max-width:760px){.pair{grid-template-columns:1fr}body{padding:14px}}</style>
<h1>DriveHome 차종별 홈 화면</h1><p>1280 × 456 · 같은 배경을 홈 화면과 원본으로 비교할 수 있습니다. 홈 화면은 DriveHome 웹 미리보기에서 렌더링했습니다.</p>''']
    total = 0
    try:
        with sync_playwright() as pw:
            browser = pw.chromium.launch(executable_path=os.environ.get('CHROMIUM_PATH'), headless=True)
            page = browser.new_page(viewport={'width': 1280, 'height': 456}, timezone_id='Asia/Seoul')
            page.clock.set_fixed_time('2026-12-03T09:41:00+09:00')
            page.goto('http://127.0.0.1:' + str(server.server_port) + '/index.html?preview=morning')
            page.evaluate('document.fonts.ready')
            for selector in ['#clock', '#greeting', '#projection-button', '#date']:
                assert page.locator(selector).is_visible(), selector
            output.append('<nav>' + ''.join('<a href="#' + b['id'] + '">' + escape(b['title']) + '</a>' for b in catalog['brands']) + '</nav>')
            for brand in catalog['brands']:
                output.append('<h2 id="' + brand['id'] + '">' + escape(brand['title']) + '</h2>')
                output.append('<nav aria-label="' + escape(brand['title']) + ' 차종">' +
                              ' '.join('<a href="#' + m['id'] + '">' + escape(m['title']) + '</a>' for m in brand['children']) + '</nav>')
                for model in brand['children']:
                    source = sources[model['id']]
                    cover = model['image']
                    output.extend(['<section id="' + escape(model['id']) + '"><h3>' + escape(model['title']) + '</h3><p>' +
                                   escape(source['edition'] + ' · 참고 자료 ' + source['printed']) + '</p>', figure('images/' + cover + '-home.jpg', model['title'] + ' · 대표 홈 화면'),
                                   '<details><summary>구동계·트림별 홈 화면과 원본</summary>'])
                    for v in model['children']:
                        variant_source = source.get('variantSources', {}).get(v['id'], {})
                        url = variant_source.get('catalog', source['catalog'])
                        pages = ', '.join(str(p) for p in source['pages'][v['id']])
                        caption = '외관 참고 자료' + (' · ' + pages + '쪽' if pages else '')
                        output.append('<h4>' + escape(v['title']) + '</h4><a href="' + escape(url, quote=True) +
                                      '">' + escape(caption) + '</a>')
                        for scene in v['children']:
                            key = scene['image']
                            name = 'wallpaper_' + key + '.webp'
                            shutil.copyfile(RES / name, images / (key + '.webp'))
                            page.evaluate("""async path => {
                                const img = new Image(); img.src = path; await img.decode();
                                document.body.style.setProperty('--active-wallpaper', 'url("' + path + '")');
                                await new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)));
                            }""", '/android-launcher/res/drawable-nodpi/' + name)
                            page.screenshot(type='jpeg', quality=91, path=str(images / (key + '-home.jpg')))
                            label = model['title'] + ' · ' + v['title'] + ' · ' + scene['title']
                            output.extend(['<div class="pair">', figure('images/' + key + '-home.jpg', label + ' · 홈 화면'),
                                           figure('images/' + key + '.webp', label + ' · 원본'), '</div>'])
                            total += 1
                    output.append('</details></section>')
            browser.close()
    finally:
        server.shutdown()
        server.server_close()
    output.append('</html>')
    (out / 'index.html').write_text(''.join(output), encoding='utf8')
    print(len(sources), '차종 ·', total, '배경 및 개별 홈 화면')


if __name__ == '__main__':
    main()
