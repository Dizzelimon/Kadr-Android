"""Merge public studio listings and Internet Archive public file metadata into a baseline catalog."""
import json,sys,re,hashlib,unicodedata,urllib.parse,collections
from pathlib import Path
src=Path(sys.argv[1])
dest=Path('app/src/main/assets/catalog.json')
base=json.loads((src/'base.json').read_text())
def norm(s):return re.sub('[^а-яa-z0-9]+',' ',s.casefold().replace('ё','е')).strip()
def key(s):return hashlib.sha256(s.encode()).hexdigest()[:17]
def year(x):
 m=re.search(r'\b(19[0-9]{2}|20[0-2][0-9])\b',str(x))
 return int(m.group()) if m else 0
titles={(norm(f['title']),f.get('year',0),bool(f.get('series'))):f for f in base if not f['id'].startswith('channel-')}
used=set(re.findall(r'rutube\.ru/(?:play/embed|video)/([0-9a-f]{32})',str(base)))
adds=[]; inserted=0
listing=collections.defaultdict(list)
for ch,studio in [('25963146','Мосфильм'),('82562692','СТВ'),('141565','Star Media')]:
 for file in sorted((src/'vk').glob('ch-'+ch+'-*.json'),key=lambda f:int(f.stem.split('-')[-1])):
  for row in json.loads(file.read_text()):
   if row['id'] in used or not re.fullmatch('[0-9a-f]{32}',row['id']) or any(v for k,v in row.items() if k.startswith('is_')):continue
   title=' '.join(row['title'].split())
   if row['duration']<1100 or re.search(r'(?i)фрагмент|обзор|отр[ыи]вок|презентаци|за кадром| making |реакци|субтитр|пересказ|сборник|на английском|трейлер|тизер|фильм о фильме|перевод|дневник съ|песни из|интервью|смотрим вместе|english|все сер|все част|серии (?:с |подряд)|фестиваль|творческ.*вечер|история создания|встреча с|трансляци|мастер.класс|киножурнал|subtitles|реклам|видеоурок',title):continue
   used.add(row['id'])
   y=year(title)
   marker=re.search(r'(?i)(?:[.,\s]\s*)(?:серия\.?\s*(\d{1,3})|(\d{1,3})(?:-?[аяй])?\.?\s*серия)\b',title)
   part=0
   if marker:
    part=int(marker.group(1) or marker.group(2))
    name=title[:marker.start()].strip(' .,-')
    if 'сезон' in name.lower() or part<1:continue
   else:
    if row['duration']<3040 or re.search('(?i)сери[ия]|сезон|часть|части',title) or not y:continue
    name=re.split(r'\(|\||\s+—\s+',title)[0].strip(' .,-')
    if name==title or len(name)>94:continue
   if not re.search('[А-Яа-я]',name) or re.search('(?i)подряд|онлайн|сериал|лучшие фильмы|смотреть|кинотеатр|кухня мосфильма|стрим|фильмы на|афиша|реж\\.|\\bч\\.|в гостях',name):continue
   listing[(studio,norm(name),y,part>0)].append((part,row,name))
for (studio,n,y,series),eps in listing.items():
 eps.sort(key=lambda t:t[0])
 if not n or series and (len(eps)<2 or eps[0][0]!=1):continue
 name=eps[0][2];row=eps[0][1]
 image=row.get('thumbnail_url','') or ''
 if not image.startswith('https://'):image=''
 existing=titles.get((n,y,series))
 if existing and (existing.get('episodes') or series or len(existing.get('parts',[]))>1):continue
 parts=[];seen=set()
 for part,v,_ in eps:
  if part in seen or series and part!=len(parts)+1:continue
  seen.add(part)
  video={'url':'https://rutube.ru/video/'+v['id']+'/','label':'RUTUBE · '+studio,'score':810}
  parts.append(dict(name='Сезон 1 · Серия '+str(part) if series else name,ep=part,season=1 if series else 0,videos=[video]))
 if series and len(parts)<2:continue
 if existing:
  if not existing.get('parts'):existing['parts']=parts
  else:existing['parts'][0].setdefault('videos',[]).extend(parts[0]['videos'])
  existing['ru']=True
 else:
  info='Публикация студии «'+studio+'» на RUTUBE.'+(' В подборке '+str(len(parts))+' серий. Доступны только найденные серии.' if series else '')
  card=dict(id='studio-'+key(studio+n+str(y)+str(series)),title=name,year=y,series=series,ru=True,genres=[studio],image=image,producer=studio,source=parts[0]['videos'][0]['url'],parts=parts,description=info,minutes=round(row['duration']/60))
  adds.append(card);titles[(n,y,series)]=card
 inserted+=len(parts)
print('studio links',inserted,'new titles',len(adds),'series',sum(x['series'] for x in adds))
added=[];used=set(r.get('url') for item in base for r in item.get('episodes',[]))
for file in sorted((src/'ia').glob('*.json')):
 f=json.loads(file.read_text());title=f['title']
 if not isinstance(title,str) or len(title)>125:continue
 size,name,duration=f['file']
 url='https://archive.org/download/'+f['identifier']+'/'+urllib.parse.quote(name)
 if url in used or 'trailer' in name.lower() or 'sample' in name.lower():continue
 used.add(url);rus='rus' in str(f.get('language','')).lower()
 source='https://archive.org/details/'+f['identifier']
 meta='По данным архива, язык публикации — русский. ' if rus else 'Язык записи уточняй в плеере. '
 card=dict(id='archive7-'+key(url),title=title,year=year(f.get('year',title)),ru=rus,producer='Internet Archive',image='https://archive.org/services/img/'+f['identifier'],genres=['Архив'],source=source,description=meta+'Размер файла около '+str(round(size/1048576))+' МБ.',minutes=round(float(duration or 0)/60),episodes=[dict(id='main',name=title,url=url,source=source)])
 added.append(card)
print('archive files',len(added),'ru tags',sum(f['ru'] for f in added))
a=base+adds+sorted(added,key=lambda a:not a['ru'])
dest.write_text(json.dumps(a,ensure_ascii=False,separators=(',',':')))
print('records',len(a)+106496,'direct',sum(bool(f.get('episodes')) for f in a))
assert len(set(f['id'] for f in a))==len(a)

