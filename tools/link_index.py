"""Build small lookup buckets using the Wikidata P2603, P345, P8600 snapshot.
Run once, from the project root. The input TSV has TV/KP key, KP id,
IMDb id, Russian label, optional search aliases. Pairs are SPARQL XML."""
import struct,re,sys,collections,json,gzip
from pathlib import Path
assets=Path('app/src/main/assets')
folder=assets/'ids7'
folder.mkdir(exist_ok=True)
aliases={}
ru={}
with (assets/'extra/series.ru').open('rb') as f:
    def read(fmt):return struct.unpack(fmt,f.read(struct.calcsize(fmt)))
    for _ in range(read('>I')[0]):
        num,n=read('>IH')
        ru[num]=f.read(n).decode()
base=json.loads((assets/'catalog.json').read_text())
titles={x['id']:x['title'] for x in base}
byIMDB={};byKP={};out={}
def index(d,k,v):
    d[k]=v if d.get(k,v)==v else ''
for kp,tt in re.findall(r"<literal>([1-9][0-9]{0,8})</literal>\s*</binding>\s*<binding name=.imdb.>\s*<literal>(tt\d{5,10})</literal>",Path(sys.argv[2]).read_text()):
    index(byIMDB,tt,kp)
    index(byKP,kp,tt)
added=0
for row in Path(sys.argv[1]).read_text().splitlines():
    id,kp,tt,name,alt=row.split('\t')
    if id.startswith('tv-'):
        num=int(id[3:])
        current=ru.get(num,titles.get(id,''))
        if name and not re.search('[А-Яа-яЁё]',current):
            ru[num]=name;added+=1;current=name
        if name and name!=current:alt=(name+' '+alt).strip()
        if alt:aliases[id]=alt
        if kp:index(out,'series-'+kp,id)
    if id.startswith('kp-'):kp=id[3:]
    if kp or tt:out[id]=kp+'\t'+tt
# Only store mappings to IMDb records actually included in the personal index.
ids=set()
for p in (assets/'extra').glob('*.gz'):
    with gzip.open(p,'rt') as f:
        for row in f:ids.add(row.split('\t',1)[0])
for tt in ids:
    kp=byIMDB.get(tt)
    if kp and byKP[kp]==tt:out['imdb-'+tt]=kp+'\t'+tt
buckets=[[] for _ in range(128)]
for k,v in sorted(out.items()):
    if not v:continue
    h=0
    for c in k:h=(31*h+ord(c))%128
    buckets[h].append(k+'\t'+v+'\n')
for i,lines in enumerate(buckets):(folder/(str(i)+'.tsv')).write_text(''.join(lines))
(assets/'extra/aliases.tsv').write_text(''.join(k+'\t'+v+'\n' for k,v in sorted(aliases.items())))
with (assets/'extra/series.ru').open('wb') as f:
    f.write(struct.pack('>I',len(ru)))
    for i,s in sorted(ru.items()):
        b=''.join(c for c in s if 0<ord(c)<65536).encode()
        f.write(struct.pack('>IH',i,len(b))+b)
print('Russian titles',len(ru),'added',added,'aliases',len(aliases))
print('Number of indexed keys',collections.Counter(k.split('-')[0] for k in out if out[k] and out[k][0]!='\t'))
guide=json.loads((assets/'guide7.json').read_text())
cards={f['id']:f for f in base}
total=prev=0
for k,v in guide.items():
    old={(x['season'],x['ep']) for x in cards[k]['parts']}
    new=old|set(map(tuple,v))
    print(k,len(old),len(new))
    total+=len(new);prev+=len(old)
print('Guided episodes',total,'added',total-prev)
