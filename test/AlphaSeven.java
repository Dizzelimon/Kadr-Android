package app.kadr;

import android.content.Context;
import org.json.*;
import java.util.*;
import java.nio.file.*;

public final class AlphaSeven {
    static JSONObject span(double a,double b)throws Exception{
        return new JSONObject().put("start",a).put("end",b);
    }
    static void timings()throws Exception{
        JSONObject raw=new JSONObject().put("opening",span(.8,84.6)).put("ending",span(1283.2,1355.6));
        Segments markers=Segments.read(raw,"end");
        Segments.Cursor step=new Segments.Cursor();
        assert step.target(markers,1000,1420000,false,false)<0;
        assert step.target(markers,500,1420000,true,true)<0;
        assert step.target(markers,900,1420000,true,true)==84600;
        assert step.target(markers,1500,1420000,true,true)<0;
        assert step.target(markers,1286000,1420000,true,true)==1355600;
        assert step.target(markers,1286000,1420000,true,true)<0;
        assert new Segments.Cursor().target(markers,1286000,2500000,true,true)<0;
        assert Segments.read(raw,"stop")==null;
        assert Segments.read(new JSONObject().put("opening",span(50,30)),"end")==null;
        assert Segments.read(new JSONObject().put("opening",span(2,89)).put("ending",span(52,88)),"end")==null;
        assert Segments.read(new JSONObject().put("opening",span(2,312)),"end")==null;
        assert Segments.read(new JSONObject().put("opening",new JSONObject().put("start",8).put("stop",83)),"stop").opening.end==83000;
    }
    static void ranking(Library l)throws Exception{
        PlaybackHealth.BufferWindow w=new PlaybackHealth.BufferWindow();
        w.begin(0,false);
        assert w.extend(18000)==0;
        w.bytes(10240);assert w.extend(21000)==0;
        w.bytes(128000);assert w.extend(35000)==15000;
        assert w.extend(48000)==0;
        w.bytes(200000);assert w.extend(62000)==3000;
        w.bytes(200000);assert w.extend(65000)==0;
        w.begin(90000,true);assert w.extend(100000)==0;
        w.bytes(70000);assert w.extend(120000)==7000;
        PlayPlan p=new PlayPlan(l,l.find("tv-40"),10001,null);
        String url=Anime.CDN+"571.mp4";
        String hls="https://cache.libria.fun/videos/media/ts/1210/1/480/abcdef0123456789.m3u8";
        p.add(url,Anime.VOST,1510,true,false);p.add(hls,Anime.LIB,1500,true,false);p.sort();
        Set<String> failed=new HashSet<>();
        PlayPlan.Pick a=p.choices.get(p.next(failed));assert a.url.equals(url);
        long now=System.currentTimeMillis();
        PlaybackHealth.record(l.prefs,a,false,now);
        assert PlaybackHealth.rank(l.prefs,a,now+119000)==-1;
        assert PlaybackHealth.rank(l.prefs,a,now+120001)==0;
        assert p.choices.get(p.next(failed)).url.equals(hls);
        failed.add(hls);assert p.choices.get(p.next(failed)).url.equals(url);
        PlaybackHealth.record(l.prefs,a,false,now+130000);
        assert PlaybackHealth.rank(l.prefs,a,now+720000)==-1;
        PlaybackHealth.record(l.prefs,a,false,now+160000);
        assert PlaybackHealth.rank(l.prefs,a,now+1600000)==-1;
        PlaybackHealth.record(l.prefs,a,true,now+1700000);
        assert PlaybackHealth.rank(l.prefs,a,now+1700001)==1;
        PlaybackHealth.clear(l.prefs);
        assert PlaybackHealth.rank(l.prefs,a,now+1700001)==0;
    }
    static void identifiers(Library l)throws Exception{
        PlayPlan p=new PlayPlan(l,l.find("kp-8387"),0,null);
        String json="{\"links\":[{\"imdb\":\"tt1234567\",\"year\":1938,\"url\":\"https://example.org/a.mp4\"}]}";
        String template="https://example.org/v/{imdb}/{kp}/{type}";
        assert ProviderHub.addresses(template).size()==1;
        assert ProviderHub.read(template,"8387","tt1234567",p,link->{
            assert link.equals("https://example.org/v/tt1234567/8387/film");return json;
        }).size()==1;
        assert ProviderHub.read(template,"8387","tt1234568",p,u->json).isEmpty();
        assert ProviderHub.read(template,"8387","tt1234567",p,u->json.replace("1938","1939")).isEmpty();
        assert ProviderHub.read(template,"8387","",p,u->{throw new AssertionError();}).isEmpty();
        assert Trust.unwanted("реакшен на сериал");
        assert Trust.reject(new JSONObject().put("title","Чапаев").put("description","запись со стрима"),"Чапаев");
        Library.Film alt=Studio.alternative(l,l.find("kp-42667"));
        assert alt!=null&&alt.title.equals("Иваново детство");
        PlayPlan ivan=new PlayPlan(l,l.find("kp-42667"),0,null);
        assert ivan.choices.stream().anyMatch(ivan::manualOnly);
    }
    static void channel()throws Exception{
        String base=Channels.FIRST+"/movies/uchastok-derevenskiy-detektiv",page=base+"/uchastok-1-seriya";
        String prefix="<meta property=\"og:url\" content=\"";
        String list=prefix+base+"\"/><a href=\""+page.substring(Channels.FIRST.length())+"\"><img alt=\"Участок. 1 серия\"/></a><span>Смотрите онлайн бесплатно</span>";
        String clip=prefix+page+"\"/><meta property=\"og:type\" content=\"video.episode\"/><meta property=\"og:title\" content=\"Участок. 1 серия\"/><meta property=\"video:duration\" content=\"3133\"/><meta property=\"ya:ovs:is_official\" content=\"yes\"/>";
        assert Channels.resolve(base,1,1,u->u.equals(base)?list:clip).equals(page);
        assert Channels.resolve(base,1,2,u->list).isEmpty();
        assert Channels.resolve(base,2,1,u->{throw new AssertionError();}).isEmpty();
        for(String bad:new String[]{clip.replace("3133","123"),clip.replace("1 серия","2 серия"),clip.replace("Участок.","Трейлер."),clip.replace("yes","no")})
            assert Channels.resolve(base,1,1,u->u.equals(base)?list:bad).isEmpty();
        assert Channels.list(base,1,u->list.replace("бесплатно","по подписке")).episodes.isEmpty();
        assert Channels.label(base+".bad").isEmpty();
        String dir=System.getenv("FIRST_SAMPLES");
        if(dir==null)return;
        for(String key:new String[]{"c0","c8","c20"}){
            String a=new String(Files.readAllBytes(Paths.get(dir,key)),"UTF-8");
            String b=new String(Files.readAllBytes(Paths.get(dir,key+"ep")),"UTF-8");
            String address=a.split("property=\"og:url\" content=\"",2)[1].split("\"")[0];
            int count=Channels.list(address,1,u->a).episodes.size();
            String link=Channels.resolve(address,1,1,u->u.equals(address)?a:b);
            assert !link.isEmpty()&&count==(key.equals("c8")?12:1):key+" "+link+" "+count;
            System.out.println("First Channel "+key+" "+count+" listings, one exact episode page");
        }
    }
    public static void main(String[] args)throws Exception{
        timings();channel();Context c=new Context();Library l=new Library(c);
        ranking(l);identifiers(l);
        assert PlayPlan.guide(c,l.find("tv-488")).get(1).size()==500;
        assert PlayPlan.guide(c,l.find("tv-40")).get(1).size()==37;
        assert Anime.match(new PlayPlan(l,l.find("tv-919"),30013,null)).ordinal(new PlayPlan(l,l.find("tv-919"),30013,null))==1;
        int n=0,alternates=0;
        for(Library.Film f:l.films){
            String link=FilmArchive.file(f);
            if(!link.isEmpty()){assert Rules.validate(link):link;n++;}
            if(Studio.alternative(l,f)!=null)alternates++;
        }
        assert n==31:n;
        System.out.println("Alpha 7 PASS, native file cards "+n+", studio links "+alternates);
    }
}
