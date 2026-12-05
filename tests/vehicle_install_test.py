"""Run the actual NEMESIS hooks in a temporary staging tree and count property reads."""
from pathlib import Path
import json
import os
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
SHELL = os.environ.get('TEST_SHELL') or shutil.which('sh') or 'C:/Program Files/Git/bin/sh.exe'


def main():
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        stage = root / 'stage'
        stage.mkdir()
        db = root / 'packages.db'
        calls = root / 'calls'
        calls.touch()
        shell = Path(SHELL)
        prepare = (ROOT / 'package/scripts/identify-vehicle.sh').read_text()
        prepare = prepare.replace('db=/data/nemesis/packages.db', 'db="$TEST_ROOT/packages.db"')
        preserve = (ROOT / 'package/scripts/preserve-vehicle.sh').read_text()
        preserve = preserve.replace('stage=/data/local/tmp/nemesis/stage/kr.drive.home', 'stage="$TEST_ROOT/stage"')
        preserve = preserve.replace('prefs=/data/data/kr.drive.home/shared_prefs/home_ui.xml', 'prefs="$TEST_ROOT/home_ui.xml"')
        (stage / 'scripts').mkdir()
        (stage / 'scripts/identify-vehicle.sh').write_text(prepare)
        shutil.copyfile(ROOT / 'package/vehicle-map.txt', stage / 'vehicle-map.txt')
        probe = root / 'getprop'
        probe.write_bytes(b'#!/bin/sh\nprintf "read\\n" >> "$TEST_ROOT/calls"\nprintf "%s\\n" "$TEST_PRODUCT"\n')
        probe.chmod(0o755)
        env = dict(os.environ, PATH=str(root) + os.pathsep + os.environ['PATH'],
                   TEST_ROOT=root.as_posix(), TEST_PRODUCT='DL3HEV22.KOR.0000.V039.001.260902')
        def run(hook, cwd):
            # Android 4.4 mksh has no printf builtin or stock printf executable.
            hook = 'printf() { echo "printf: not found" >&2; return 127; };\n' + hook
            subprocess.run([str(shell), '-c', hook], cwd=cwd, env=env, check=True)
        def reads():
            return len(calls.read_text().splitlines())
        run(prepare, stage)
        assert reads() == 1 and (stage / 'vehicle').read_text().strip() == 'k5_dl3|dl3_2023_hev_a'
        run(prepare, stage)
        assert reads() == 1
        installed = root / 'old'
        installed.mkdir()
        (stage / 'vehicle').rename(installed / 'vehicle')
        db.write_text('kr.drive.home|DriveHome|0|application\n')
        run(preserve, installed)
        run(prepare, stage)
        assert reads() == 1 and (stage / 'vehicle').read_bytes() == (installed / 'vehicle').read_bytes()
        (root / 'home_ui.xml').write_text('<map>\n    <string name="wallpaper">forest-glass</string>\n</map>\n')
        run(preserve, installed)
        run(prepare, stage)
        assert reads() == 1 and (stage / 'vehicle').read_text().splitlines() == [
            'k5_dl3|dl3_2023_hev_a', 'forest-glass']
        (stage / 'vehicle').unlink()
        run(prepare, stage)
        assert reads() == 1 and (stage / 'vehicle').read_text().strip() == '|'
        db.write_text('')
        (stage / 'vehicle').unlink()
        env['TEST_PRODUCT'] = 'DL3.KOR.ccNC.001.002.260813'
        run(prepare, stage)
        assert reads() == 2 and (stage / 'vehicle').read_text().strip() == '|'
        run(prepare, stage)
        assert reads() == 2
        (stage / 'vehicle').unlink()
        official = json.loads((ROOT / 'docs/vehicle-catalog/official-kr-gen5w.json').read_text(encoding='utf-8'))
        defaults = dict(line.split('|', 1) for line in (stage / 'vehicle-map.txt').read_text().splitlines())
        for row in official:
            env['TEST_PRODUCT'] = row['software']
            run(prepare, stage)
            assert (stage / 'vehicle').read_text().strip() == defaults.get(row['software'].split('.')[0], '|'), row
            (stage / 'vehicle').unlink()
        assert reads() == 2 + len(official)
        probe.write_bytes(b'#!/bin/sh\nprintf "read\\n" >> "$TEST_ROOT/calls"\nexit 1\n')
        run(prepare, stage)
        run(prepare, stage)
        assert reads() == 3 + len(official) and (stage / 'vehicle').read_text().strip() == '|'
        print(f'PASS: {len(official)} official firmware rows, first install, retry, upgrade, legacy update and property failure')


if __name__ == '__main__':
    main()
