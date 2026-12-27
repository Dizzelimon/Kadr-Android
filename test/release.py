"""Sanity checks on a signed side-by-side preview APK. Does not use any online video sites."""
from pathlib import Path
import sys,zipfile,struct,json,collections
root=Path(__file__).resolve().parents[1]
assets=root/'app/src/main/assets'
src=json.loads((assets/'catalog.json').read_text())
db={f['id']:f for f in src}
with zipfile.ZipFile(sys.argv[1]) as apk:
    assert apk.testzip() is None
    names=set(apk.namelist())
    assert sum(n.startswith("assets/video/") for n in names)==3
    assert 'classes.dex' in names
    assert not any(n.endswith(('.jks','.p12','.pem','.keystore','.env')) for n in names)
    reduced=json.loads(apk.read('assets/catalog.json'))
    assert len(reduced)==len(db)==len(src)
    for x in reduced:
        before=db[x['id']]
        if before.get('parts'):assert x['parts']==before['parts']
        for e in x.get('episodes',[]):
            if e['url'].startswith('asset:'):assert 'assets/'+e['url'][6:] in names
    def cnt(path):return struct.unpack('>I',apk.read('assets/'+path)[:4])[0]
    assert cnt('shows.bin')+cnt('films.bin')+len(db)==112638
    print("Main catalogue:",len(db)+cnt('films.bin')+cnt('shows.bin'))
    print("Built-in KP film IDs:",sum(1 for k in db if k.startswith("kp-"))+cnt('films.bin'))
    print("Russian title records:",cnt('extra/series.ru'))
    counts=collections.Counter()
    keys=set()
    for i in range(128):
        name='ids7/'+str(i)+'.tsv'
        b=apk.read('assets/'+name)
        assert b==(assets/name).read_bytes()
        for row in b.decode().splitlines():
            k,v,*extra=row.split('\t')
            h=0
            for ch in k:h=(h*31+ord(ch))%128
            assert h==i and k not in keys
            keys.add(k)
            if k.startswith('series-'):assert v.startswith('tv-')
            else:
                if v:assert v.isdigit() and 0<int(v)<=999999999
                if extra[0]:assert extra[0].startswith('tt')
                if v:counts[k.split('-')[0]]+=1
    print("KP matches by index:",dict(counts))
    assert counts['tv']==19757 and counts['imdb']==186736
    orig=total=0
    for k,rows in json.loads(apk.read('assets/guide7.json')).items():
        old={(p['season'],p['ep']) for p in db[k]['parts']}
        guide=old|set(map(tuple,rows))
        orig+=len(old);total+=len(guide)
        print(k,db[k]['title'],len(old),len(guide))
    assert total==1063 and total-orig==200
    print("OK: APK integrity, IDs, data and stable episode numbers.")
