package app.kadr;
import java.util.*;
import org.json.*;
import android.content.Context;
public class Seven {
 public static void main(String[] args)throws Exception{
    Context c=new Context();Library lib=new Library(c);
    assert lib.mask()==15;
    Library.Film anime=lib.find("tv-919");
    assert anime.title.equals("Атака титанов")&&new Library.Search("Attack on Titan").rank(anime)==0;
    lib.prefs.edit().putBoolean("provider1",false).putBoolean("provider0",false).apply();
    assert lib.mask()==12&&lib.sources().contains("VK Видео")&&!lib.sources().contains("RUTUBE");
    Finder.Result disabled=Finder.search("test",0,0,0,0,false,0,null);
    assert disabled.count==0&&disabled.items.isEmpty();
    for(String id:VkVideo.SEEDS){
        String url="https://vk.ru/video"+id;
        Library.Film f=lib.find(Playlists.id(url,true));
        assert f!=null&&Streams.embedded(f);
        Streams.Choice v=Streams.get(f,0).get(0);
        assert v.kind.equals("vk")&&Offline.watch(v).equals(url);
        assert Playlists.website(url)&&!new Downloads(c).canDownload(new Library.Episode(new JSONObject().put("url",url)));
        Playlists.Batch batch=Playlists.parse((url+"\n"+url.replace("vk.ru","m.vk.com")+"?t=2\n"+url.replace("vk.ru","vkvideo.ru")).getBytes("UTF-8"));
        assert batch.rows.length()==1&&lib.merge(batch)==0;
    }
    for(String link:new String[]{"http://vk.ru/video-123_456","https://vk.ru.evil.com/video-123_456","https://vk.ru/topfilm2020","https://vk.ru/video-123_4/other"})
        assert Streams.convert(link,"",0)==null;
    String vk="<a href='/video-11_222' title='Брат (1997)'><i>1:38:11</i></a><a href='/video-11_222'>Брат</a>"
              +"<a href='/video-22_345' title='Реакция на Брат (1997)'>1:38:11</a><a href='https://other.test/video-2_3'>1:38:11</a>";
    assert VkVideo.parse(vk).length()==2;
    List<Finder.Hit> hits=Finder.parse(3,vk,"Брат",1997,98,0,0,true);
    assert hits.size()==1&&hits.get(0).choice().kind.equals("vk")&&hits.get(0).seconds==5891;
    assert VkVideo.meta("<meta content='Земля &amp; небо' property='og:title'>","og:title").equals("Земля & небо");
    String doc="<a href='https://cdn.example.org/film.mp4' download>Оригинал</a><a href='https://cdn.example.org/trailer.mp4'>Watch</a>"
     +"<a href='https://cdn.example.org/x.mkv'>Скачать фильм</a><a href='https://cdn.example.org/error.html'>Скачать</a>"
     +"<meta name='description' content='Скачать видео: https://cdn.example.org/a.webm'>"
     +"{\"downloadUrl\":\"https://files.example.org/film.m4v\"}";
    assert Offline.published(doc).size()==4:Offline.published(doc);
    for(String bad:new String[]{"https://localhost/a.mp4","https://10.0.0.1/file.mov","https://example.org/file.mp4?token=abc","http://example.org/movie.mp4","https://vk.ru/video-123_456","https://vk.ru/video_ext.php?oid=-22&id=3","https://example.org/main.m3u8"})
        assert !Offline.valid(bad):bad;
    assert Downloads.rejectedMime("text/html; charset=utf-8")&&Downloads.rejectedMime("application/json")&&!Downloads.rejectedMime("video/mp4");
    assert Offline.format("video/mp4; codecs=avc").equals("mp4")&&Offline.format("text/html").isEmpty();
    String blob="https://cdn.example.org/files/5900";
    assert Offline.publicAddress(blob)&&!Offline.valid(blob);
    Library.Film file=lib.addMedia("Выпуск",blob,false,false,Offline.format("video/webm"));
    Downloads downloads=new Downloads(c);
    assert downloads.canDownload(file.episodes.get(0))&&downloads.start(file,file.episodes.get(0));
    assert !downloads.start(file,file.episodes.get(0));
    String mixed="[{\"title\":\"Пример\",\"series\":true,\"episodes\":[{\"season\":2,\"ep\":3,\"sources\":[{\"url\":\"https://cdn.example.org/dub.mp4\",\"height\":1080,\"ru\":true},{\"url\":\"https://vk.ru/video-99_123\"}]}]}]";
    Library.Film v=new Library.Film(Playlists.parse(mixed.getBytes("UTF-8")).rows.getJSONObject(0),true);
    Offline.Target t=Offline.Target.get(v,0,0,0);
    lib.prefs.edit().putString("pinned:"+t.key,"https://vk.ru/video-211136476_456240041").apply();
    assert lib.pinned(t).kind.equals("vk")&&lib.pinned(Offline.Target.get(v,0,2,4))==null;
    assert t.season==2&&t.episode==3&&t.key.endsWith(":2:3");
    assert Offline.attached(v,t).size()==1&&Offline.attached(v,t).get(0).url.endsWith("dub.mp4");
    assert Offline.attached(v,Offline.Target.get(v,0,2,4)).isEmpty();
    Library.Film bb=lib.find("tv-169");
    assert !Offline.Target.get(bb,0,1,1).key.equals(Offline.Target.get(bb,1,1,2).key);
    assert Offline.Target.get(bb,0,2,1).index==7;
    assert Offline.matches(new JSONObject().put("title","Пример S02E03"),"Пример",2025,t);
    assert !Offline.matches(new JSONObject().put("title","Пример S02E04"),"Пример",2025,t);
    Offline.Target film=Offline.Target.get(lib.find("kp-41519"),0,0,0);
    assert Offline.matches(new JSONObject().put("title","Брат (1997)"),"Брат",1997,film);
    assert !Offline.matches(new JSONObject().put("title","Брат 2 (2000)"),"Брат",1997,film);
    lib.remember("k",hits.get(0).choice());assert lib.previous("k")!=null;
    lib.reject(hits.get(0).choice());assert lib.previous("k")==null;lib.restoreSources();
    List<List<Library.Film>> ranks=new ArrayList<>();for(int i=0;i<5;i++)ranks.add(new ArrayList<>());
    ExtraIndex.extend(c,"Во все тяжкие",ranks,2,"",false);
    assert !ranks.get(0).isEmpty();
    Library.Film x=ranks.get(0).get(0);
    assert x.series&&x.year==2008&&x.id.equals("imdb-tt0903747"):x.title;
    ExtraIndex.remember(lib,x);lib.status(x,1);
    Library restored=new Library(c);
    assert restored.find(x.id)!=null&&restored.status(restored.find(x.id))==1;
    int n=ranks.get(0).size();ExtraIndex.extend(c,"Breaking Bad 2008",ranks,2,"",false);assert n==ranks.get(0).size();
    System.out.println("Kadr 7 passed · VK links, exact matches, mixed sources, file filters, series, IMDb RU/EN, offline state");
 }
}
