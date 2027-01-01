#!/usr/bin/env python3
"""가상 폰에 APK를 설치해 실행, 화면 꺼짐 알람, 자동 업데이트를 시험한다."""
import os, re, subprocess, sys, time
SDK = os.environ['ANDROID_HOME']; PKG = 'io.github.todayplus.bogle'; IMG = 'system-images;android-34;google_apis;x86_64'
apk = sys.argv[1]; want = int(sys.argv[3]) if len(sys.argv) > 3 else 0; silent = '--silent' in sys.argv
os.environ['ANDROID_AVD_HOME'] = os.path.expanduser('~/avd'); os.makedirs(os.environ['ANDROID_AVD_HOME'], exist_ok=True)
ADB = SDK + '/platform-tools/adb'; os.makedirs('shots', exist_ok=True)

def sh(*a, check=False, t=120):
    r = subprocess.run(a, capture_output=True, text=True, timeout=t, errors='replace')
    if check and r.returncode: sys.exit(f'{a}\n{r.stdout}{r.stderr}')
    return r.stdout + r.stderr
def adb(*a, **k): return sh(ADB, *a, **k)
def shot(n):
    with open(f'shots/{n}.png', 'wb') as f: subprocess.run([ADB, 'exec-out', 'screencap', '-p'], stdout=f, timeout=60)
def fail(m):
    shot('fail'); print('실패:', m); print(adb('logcat', '-d', '-s', 'BogleUpdate:V', 'AndroidRuntime:E', 'PackageInstallerSession:V')[-6000:]); sys.exit(1)
def dump():
    adb('shell', 'uiautomator', 'dump', '/sdcard/u.xml'); return adb('shell', 'cat', '/sdcard/u.xml')
def tap(pattern, tries=20):
    for _ in range(tries):
        x = dump()
        for n in re.findall(r'<node [^>]*>', x):
            s = ' '.join(re.findall(r'(?:text|content-desc)="([^"]*)"', n)).strip()
            if re.fullmatch(pattern, s):
                a = list(map(int, re.findall(r'\d+', re.search(r'bounds="([^"]*)"', n)[1])))
                adb('shell', 'input', 'tap', str((a[0] + a[2]) // 2), str((a[1] + a[3]) // 2)); return s
        time.sleep(2)
    print(re.findall(r'(?:text|content-desc)="([^"]+)"', x)); fail('화면에서 찾지 못함: ' + pattern)
def version():
    m = re.search(r'versionCode=(\d+)', adb('shell', 'dumpsys', 'package', PKG)); return int(m[1]) if m else 0

if 'emulator-' not in adb('devices'):
    tools = SDK + '/cmdline-tools/latest/bin/'
    subprocess.run(f'yes | {tools}sdkmanager "{IMG}" emulator platform-tools > /dev/null', shell=True, check=True)
    subprocess.run(f'echo no | {tools}avdmanager create avd -n t -k "{IMG}" -d pixel_6 --force', shell=True, check=True)
    subprocess.Popen([SDK + '/emulator/emulator', '-avd', 't', '-no-window', '-no-audio', '-no-boot-anim', '-no-snapshot', '-gpu', 'swiftshader_indirect', '-memory', '4096'], stdout=open('emu.log', 'w'), stderr=subprocess.STDOUT, start_new_session=True)
    try: adb('wait-for-device', t=180)
    except subprocess.TimeoutExpired: sys.exit('가상 폰이 시작하지 않음\n' + open('emu.log').read()[-4000:])
    for _ in range(150):
        if adb('shell', 'getprop', 'sys.boot_completed').strip() == '1': break
        time.sleep(2)
    else: sys.exit('가상 폰이 켜지지 않음')
    time.sleep(15); adb('shell', 'settings', 'put', 'global', 'window_animation_scale', '0')
if not silent: adb('uninstall', PKG)
print(adb('install', *(['-r', '-d', '-i', PKG] if silent else []), apk, check=True, t=300).strip()); adb('logcat', '-c')
adb('shell', 'pm', 'grant', PKG, 'android.permission.POST_NOTIFICATIONS')
if want: adb('shell', 'appops', 'set', PKG, 'REQUEST_INSTALL_PACKAGES', 'allow')
adb('shell', 'am', 'start', '-W', '-n', PKG + '/.MainActivity'); time.sleep(12); shot('update-start' if want else 'start')
if 'FATAL EXCEPTION' in adb('logcat', '-d') or not adb('shell', 'pidof', PKG).strip(): fail('앱이 시작하다 멈춤')

def ulog(): return '\n'.join(l for l in adb('logcat', '-d', '-s', 'BogleUpdate:V').splitlines() if 'BogleUpdate' in l)
if want and silent:
    for _ in range(30):
        if 'fresh=true' in ulog(): break
        time.sleep(2)
    print('화면 자동 갱신', '성공' if 'page=true' in ulog() else '안 됨'); adb('shell', 'input', 'keyevent', 'HOME')
    for _ in range(20):
        time.sleep(3)
        if version() >= want: print('확인창 없는 업데이트 성공', version()); print(ulog()); sys.exit()
    fail(f'조용한 업데이트 안 됨: {version()}')
if want:
    print('설치된 버전', version()); tap('업데이트', 40); time.sleep(5); shot('update-confirm')
    for _ in range(8):
        if version() >= want: break
        x = dump()
        if re.search(r'text="(Update|Install|업데이트|설치)"', x): tap('Update|Install|업데이트|설치')
        time.sleep(5)
    time.sleep(5)
    if version() < want: fail(f'업데이트 안 됨: {version()}')
    print('업데이트 성공', version()); sys.exit()

tap('타이머'); time.sleep(2); tap('1분'); time.sleep(3); shot('running'); t0 = time.time()
print('예약된 알람', len(re.findall(PKG, adb('shell', 'dumpsys', 'alarm'))))
adb('shell', 'input', 'keyevent', 'HOME'); time.sleep(4); shot('home')
if '남은 시간' not in adb('shell', 'dumpsys', 'notification', '--noredact'): fail('남은 시간 알림이 없음')
adb('shell', 'input', 'keyevent', 'SLEEP'); adb('shell', 'dumpsys', 'deviceidle', 'force-idle')
time.sleep(max(0, 64 - (time.time() - t0))); ok = ''
for _ in range(10):
    ok = ('알림' if 'NotificationRecord' in (n := adb('shell', 'dumpsys', 'notification', '--noredact')) and '1분 완료' in n else '') or ('전체 화면' if PKG in adb('shell', 'dumpsys', 'activity', 'activities').split('ResumedActivity')[-1][:300] else '')
    if ok: break
    time.sleep(1)
shot('ring')
if not ok: fail('화면이 꺼진 상태에서 알람이 울리지 않음')
print(f'화면 꺼짐 알람 성공: {ok}, 시작 후 {time.time() - t0:.0f}초')
adb('shell', 'dumpsys', 'deviceidle', 'unforce'); adb('shell', 'input', 'keyevent', 'WAKEUP'); adb('shell', 'wm', 'dismiss-keyguard')
adb('shell', 'am', 'start', '-n', PKG + '/.MainActivity'); time.sleep(4); shot('ring-open'); tap('알람 끄기'); time.sleep(2)
if 'FATAL EXCEPTION' in adb('logcat', '-d'): fail('시험 중 앱이 멈춤')
print('시험 통과')
