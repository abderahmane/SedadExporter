#!/usr/bin/env python3
"""Check the real signed Exporter UI on a disposable Android 14 emulator."""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PACKAGE = 'mr.sedad.exporter'


def adb(*args):
    return subprocess.run(['adb', *args], check=True, timeout=40,
                          capture_output=True, text=True).stdout


def hierarchy():
    failure = None
    for _ in range(4):
        try:
            adb('shell', 'rm', '-f', '/sdcard/sedad-ui-smoke.xml')
            adb('shell', 'uiautomator', 'dump', '/sdcard/sedad-ui-smoke.xml')
            root = ET.fromstring(adb('exec-out', 'cat', '/sdcard/sedad-ui-smoke.xml'))
            if not any(n.get('package') == PACKAGE for n in root.iter('node')):
                raise ValueError('Exporter is not visible')
            return root
        except (subprocess.SubprocessError, ET.ParseError, ValueError) as e:
            failure = e
            time.sleep(1)
    raise RuntimeError('Unable to inspect Exporter in CI emulator') from failure


def own_nodes(root):
    return [n for n in root.iter('node') if n.get('package') == PACKAGE]


def contains(root, value):
    return any(value in n.get('text', '') for n in own_nodes(root))


def exact(root, value):
    return next((n for n in own_nodes(root) if n.get('text') == value), None)


def bounds(node):
    coords = [int(n) for n in re.findall(r'\d+', node.get('bounds', ''))]
    if len(coords) != 4 or coords[2] <= coords[0] or coords[3] <= coords[1]:
        raise RuntimeError('Invalid UI bounds')
    return coords


def tap(node):
    x1, y1, x2, y2 = bounds(node)
    adb('shell', 'input', 'tap', str((x1+x2)//2), str((y1+y2)//2))
    time.sleep(1)


def require(ok, message):
    if not ok:
        raise RuntimeError(message)


def assert_healthy(root):
    require(contains(root, 'Stockage : opérationnel'), 'Storage is not operational')
    require(not contains(root, 'Stockage indisponible'), 'Storage failure is displayed')
    require(contains(root, 'Transactions : 0'), 'Fresh database counter is not zero')


def find_button(label):
    for _ in range(5):
        root = hierarchy()
        node = exact(root, label)
        if node is not None:
            return node
        scroll = next((n for n in own_nodes(root)
                       if n.get('class') == 'android.widget.ScrollView'), None)
        require(scroll is not None, 'Exporter scroll view unavailable')
        x1, y1, x2, y2 = bounds(scroll)
        x, h = (x1+x2)//2, y2-y1
        adb('shell', 'input', 'swipe', str(x), str(y1+int(h*.8)),
            str(x), str(y1+int(h*.2)), '350')
        time.sleep(.5)
    raise RuntimeError(f'Exporter button not visible: {label}')


def run(full):
    require(any(adb('shell','getprop',prop).strip() == '1'
                for prop in ('ro.kernel.qemu','ro.boot.qemu')), 'Not an emulator')
    require(adb('shell','getprop','ro.build.version.sdk').strip() == '34', 'Not Android 14')
    assert_healthy(hierarchy())
    if full:
        tap(find_button('Diagnostic du stockage'))
        dialog = hierarchy()
        require(contains(dialog, 'lecture et intégrité contrôlées'), 'Storage diagnostic failed')
        adb('shell','input','keyevent','KEYCODE_BACK')
        time.sleep(.5)
        tap(find_button('Consulter les transactions'))
        require(contains(hierarchy(), 'Aucune transaction enregistrée.'), 'Empty history consultation failed')
        adb('shell','input','keyevent','KEYCODE_BACK')
    print('PASS: signed APK storage counters' + (', diagnostic and empty consultation' if full else ''))


if __name__ == '__main__':
    run('--full' in sys.argv)
