from pathlib import Path
import zipfile

paths = [
    Path('C:/Temp/installers/node-v18.20.8-win-x64.zip'),
    Path('C:/Temp/installers/commandlinetools-win-9477386_latest.zip'),
]

for path in paths:
    print('FILE:', path)
    print('EXISTS:', path.exists())
    if path.exists():
        print('SIZE:', path.stat().st_size)
        try:
            with zipfile.ZipFile(path, 'r') as z:
                print('VALID_ZIP: yes')
                print('FIRST_ENTRIES:', z.namelist()[:5])
        except zipfile.BadZipFile as exc:
            print('VALID_ZIP: no', exc)
        except Exception as exc:
            print('VALID_ZIP: error', exc)
    print('---')
