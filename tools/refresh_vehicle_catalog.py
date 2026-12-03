"""Refresh the Korean Gen5W firmware rows. Preserve rowspan-carried names and device aliases."""
import json
from html.parser import HTMLParser
from pathlib import Path
from urllib.request import urlopen

ROOT = Path(__file__).resolve().parents[1]


class FirmwareTable(HTMLParser):
    def __init__(self):
        super().__init__()
        self.rows = []
        self.label = ''
        self.row = {}
        self.field = ''

    def handle_starttag(self, tag, attrs):
        if tag == 'tbody':
            self.label = ''
        elif tag == 'tr':
            self.row = {}
        elif tag == 'td':
            classes = dict(attrs).get('class', '').split()
            self.field = next((c for c in ('car-name', 'sw-ver', 'mdl-name') if c in classes), '')
            if self.field:
                self.row[self.field] = ''

    def handle_data(self, text):
        if self.field:
            self.row[self.field] += text

    def handle_endtag(self, tag):
        if tag == 'td':
            self.field = ''
        elif tag == 'tr':
            self.label = self.row.get('car-name', self.label).strip()
            if '5W세대' in self.label and self.row.get('sw-ver', '').strip():
                self.rows.append((self.label, self.row['sw-ver'].strip(), self.row.get('mdl-name', '').strip()))


def main():
    rows = []
    for brand in ('hyundai', 'kia'):
        url = 'https://update.' + brand + '.com/KR/KO/updateNoticeView/software-version'
        parser = FirmwareTable()
        with urlopen(url, timeout=30) as response:
            parser.feed(response.read().decode('utf-8'))
        if not parser.rows:
            raise ValueError('Empty official vehicle table: ' + url)
        for vehicle, software, device in parser.rows:
            rows.append(dict(brand=brand, vehicle=vehicle, software=software, device=device, source=url))
    dest = ROOT / 'docs/vehicle-catalog/official-kr-gen5w.json'
    dest.write_bytes((json.dumps(rows, ensure_ascii=False, indent=2) + '\n').encode())
    print('Gen5W firmware rows:', len(rows))


if __name__ == '__main__':
    main()
