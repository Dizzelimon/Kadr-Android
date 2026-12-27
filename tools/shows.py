"""Build shows.bin from cached JSON pages of https://api.tvmaze.com/shows?page=N.
TVmaze data CC BY-SA. Run python3 tools/shows.py /path/to/pages from the source root."""
import os,sys,json,re,glob,html,struct,unicodedata
tags=dict(zip("Travel Food Medical Nature Adventure Supernatural Action Horror Music Comedy Western DIY Legal Family Espionage War Sports Drama Children Mystery History Science-Fiction Fantasy Thriller Crime Romance Anime".split(),"Путешествия Кулинария Медицина Природа Приключения Мистика Боевик Ужасы Музыка Комедия Вестерн Творчество Судебный Семейный Шпионаж Военный Спорт Драма Детский Детектив История Фантастика Фэнтези Триллер Криминал Мелодрама Аниме".split()))
types={'Documentary':'Документальный','Reality':'Реалити','Animation':'Анимация','Sports':'Спорт','Game Show':'Телеигра','Variety':'Шоу'}
def norm(t):return ' '.join(re.findall(r'\w+', ''.join(c for c in unicodedata.normalize('NFKD',t.lower()) if not unicodedata.combining(c)).replace('_',' ')))
a='app/src/main/assets/'
original=json.load(open(a+'catalog.json'))
ids={int(i['id'][3:])for i in original if i['id'].startswith('tv-')}
keys={(norm(i.get('original') or i['title']),i.get('year'))for i in original if i.get('series')}
rows=[]
for f in sorted(glob.glob(sys.argv[1]+'/*'),key=lambda a:int(a.split('/')[-1])):
 for x in json.load(open(f)):
  num=x['id'];img=(x.get('image') or {}).get('medium','');name=x['name'].strip();y=int((x['premiered'] or '0000')[:4])
  if num in ids or not name or not y or not img.startswith('https://static.tvmaze.com/uploads/images/medium_portrait/') or 'Adult' in x['genres'] or x['type'] in ('News','Talk Show','Panel Show','Award Show'):continue
  if (norm(name),y) in keys:continue
  keys.add((norm(name),y));ids.add(num)
  rating=(x['rating']['average'] or 0)
  m=x.get('averageRuntime') or x.get('runtime') or 0
  g=list(dict.fromkeys([tags[t] for t in x['genres'] if t in tags]+([types[x['type']]] if x['type'] in types else [])))
  network=(x['network'] or x['webChannel'] or {}).get('name','')
  desc=' '.join(html.unescape(re.sub(r'<.*?>',' ',x['summary'] or '')).split())
  if len(desc)>320:desc=desc[:317].rsplit(' ',1)[0]+'…'
  if not desc:desc=' · '.join([v for v in [network,str(y),*g] if v])
  rows.append((num,y,m,rating,g,name,img.split('/medium_portrait/')[1],x['url'].split('/shows/')[1],desc,network,x['language']=='Russian'))
rows.sort(key=lambda x:(-x[-1],-x[3],-x[1],x[0]))
print(len(rows),len(rows)+len(original)+32071,'cards',max(x[0]for x in rows))
os.makedirs(a+'plots',exist_ok=True)
with open(a+'shows.bin','wb')as out:
 def put(t):
  b=''.join(x for x in t if 0<ord(x)<65536).encode()
  out.write(struct.pack('>H',len(b))+b)
 out.write(struct.pack('>i',len(rows)))
 for i,(n,y,m,r,g,name,img,url,desc,network,rus) in enumerate(rows):
  if not i%256:
   if i: plots.close()
   plots=open(a+'plots/'+str(i//256)+'.bin','wb')
  text=''.join(x for x in desc if 0<ord(x)<65536).encode()
  plots.write(struct.pack('>H',len(text))+text)
  out.write(struct.pack('>iHHBB',n,y,m,round(10*r),len(g)))
  for v in g+[name,img,url,network,norm(name)]:put(v)
