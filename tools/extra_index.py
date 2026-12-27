"""Build personal search shards from IMDb non-commercial TSV extracts (not part of cloud packs)."""
from pathlib import Path
import gzip,sys,collections,unicodedata,re,zlib
data=Path(sys.argv[1]);out=Path('app/src/main/assets/extra');out.mkdir(exist_ok=True)
def norm(s):
 s=unicodedata.normalize('NFKD',s.lower())
 return re.sub('[^\\w]+',' ',''.join(c for c in s if unicodedata.category(c)[0]!='M').replace('_',' ')).strip()
ru={}
for row in open(data/'ru.tsv'):
 key,name=row.strip().split('\t',1) if '\t' in row.strip() else ('','')
 if re.search('[а-яА-Я]',name):ru.setdefault(key,name)
rating={}
for row in gzip.open(data/'title.ratings.gz','rt'):
 i,r,n=row.strip().split('\t')
 if n.isdigit():rating[i]=(float(r),int(n))
buckets=collections.defaultdict(list)
n=0;rus=0
for line in open(data/'titles.tsv'):
 i,t,name,alt,_,y,_,m,g=line.rstrip().split('\t')
 rate,votes=rating.get(i,(0,0))
 if int(y)>2026 or 'Adult' in g or t=='video' and votes<150:continue
 if i not in ru and votes<5:continue
 if re.search(r'(?i)\b(porn|xxx|hentai|erotica)\b',name):continue
 series=t in ('tvSeries','tvMiniSeries')
 if (not series and m.isdigit() and int(m)<40) or rate and rate<4 and votes>20:continue
 title=ru.get(i,name)
 a=next((x for x in (alt,name) if x!=title and x!='\\N'),'')
 if len(title)>180 or len(a)>180:continue
 raw='\t'.join([i,title,a,y,m if m.isdigit() else '0',str(rate),str(int(series)),g,norm(title),norm(a)])+'\n'
 groups={zlib.crc32(q[:2].encode())%1024 for q in (norm(x) for x in [title,a]) if len(q)>=2}
 if not groups:continue
 for j in groups:buckets[j].append((int(i in ru),votes,raw))
 n+=1;rus+=int(i in ru)
for j,b in buckets.items():
 (out/('%d.gz'%j)).write_bytes(gzip.compress(''.join(x[-1] for x in sorted(b,reverse=True)).encode(),6,mtime=0))
(out/'stats').write_text('%d %d'%(n,rus))
print(n,rus,len(buckets))
