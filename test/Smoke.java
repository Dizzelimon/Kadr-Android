package app.kadr;
import android.content.Context;
public class Smoke {
 public static void main(String[] args)throws Exception{
  Context c=new Context();
  Library lib=new Library(c);
  assert lib.films.size()>=36000;
  assert lib.recommend(null).get(0).ru;
  int direct=0,platform=0,ru=0;
  for(Library.Film f:lib.films){
   if(!f.episodes.isEmpty())direct++;
   if(!f.parts.isEmpty())platform++;
   if(f.ru)ru++;
   assert !f.id.isEmpty() && !f.title.isEmpty();
  }
  assert direct>=331 && platform>=843 && ru>=936;
  for(String name:new String[]{"Слезы стали","Синтел","Иван Васильевич меняет профессию","Пёс","Снегурочка","Глухарь","Во все тяжкие","Бригада","Воронины"}){
    Library.Search q=new Library.Search(name);
    assert lib.films.stream().anyMatch(f->q.rank(f)==0):name;
  }
  Library.Film bb=lib.find("tv-169");
  assert bb.parts.size()==62;
  int i=0,backups=0,s=0;
  for(int n:new int[]{7,13,13,13,16}){
   ++s;
   for(int e=1;e<=n;e++){
    assert Streams.season(bb.parts.get(i))==s && Streams.episode(bb.parts.get(i))==e;
    if(Streams.get(bb,i++).size()>1)backups++;
   }
  }
  assert backups==60:backups;
  Library.Film tf=lib.find("world-0");
  assert new Library.Search("Трансформеры 2008").rank(tf)>=0;
  assert tf.year==2007&&Streams.get(tf,0).size()==3&&Streams.get(tf,0).get(0).label.contains("Дубляж");
  assert Streams.convert("https://youtu.be/TQ8onQu5QKY?si=abc","",0).kind.equals("yt");
  assert Streams.convert("https://ok.ru/video/123","",0).kind.equals("ok");
  assert Streams.convert("https://vkvideo.ru/video-999_123","",0).kind.equals("vk");
  assert Streams.convert("https://youtube.com.example.com/watch?v=TQ8onQu5QKY","",0)==null;
  org.json.JSONObject v=new org.json.JSONObject().put("title","Во все тяжкие 1 сезон 2 серия").put("duration",2910);
  assert Streams.match(v,bb.title,2008,48,1,2)>=0;
  assert Streams.match(v,bb.title,2008,48,2,2)<0;
  assert Streams.match(v.put("title","Трансформеры 2007 Трейлер").put("duration",8590),tf.title,2007,144,0,0)<0;
  assert Streams.match(v.put("title","Трансформеры 2007 Дубляж"),tf.title,2007,144,0,0)>=10000;
  assert Streams.match(v.put("is_paid",true),tf.title,2007,144,0,0)<0;
  int withVideo=0,ruVideo=0;
  for(Library.Film x:lib.films){
    assert !x.poster.isEmpty() || x.image().startsWith("https://") || x.genres.contains("VK Видео"):x.id;
    if(!x.parts.isEmpty()||!x.episodes.isEmpty())assert !x.poster.isEmpty()||x.image().startsWith("https://"):x.title;
    if(!x.episodes.isEmpty()||Streams.embedded(x)){withVideo++;if(x.ru)ruVideo++;}
    for(int j=0;j<x.parts.size();j++){
       java.util.List<Streams.Choice> list=Streams.get(x,j);
       if(x.id.startsWith("channel-")){assert list.isEmpty();continue;} assert !list.isEmpty():x.parts.get(j);
       if(Streams.embedded(x))assert !list.get(0).kind.equals("page"):x.parts.get(j);
    }
  }
  System.out.println("Video: "+withVideo+" RU: "+ruVideo);
  String links="[{\"title\":\"Мой фильм\",\"sources\":[{\"url\":\"https://example.org/en.mp4\",\"height\":2160},{\"url\":\"https://example.org/ru.mp4\",\"lang\":\"ru\",\"height\":720}]},{\"title\":\"Площадки\",\"sources\":[{\"url\":\"https://youtu.be/TQ8onQu5QKY\",\"height\":1080},{\"url\":\"https://ok.ru/video/123\",\"height\":360}]}]";
  Playlists.Batch versions=Playlists.parse(links.getBytes("UTF-8"));
  assert versions.clips==2;
  Library.Episode chosen=new Library.Film(versions.rows.getJSONObject(0),true).episodes.get(0);
  assert chosen.url.endsWith("/ru.mp4")&&chosen.backup.endsWith("/en.mp4");
  assert Streams.get(new Library.Film(versions.rows.getJSONObject(1),true),0).get(0).kind.equals("yt");
  String data="[{\"title\":\"Мой сериал\",\"episodes\":[{\"url\":\"https://demo.example/ep1.mp4\"},{\"url\":\"https://demo.example/ep2.mp4\"}]}]";
  Playlists.Batch batch=Playlists.parse(data.getBytes("UTF-8"));
  assert lib.merge(batch)==1;
  assert lib.merge(batch)==0;
  String key=batch.rows.getJSONObject(0).getString("id");
  Library.Film f=lib.find(key);
  assert f.series && f.episodes.size()==2;
  lib.progress(f,f.episodes.get(0),3000,10000,true);
  assert lib.resume(f)==1;
  lib.progress(f,f.episodes.get(1),6000,10000,false);
  lib.audio(f,f.episodes.get(1),2);
  Library next=new Library(c);
  f=next.find(key);
  assert next.resume(f)==1 && next.position(f,f.episodes.get(1))==6000 && next.audio(f,f.episodes.get(1))==2;
  next.remove(f);
  assert new Library(c).find(key)==null;
  System.out.println("JVM smoke OK: all catalog rows, RU search, auto-next, duplicate handling, importing, persistence & delete.");
 }
}
