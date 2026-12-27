"""Create an alternate Android assets tree without the bundled demo videos."""
import json,sys,shutil
from pathlib import Path
src=Path('app/src/main/assets')
target=Path(sys.argv[1]);target.mkdir(parents=True,exist_ok=False)
for p in src.iterdir():
    if p.name in ('video','catalog.json'):continue
    if p.is_dir():shutil.copytree(p,target/p.name)
    else:shutil.copyfile(p,target/p.name)
catalog=json.loads((src/'catalog.json').read_text())
for film in catalog:
    for e in film.get("episodes",[]):
        if e['url'].startswith('asset:'):
            e['url']=e.pop('backup')
            assert e['url'].startswith("https://")
            if film.get('dub'):
                film['description']='Оригинал из сети. В плеере доступны русские субтитры и чтение голосом Android.'
                film['ru']=film['dub']=False
(target/'catalog.json').write_text(json.dumps(catalog,ensure_ascii=False,separators=(',',':')))
