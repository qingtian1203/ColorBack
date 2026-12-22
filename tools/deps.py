"""Resolve the exact published libxposed 102 artifacts. No executable install scripts."""
from pathlib import Path
import hashlib
import io
import sys
import urllib.request
import zipfile

dest = Path(sys.argv[1])
artifacts = {
    'api': '423484a6e1807e7a423c4b88fcd8176d104318259d91791877fed88fe91479d0',
    'service': 'a665e4af4638924047f5d5cb610553e15bc2c0ea2ce64a27afb6dee257ff014c',
    'interface': '4e0b76d6050be1d3dc0d35525180ad7d9b60a47fd8d8fe1d18c2bdc840be9ddb',
}
for name, digest in artifacts.items():
    aar = dest / (name + '.aar')
    if not aar.exists():
        link = f'https://repo.maven.apache.org/maven2/io/github/libxposed/{name}/102.0.0/{name}-102.0.0.aar'
        with urllib.request.urlopen(link, timeout=40) as stream:
            data = stream.read()
    else:
        data = aar.read_bytes()
    if hashlib.sha256(data).hexdigest() != digest:
        raise SystemExit(f'Checksum mismatch: {name}')
    if not aar.exists():
        aar.write_bytes(data)
    with zipfile.ZipFile(io.BytesIO(data)) as z:
        jar = z.read('classes.jar')
    target = dest / (name + '.jar')
    if not target.exists() or target.read_bytes() != jar:
        target.write_bytes(jar)
