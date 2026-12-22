"""Verify packaging boundaries, entry registration and a few critical manifest properties."""
import struct
import subprocess
import sys
from zipfile import ZipFile

apk = sys.argv[1]
with ZipFile(apk) as z:
    assert z.testzip() is None
    assert len(z.namelist()) == len(set(z.namelist()))
    assert [n for n in z.namelist() if n.endswith('.dex')] == ['classes.dex']
    assert z.getinfo('resources.arsc').compress_type == 0
    assert z.read('META-INF/xposed/scope.list').splitlines() == [b'system', b'com.android.systemui', b'com.android.launcher']
    assert z.read('META-INF/xposed/java_init.list').strip() == b'local.pma120.colorback.Entry'
    props = dict(s.split('=', 1) for s in z.read('META-INF/xposed/module.prop').decode().splitlines() if s)
    assert props['minApiVersion'] == '102' and props['staticScope'] == 'false'
    assert props['exceptionMode'] == 'protective'
    d = z.read('classes.dex')

def u(offset):
    return struct.unpack_from('<I', d, offset)[0]

classes = set()
for i in range(u(96)):
    type_id = u(u(100) + 32 * i)
    string_id = u(u(68) + 4 * type_id)
    pos = u(u(60) + 4 * string_id)
    while d[pos] & 128:
        pos += 1
    pos += 1
    classes.add(d[pos:d.index(b'\x00', pos)].decode())
# D8 may generate RecordTag to desugar a record from the service library.
assert all(c.startswith(('Llocal/pma120/colorback/', 'Lio/github/libxposed/service/'))
           or c == 'Lcom/android/tools/r8/RecordTag;' for c in classes)
assert 'Lio/github/libxposed/service/XposedProvider;' in classes
assert 'Llocal/pma120/colorback/Check;' not in classes
for name in ['Entry', 'Bridge', 'Home', 'Page', 'Policy', 'Probe', 'Direction', 'HomeRoute', 'InApp', 'InApp$ChatRelay', 'Reveal', 'Trace', 'ArrowHint', 'ArrowHint$ArrowView', 'SystemArrow', 'LauncherBlur', 'FolderMotion', 'HomeDim']:
    assert f'Llocal/pma120/colorback/{name};' in classes
manifest = subprocess.check_output(['aapt', 'dump', 'xmltree', apk, 'AndroidManifest.xml'], text=True)
assert 'E: uses-permission' not in manifest
assert 'android:enableOnBackInvokedCallback(0x0101066c)=(type 0x12)0x0' in manifest
assert 'local.pma120.colorback.XposedService' in manifest
assert 'android.intent.category.LAUNCHER' in manifest
assert '1.6.12' in manifest
assert 'E: receiver' not in manifest
print('APK verified: three suggested system scopes, optional app scopes; no permissions, tests or Xposed API stubs.')
