from pathlib import Path
import urllib.request
import zipfile
import os

install_dir = Path('C:/Temp/installers')
install_dir.mkdir(parents=True, exist_ok=True)

files = [
    ('node', 'https://nodejs.org/dist/v18.20.8/node-v18.20.8-win-x64.zip'),
    ('android', 'https://dl.google.com/android/repository/commandlinetools-win-9477386_latest.zip'),
]


def download_file(url: str, dest: Path) -> None:
    print(f'DOWNLOADING {url} -> {dest}')
    urllib.request.urlretrieve(url, dest)
    print(f'DOWNLOADED {dest}')


def is_valid_zip(path: Path) -> bool:
    return path.exists() and zipfile.is_zipfile(path)


for name, url in files:
    dest = install_dir / Path(url).name
    if dest.exists():
        if is_valid_zip(dest):
            print(f'SKIP {name}: valid archive already present at {dest}')
            continue
        print(f'INVALID {name}: removing corrupt file {dest}')
        dest.unlink()
    download_file(url, dest)

node_zip = install_dir / 'node-v18.20.8-win-x64.zip'
android_zip = install_dir / 'commandlinetools-win-9477386_latest.zip'
node_dest = Path('C:/Temp/node')
android_dest = Path('C:/Temp/android-sdk/cmdline-tools/latest')

for src, dst, label in [
    (node_zip, node_dest, 'node'),
    (android_zip, android_dest, 'android tools'),
]:
    if not src.exists():
        print(f'MISSING {label} zip at {src}')
        continue
    if not is_valid_zip(src):
        print(f'ERROR: {src} is not a valid zip archive')
        continue
    print(f'EXTRACTING {label} from {src} to {dst}')
    if dst.exists():
        print(f'REMOVING existing destination {dst}')
        for child in dst.rglob('*'):
            if child.is_file():
                child.unlink()
            elif child.is_dir():
                try:
                    child.rmdir()
                except OSError:
                    pass
    dst.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(src, 'r') as z:
        z.extractall(dst)
    print(f'EXTRACTED {label} to {dst}')

print('DONE')
