# Aktarıcı · © 2026 Ege Ertekin · GPL-3.0
"""APK derler: Gradle yok, sadece Android SDK + Android Studio'nun Java'si. Kullanim: python build.py"""
import os, shutil, subprocess, sys, tempfile, zipfile, glob
os.chdir(os.path.dirname(os.path.abspath(__file__)))
SDK = os.path.join(os.environ['LOCALAPPDATA'], 'Android', 'Sdk')
BT, JAR = os.path.join(SDK, 'build-tools', '36.1.0'), os.path.join(SDK, 'platforms', 'android-36.1', 'android.jar')
JB = r'C:\Program Files\Android\Android Studio\jbr\bin'
OUT = os.path.join(tempfile.gettempdir(), 'tv_aktarici_build')
shutil.rmtree(OUT, ignore_errors=True); os.makedirs(OUT + '/cls')
def run(*a):
    r = subprocess.run(a, capture_output=True, text=True, encoding='utf-8', errors='replace')
    if r.stdout.strip() or r.returncode: print(r.stdout)
    if r.stderr.strip(): print(r.stderr)
    if r.returncode: sys.exit(f'HATA: {os.path.basename(a[0])}')
j = lambda n: os.path.join(JB, n + '.exe'); o = lambda n: os.path.join(OUT, n)
run(os.path.join(BT, 'aapt2.exe'), 'compile', '--dir', 'res', '-o', o('res.zip'))
run(os.path.join(BT, 'aapt2.exe'), 'link', '-I', JAR, '--manifest', 'AndroidManifest.xml', '-A', 'assets', '--java', o('gen'), '-o', o('a.apk'), o('res.zip'))
run(j('javac'), '-encoding', 'UTF-8', '-nowarn', '--release', '8', '-Xlint:-options', '-cp', JAR, '-d', o('cls'), *glob.glob('src/tv/aktarici/*.java'), *glob.glob(o('gen') + '/**/*.java', recursive=True))
run(j('java'), '-cp', os.path.join(BT, 'lib', 'd8.jar'), 'com.android.tools.r8.D8', '--release', '--min-api', '23', '--lib', JAR, '--output', OUT, *glob.glob(o('cls') + '/**/*.class', recursive=True))
with zipfile.ZipFile(o('a.apk'), 'a', zipfile.ZIP_DEFLATED) as z: z.write(o('classes.dex'), 'classes.dex')
run(os.path.join(BT, 'zipalign.exe'), '-f', '4', o('a.apk'), o('b.apk'))
if not os.path.exists('imza.keystore'):  # guncelleme icin hep ayni imza gerekir, silmeyin
    run(j('keytool'), '-genkeypair', '-keystore', 'imza.keystore', '-storepass', 'android', '-keypass', 'android', '-alias', 'k', '-keyalg', 'RSA', '-keysize', '2048', '-validity', '10000', '-dname', 'CN=TV Aktarici')
run(j('java'), '-jar', os.path.join(BT, 'lib', 'apksigner.jar'), 'sign', '--ks', 'imza.keystore', '--ks-pass', 'pass:android', '--out', 'Aktarici.apk', o('b.apk'))
run(j('java'), '-jar', os.path.join(BT, 'lib', 'apksigner.jar'), 'verify', 'Aktarici.apk')
for f in glob.glob('*.idsig'): os.remove(f)
print('Aktarici.apk', os.path.getsize('Aktarici.apk') // 1024, 'KB')
