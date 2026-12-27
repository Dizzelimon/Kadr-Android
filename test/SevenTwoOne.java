package app.kadr;
import java.util.*;
import org.json.*;
import android.content.Context;

public final class SevenTwoOne {
    static PlayPlan actual(Library lib,String id,int pair,int count,int seconds){
        Library.Film f=lib.find(id);assert f!=null;
        PlayPlan p=new PlayPlan(lib,f,pair,null);
        assert p.choices.size()>=count:id+" "+p.choices.size();
        Set<String> seen=new HashSet<>();
        for(PlayPlan.Pick pick:p.choices){
            assert pick.embed!=null&&"rt".equals(pick.embed.kind);
            assert seen.add(pick.url);
        }
        assert !Program.tooShort(p,seconds);
        assert Program.tooShort(p,108);
        assert Program.reject(f.title+" (официальный трейлер)",p);
        assert Program.reject("Official trailer 2",p);
        assert Program.reject(f.title+" — анонс",p);
        assert Program.reject(f.title+" — отрывок",p);
        System.out.println(id+" "+pair+" first="+p.choices.get(0).url+" alternatives="+(p.choices.size()-1));
        return p;
    }
    public static void main(String[] args)throws Exception{
        Library l=new Library(new Context());
        PlayPlan tv=actual(l,"tv-169",10001,2,3486);
        PlayPlan film=actual(l,"kp-32898",0,4,5336);
        PlayPlan movie=actual(l,"kp-84830",0,1,6319);
        assert tv.choices.get(0).url.endsWith("8826689d8ac37b03eefaa5cedcf7904a");
        assert movie.choices.get(0).url.endsWith("ee5e91ee90377d6029163fce6d3574ea");
        assert !Program.reject("Во все тяжкие — 1 сезон, 1 серия / Breaking Bad",tv);
        assert Program.reject("Во все тяжкие — 1 сезон 2 серия",tv);
        assert Program.reject("Breaking Bad S02E01",tv);
        assert !Program.reject("Достучаться до небес, фильм 1997",film);
        assert !Program.reject("Жмурки (фильм, 2005)",movie);
        assert Program.promoUrl("https://media.example.org/preview_hd.mp4");
        PlayPlan second=new PlayPlan(l,tv.film,10002,null);
        assert !second.choices.isEmpty();
        for(PlayPlan.Pick a:tv.choices)for(PlayPlan.Pick b:second.choices)assert !a.url.equals(b.url);
        assert !Program.tooShort(new PlayPlan(l,l.find("caminandes"),10001,null),89);
        String url=tv.choices.get(0).url;
        assert PlayPlan.best(tv.choices,Collections.singleton(url))==1;
        l.prefs.edit().putString("manual7:"+tv.key,"https://media.example.org/S01E01.mp4").apply();
        assert new PlayPlan(l,tv.film,10001,null).choices.get(0).embed==null;
        assert new PlayPlan(l,tv.film,10001,url).choices.get(0).url.equals(url);
        Library.Film old=l.find("mf-01a0c8f1d2");
        assert PlayPlan.guide(new Context(),old).get(1).contains(3);
        PlayPlan legacy=new PlayPlan(l,old,10002,null);
        assert legacy.part==1&&legacy.choices.stream().anyMatch(x->x.url.contains("e6a6582e50ec5fc3515b0f00745d6ba8"));
        assert !Program.tooShort(legacy,4100)&&Program.tooShort(legacy,106);
        assert PlayPlan.partOf(old,2,2)==-1;
        assert PlayPlan.partCode(new JSONObject().put("name","Серия 3").put("season",2))==0;
        assert PlayPlan.partCode(new JSONObject().put("name","Трейлер 2"))==0;
        assert PlayPlan.episodeTag("https://media.example.org/640x360/S02E04.mp4")==20004;
        assert PlayPlan.episodeTag("https://media.example.org/640x360.mp4")==0;
        String bad="https://rutube.ru/video/0123456789abcdef0123456789abcdef/";
        JSONObject clip=new JSONObject().put("url",bad).put("title","Official Trailer").put("label","RU");
        JSONObject entry=new JSONObject().put("videos",new JSONArray().put(clip)).put("RUTUBE",bad);
        Library.Film aliases=new Library.Film(new JSONObject().put("id","promo-alias").put("title","Test")
                .put("parts",new JSONArray().put(entry)),false);
        assert new PlayPlan(l,aliases,0,null).choices.isEmpty();
        clip.put("title","Test").put("duration",97);
        assert new PlayPlan(l,aliases,0,null).choices.isEmpty();
        clip.put("duration",6500);
        assert new PlayPlan(l,aliases,0,null).choices.size()==1;
        for(int code:new int[]{10001,10006}){
            PlayPlan stranger=new PlayPlan(l,l.find("tv-2993"),code,null);
            assert stranger.choices.size()>=4;
            for(PlayPlan.Pick pick:stranger.choices)
                assert !pick.url.endsWith("68bb4ee3ae285f2a5afd5316d3ede5fa")&&!pick.url.endsWith("57402f24eec87eec6f0c202b95d0bfcf");
        }
        int playable=0,rt=0,all=0,uploads=0;
        for(Library.Film f:l.films)if(!f.parts.isEmpty())for(int i=0;i<f.parts.size();i++){
            JSONObject row=f.parts.get(i);
            int pair=f.series?PlayPlan.partCode(row):0;
            if(f.series&&(pair<=10000||pair%10000==0))continue;
            PlayPlan plan=new PlayPlan(l,f,pair,null);
            all++;
            if(!plan.choices.isEmpty())playable++;
            if(plan.choices.stream().anyMatch(x->x.embed!=null&&x.embed.kind.equals("rt")))rt++;
            for(PlayPlan.Pick pick:plan.choices)if(pick.embed!=null&&"rt".equals(pick.embed.kind)){
                uploads++;
                assert plan.manualOnly(pick):"Unverified autoplay for "+f.id;
            }
            int next=plan.next(Collections.emptySet());
            assert next<0||!plan.manualOnly(plan.choices.get(next)):f.id;
        }
        assert rt>2000;
        System.out.println("RUTUBE before metadata checks: "+uploads+" catalog links start manually, none automatically.");
        System.out.println("7.2.1 passed: candidates for "+playable+"/"+all+" parts, RUTUBE in "+rt+" parts (routing only)");
        if(args.length>0){
            String input=new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(args[0])),"UTF-8");
            List<Finder.Hit> hits=Finder.parse(1,input,movie.film.title,2005,111,0,0,true);
            assert hits.stream().anyMatch(h->h.seconds==6319&&Program.suitable(movie,h));
            assert hits.stream().noneMatch(h->h.seconds<1200&&Program.suitable(movie,h));
            System.out.println("Search API check passed for Жмурки");
        }
    }
}
