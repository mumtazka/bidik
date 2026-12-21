"""Isolated ablation. Additional unlabeled scenes only fit the shared patch encoder."""
from pathlib import Path
import hashlib,json,os,shutil,subprocess,sys,tempfile
from collections import Counter

root=Path.cwd()
manifest=Path(sys.argv[1]).resolve()
rows=json.loads(manifest.read_text())
assert len(rows)>=1 and len({r['observation'] for r in rows})==len(rows)
assert len({r['sha256'] for r in rows})==len(rows)
print('manifest',hashlib.sha256(manifest.read_bytes()).hexdigest(),flush=True)
with tempfile.TemporaryDirectory() as tmp:
    os.chdir(tmp)
    for d in ['models/v2','app/src/vision/assets','target/release']:
        Path(d).mkdir(parents=True,exist_ok=True)
    shutil.copytree(root/'tools',Path('tools'),ignore=shutil.ignore_patterns('__pycache__'))
    for f in ['models/photos.json','models/extra.json','models/v2/README.md','models/v2/holdout.json','target/release/frame-cli']:
        Path(f).symlink_to(root/f)
    shutil.copytree(root/'models/cc0','models/cc0')
    for f in (root/'app/src/vision/assets').iterdir():
        shutil.copy2(f,'app/src/vision/assets')
    for r in rows:
        assert r['license']=='cc0' and r['license_url']=='https://creativecommons.org/publicdomain/zero/1.0/'
        name=str(int(r['id']))+'.jpg'
        path=manifest.parent/'candidates'/name
        assert hashlib.sha256(path.read_bytes()).hexdigest()==r['sha256']
        (Path('models/cc0')/name).symlink_to(path)
    print('extension training only',len(rows),Counter(r['taxon'] for r in rows),flush=True)
    Path('target/unlabeled.json').write_text(json.dumps([dict(id=r['id'],split='train') for r in rows]))
    for script in ['data','train','export','evaluate']:
        subprocess.run([sys.executable,'tools/vision/'+script+'.py']+(["--expanded"] if script=="data" else []),check=True)
    from zipfile import ZipFile, ZIP_DEFLATED
    artifact=root/'target/expanded-encoder.zip'
    shutil.copy2('target/Bidik-Vision-V2.zip',artifact)
    with ZipFile(artifact,'a',compression=ZIP_DEFLATED) as z:
        z.write(manifest,'encoder-extension.json')
        z.writestr('EXPERIMENT.txt','Research only. Encoder PCA fitted to 44 CC0 training scenes plus the unlabeled CC0 extension. Ranking labels from 44 scenes. Not the APK model.\n')
