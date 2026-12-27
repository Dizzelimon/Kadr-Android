package app.kadr;

import android.content.Context;
import java.util.*;
import java.nio.file.*;
import org.json.*;

public class AlphaFour {
    static String file(String f)throws Exception{
        return new String(Files.readAllBytes(Paths.get(System.getenv("CHANNEL_SAMPLES"),f)),"UTF-8");
    }
    static void samples()throws Exception{
        if(System.getenv("CHANNEL_SAMPLES")==null)return;
        String br=Channels.SM+"/brand/22965",med=Channels.NT+"/serial/medvejiy_ugol",gl=Channels.NT+"/serial/gluhar";
        Map<String,String> pages=new HashMap<>();
        pages.put(br+"/season-1",file("brs"));pages.put(Channels.SM+"/video/2299795",file("brep"));
        pages.put(med,file("ntv2"));pages.put(med+"/m96440/o714161",file("ntvep"));
        pages.put(gl,file("gluhar"));pages.put(gl+"/m14881/o451056",file("g1"));
        pages.put(gl+"/issues/71940",file("g2"));
        ProviderHub.Read read=pages::get;
        assert Channels.list(br,1,read).episodes.size()==15;
        assert Channels.resolve(br,1,1,read).equals(Channels.SM_PLAYER+"2299795");
        assert Channels.resolve(br,1,16,read).isEmpty();
        assert Channels.resolve(br,2,1,u->file("brs")).isEmpty();
        assert Channels.resolve(br,1,1,u->u.contains("video")?file("br"):file("brs")).isEmpty();
        assert Channels.resolve(med,1,1,read).equals(Channels.NT+"/embed/2174102/");
        assert Channels.resolve(med,2,1,read).isEmpty();
        assert Channels.resolve(gl,1,1,read).equals(Channels.NT+"/embed/1445781/");
        assert Channels.list(gl,2,read).episodes.get(1).endsWith("/m71940/o266516");
        assert Channels.resolve(gl,1,1,u->u.contains("/m")?file("ntvep"):file("gluhar")).isEmpty();
        assert Channels.list(Channels.NT+"/serial/Pes",1,u->file("ntv3")).episodes.isEmpty();
        assert Channels.resolve(Channels.SM+"/brand/66486",1,1,u->u.contains("/video/")?file("war1"):file("war")).endsWith("/2316290");
        assert Channels.resolve(Channels.SM+"/brand/63178",1,2,u->u.contains("/video/")?file("dr2"):file("dr")).endsWith("/1863273");
        System.out.println("Channel snapshots OK, 5 episode embeds, second season, incorrect page, stream and trailer rejected");
    }
    public static void main(String[] args)throws Exception{
        samples();
        assert Channels.label("https://smotrim.ru/brand/22965?wrong").isEmpty();
        assert Channels.label("https://www.ntv.ru.evil/serial/X").isEmpty();
        assert Channels.resolve("https://www.ntv.ru/serial/../X",1,1,u->{throw new AssertionError();}).isEmpty();
        String sm="https://smotrim.ru/brand/3";
        String link="<a href=\"/video/133\" class=\"card-episode__label\"><span>1 серия</span></a>";
        String listing="<meta property=\"og:url\" content=\""+sm+"/season-1\">"+link;
        assert Channels.list(sm,1,u->listing).episodes.size()==1;
        assert Channels.list(sm,2,u->listing).episodes.isEmpty();
        assert Channels.list(sm,1,u->listing+link.replace("133","144")).episodes.isEmpty();
        assert Channels.resolve(sm,1,2,u->listing).isEmpty();
        Library lib=new Library(new Context());
        PlayPlan p=new PlayPlan(lib,lib.find("tv-4201"),10001,null);
        String url="https://www.youtube.com/watch?v=Qwerty12345";
        Finder.Hit h=new Finder.Hit(0,"Ванпанчмен 1 сезон 1 серия","",url,1465,9000,100);
        assert !Program.suitable(p,h)&&!lib.accept(h,true);
        assert Finder.search("Ванпанчмен",2015,24,1,1,true,1,null).count==0;
        p.offer(Streams.convert(url,"Мосфильм",10000),0);
        assert p.choices.stream().noneMatch(q->q.url.equals(url));
        lib.remember(p.key,h.choice());assert lib.previous(p.key)==null;
        assert new PlayPlan(lib,p.film,10001,url).choices.stream().anyMatch(x->x.url.equals(url));
        assert Trust.reject(new JSONObject().put("author",new JSONObject().put("name","First watch")),"");
        assert Trust.reject(new JSONObject().put("description","This is our watch party for a new release"),"");
        assert Trust.unwanted("реакція на кіно");
        JSONObject data=LibriaTest.release(1210,2015,"Ванпанчмен",1);
        List<ProviderHub.Entry> variants=Libria.findAll(p,0,u->data.toString());
        assert variants.size()==2&&variants.get(0).url.contains("/720/")&&variants.get(1).url.contains("/480/");
        ProviderHub.merge(p,variants);
        int next=PlayPlan.best(p.choices,Collections.singleton(variants.get(0).url));
        assert next>=0&&p.choices.get(next).url.equals(variants.get(1).url);
        PlayPlan ghoul=new PlayPlan(lib,lib.find("tv-1440"),40001,null);
        assert Libria.find(ghoul,720,u->LibriaTest.release(6089,2018,"Токийский Гуль: Перерождение",13).toString()).url.contains("/6089/13/");
        PlayPlan demon=new PlayPlan(lib,lib.find("tv-41469"),20008,null);
        assert Libria.find(demon,720,u->LibriaTest.release(9093,2021,"Клинок, Рассекающий Демонов: Квартал Красных Фонарей",1).toString()).url.contains("/9093/1/");
        assert !Trust.unwanted("Посмотрим, на что я способен");
        assert !Channels.label(lib.find("channel-19f45a367f")).isEmpty();
        assert !Channels.label(lib.find("channel-dbc334b6bd")).isEmpty();
        for(String id:new String[]{"kp-45398","kp-44054","kp-44915","kp-45676","kp-45835","kp-43682"}){
            PlayPlan film=new PlayPlan(lib,lib.find(id),0,null);
            String archiveFile=FilmArchive.file(film.film);
            assert Rules.validate(archiveFile)&&archiveFile.endsWith(".webm"):id;
            assert film.choices.stream().anyMatch(v->v.url.equals(archiveFile)&&v.embed==null):id;
        }
        assert FilmArchive.file(lib.find("kp-29484")).isEmpty();
        lib.prefs.edit().putBoolean("network",false).apply();
        assert new PlayPlan(lib,lib.find("kp-45398"),0,null).choices.stream().noneMatch(v->v.url.startsWith(FilmArchive.CDN));
        System.out.println("Alpha 4 OK, YouTube search, cache, manual links, reaction metadata and HLS fallback");
    }
}
