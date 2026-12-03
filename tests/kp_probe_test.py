#!/usr/bin/env python3
"""Run the actual read-only KP adapter against boot/process/USB fixtures."""
import hashlib
import os
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
BB = os.environ.get('TEST_BUSYBOX', '/usr/bin/busybox')
SHELL = os.environ.get('TEST_SHELL', '/bin/sh')
checks = 0
with tempfile.TemporaryDirectory() as temp:
    root = Path(temp)
    app, work, backup, proc, usb = [root / s for s in ('app', 'work', 'backup', 'proc', 'usb')]
    for p in (app, work, backup, proc / 'sys/kernel/random', proc / '77', proc / 'net', usb):
        p.mkdir(parents=True, exist_ok=True)
    hint = root / 'hint'
    processes = root / 'ps'
    wrapper = root / 'busybox'
    wrapper.write_text('#!/bin/sh\nif [ "$1" = ps ]; then cat "$TEST_PS"; else exec "$TEST_BUSYBOX" "$@"; fi\n')
    wrapper.chmod(0o755)
    (proc / 'sys/kernel/random/boot_id').write_text('boot-a\n')
    (proc / 'uptime').write_text('100.99 20.0\n')
    (work / 'svc.start').write_text('boot-a 1\n')
    (work / 'dongle.state').write_text('ok tcc897x\n')
    (work / 'dnsmasq.pid').write_text('77 boot-a\n')
    (proc / '77/stat').write_text('77 (dnsmasq) S rest\n')
    (backup / 'dongle.on').touch()
    hint.write_text('boot=boot-a\naa=ok\naa_ready=1\n')
    (proc / 'net/tcp').write_text('0: 0100A8C0:1B58 0200A8C0:C351 01 rest\n')
    interface = usb / '1-1:1.0'; interface.mkdir()
    (interface / 'driver').symlink_to('/sys/bus/usb/drivers/rtl8851bu')
    good_ps = f'1 S /system/bin/sh {app}/svc/hotspot.sh\n2 S /system/bin/hostapd /data/misc/wifi/hostapd-kp.conf\n'
    processes.write_text(good_ps)
    env = dict(os.environ, KP_APP=str(app), KP_WORK=str(work), KP_BACKUP=str(backup), KP_PROC=str(proc),
               KP_USB=str(usb), KP_HINT=str(hint), KP_BB=str(wrapper), TEST_PS=str(processes), TEST_BUSYBOX=BB)
    def tree():
        return {str(p.relative_to(root)): (os.readlink(p) if p.is_symlink() else hashlib.sha256(p.read_bytes()).hexdigest())
                for p in root.rglob('*') if p.is_symlink() or p.is_file()}
    def run(**expected):
        global checks
        before = tree()
        result = subprocess.run([SHELL, str(ROOT / 'android-launcher/assets/kp-status.sh')], env=env, capture_output=True, text=True, timeout=5)
        assert result.returncode == 0, result.stderr
        actual = dict(line.split('=', 1) for line in result.stdout.splitlines())
        for key, value in expected.items():
            assert actual.get(key) == value, (key, value, actual)
        assert before == tree(), 'probe wrote to KP fixtures'
        checks += 1
    run(service='yes', ap='yes', dhcp='yes', aa='yes', cp='yes', bound='yes', complete='yes')
    # Dead/zombie processes and a command merely mentioning hostapd are not AP health.
    processes.write_text(f'1 Z /system/bin/sh {app}/svc/hotspot.sh\n2 Z hostapd /data/misc/wifi/hostapd-kp.conf\n3 S logcat hostapd /data/misc/wifi/hostapd-kp.conf\n')
    (proc / '77/stat').write_text('77 (dnsmasq) Z rest\n')
    run(service='no', ap='no', dhcp='no')
    processes.write_text(good_ps)
    (proc / '77/stat').write_text('77 (dnsmasq) S rest\n')
    (proc / 'net/tcp').write_text('0: 0100A8C0:1B58 00000000:0000 0A rest\n')
    run(cp=None)
    hint.write_text('boot=old-boot\naa=ok\n')
    (work / 'dnsmasq.pid').write_text('77 old-boot\n')
    run(aa=None, dhcp='no')
    (work / 'svc.start').write_text('old-boot 1\n')
    (work / 'dg.plugagain').write_text('old-boot\n')
    run(dongle='bootwait', replug=None)
    (work / 'svc.start').write_text('boot-a 1\n')
    (work / 'dg.plugagain').write_text('boot-a\n')
    run(replug='yes', present='yes')
    (interface / 'driver').unlink()
    run(bound='no', present='no', replug='yes')
    # An unbound supported VID:PID is still present: ask to remove before asking to insert.
    dev = usb / '1-1'; dev.mkdir()
    (dev / 'idVendor').write_text('0bda\n'); (dev / 'idProduct').write_text('b812\n')
    run(bound='no', present='yes')
    (work / 'dg.ladder').write_text('boot-a run\n')
    run(recovering='yes')
    (backup / 'dongle.on').unlink()
    run(enabled='no')
print(f'{checks} read-only KP shell fixtures passed ({SHELL})')
