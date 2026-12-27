"""Match unique Russian localizations by series title and start year, preserving TVmaze IDs."""
import unicodedata,re,struct,json,sys
from pathlib import Path
data=Path(sys.argv[1])
assets=Path('app/src/main/assets')
def key(title,y):
 raw=unicodedata.normalize('NFKD',title.lower())
 return re.sub(r'[^a-z0-9а-я]+','',raw),int(y)
shows={}
for f in json.load(open(data/'base.json')):
 if f['id'].startswith('tv-') and f.get('year') and f['id'][3:].isdigit():
  shows[int(f['id'][3:])]=f['title'],f.get('year')
with (assets/'shows.bin').open('rb') as inp:
 def read(spec):return struct.unpack(spec,inp.read(struct.calcsize(spec)))
 def text():return inp.read(read('>H')[0]).decode()
 for i in range(read('>i')[0]):
  num,y,m,r,g=read('>iHHBB')
  for j in range(g):text()
  title=text()
  for _ in range(4):text()
  shows[num]=title,y
ru={}
for row in open(data/'ru.tsv'):
 k,n=row.rstrip().split('\t',1) if '\t' in row.rstrip() else ('','')
 if re.search('[А-Яа-я]',n) and len(n)<=160:ru.setdefault(k,n)
lookup={}
for line in open(data/'titles.tsv'):
 i,t,name,alt,_,y,_,m,g=line.rstrip().split('\t')
 if i not in ru or t not in ('tvSeries','tvMiniSeries'):continue
 for s in (name,alt):lookup.setdefault(key(s,y),set()).add(ru[i])
added={}
for num,(s,y) in shows.items():
 k=key(s,y)
 if len(k[0])<3 or re.search('[А-Яа-я]',s) or len(lookup.get(k,[]))!=1:continue
 added[num]=next(iter(lookup[k]))
with (assets/'extra/series.ru').open('wb') as out:
 out.write(struct.pack('>I',len(added)))
 for i,name in sorted(added.items()):
  b=''.join(c for c in name if 0<ord(c)<65536).encode()
  out.write(struct.pack('>IH',i,len(b))+b)
print('RU display names',len(added),[(num,added.get(num)) for num in [919,495,40,1505]])
