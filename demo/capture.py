"""Capture the release UI on the workflow's disposable Android 13 emulator."""
import re
import subprocess as sp
import time
import xml.etree.ElementTree as ET
from pathlib import Path

def adb(*args):
    return sp.check_output(['adb', *map(str, args)], timeout=35)

def sh(*args):
    return adb('shell', *args).decode('utf-8').strip()

def tap(x, y):
    sh('input', 'tap', int(x), int(y))
    time.sleep(1)

def nodes():
    for attempt in range(3):
        try:
            sh('uiautomator', 'dump', '/sdcard/ui.xml')
            tree = ET.fromstring(adb('exec-out', 'cat', '/sdcard/ui.xml'))
            break
        except (ET.ParseError, sp.SubprocessError):
            time.sleep(1)
    else:
        return []
    return [(n.get('text') or n.get('content-desc'), list(map(int, re.findall(r'\d+', n.get('bounds')))))
            for n in tree.iter('node') if n.get('text') or n.get('content-desc')]

def click(label):
    for name, (x,y,r,b) in nodes():
        if name == label:
            tap((x+r)/2, (y+b)/2)
            return True
    print('Missing', label, flush=True)
    return False

def shot(name):
    time.sleep(1.3)
    print(name, nodes()[:24], flush=True)
    (out / (name+'.png')).write_bytes(adb('exec-out', 'screencap', '-p'))

if not adb('get-serialno').startswith(b'emulator-'):
    raise RuntimeError('This gallery is only for a disposable emulator.')
out = Path('docs/screens')
out.mkdir(exist_ok=True, parents=True)
folder = '/sdcard/Pictures/Atelier'
sh('mkdir', '-p', folder)
for photo in sorted(Path('demo/art').glob('*.jpg')):
    path = folder + '/' + photo.name
    adb('push', photo, path)
    sh('am','broadcast','-a','android.intent.action.MEDIA_SCANNER_SCAN_FILE','-d','file://'+path.replace(' ', '%20'))
time.sleep(5)
app = 'com.example.localgallery'
sh('am','start','-W','-n',app+'/.MainActivity')
time.sleep(7)
shot('start')
tiles = [(n,b) for n,b in nodes() if n.endswith('.jpg') and b[3]-b[1]>145]
if tiles:
    _, (x,y,r,b)=tiles[0]
    tap(r-56,y+52)
    tap(r-56,y+52)
    time.sleep(3.5)
shot('home')
if click('Tag'):
    shot('tags')
if click('相册'):
    shot('albums')
if click('首页'):
    time.sleep(1)
if click('打开侧栏'):
    shot('drawer')
    sh('input','keyevent',4)
    time.sleep(1)
click('首页')
tiles = [(n,b) for n,b in nodes() if n.endswith('.jpg') and b[3]-b[1]>100]
if tiles:
    _, (x,y,r,b)=tiles[0]
    tap(x+(r-x)*.35,(y+b)/2)
else:
    tap(115,1070)
time.sleep(2)
for i in range(6):
    if any('portrait' in n or 'violin' in n or 'lighthouse' in n for n,b in nodes()): break
    sh('input','swipe',685,835,65,835,330)
    time.sleep(.8)
shot('viewer')
if click('打开操作'):
    shot('actions')
    click('收起操作')
sh('input','swipe',385,1190,385,690,380)
shot('add-tag')
if not click('收起标签'):
    sh('input','keyevent',4)
time.sleep(1)
if click('图片分析'):
    shot('analysis')
    if click('方体'):
        if not any('取消拖框' in n for n,b in nodes()):
            click('添加方体')
        sh('input','swipe',216,550,577,1030,590)
        shot('box')
