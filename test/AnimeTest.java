package app.kadr;

import android.content.Context;
import java.nio.file.*;
import java.util.*;
import org.json.*;

public final class AnimeTest {
    static String file(String name)throws Exception{
        return new String(Files.readAllBytes(Paths.get(System.getenv("VOICE_SAMPLES"),name+".json")),"UTF-8");
    }
    static PlayPlan plan(Library l,String id,int pair){return new PlayPlan(l,l.find(id),pair,null);}
    static final String embed="https://kodikplayer.com/seria/123/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa/720p";
    static void live(Library lib)throws Exception{
        if(System.getenv("VOICE_SAMPLES")==null)return;
        int count=0,hd=0;
        Set<Integer> titles=new HashSet<>();
        for(Anime.Release r:Anime.releases){
            String data=file("avp"+r.vost);
            titles.add(r.vost);
            for(int n=r.first;n<=r.last;n++){
                PlayPlan p=plan(lib,r.card,PlayPlan.pair(r.season,n));
                assert Anime.match(p)==r:r.card;
                List<ProviderHub.Entry> links=Anime.vost(p,0,(u,b)->{
                    assert u.equals(Anime.AV+"playlist")&&b.equals("id="+r.vost);
                    return data;
                });
                if(r.vost==116&&(n==176||n==177)||r.vost==5&&(n==119||n==127||n==128||n==197||n==198)){assert links.isEmpty();continue;}
                assert !links.isEmpty():r.card+" "+n;
                if(links.size()==2)hd++;
                for(ProviderHub.Entry e:links)assert Anime.vost(e.url)&&Rules.validate(e.url);
                count++;
            }
        }
        assert count==2239:count;
        System.out.println("AnimeVost verified "+count+" entries from "+titles.size()+" playlists, HD and SD "+hd);
        for(String id:new String[]{"tv-4201","rt-your_name"}){
            PlayPlan p=plan(lib,id,id.startsWith("tv")?10001:0);
            int release=Anime.match(p).ax;
            Anime.Api api=(u,b)->{
                String[] parts=u.substring((Anime.AX+"episode/").length()).split("/");
                return file((parts.length==1?"t":parts.length==2?"s":"e")+String.join("_",parts));
            };
            Anime.ListPage page=Anime.catalog(p,api);
            assert page.dubs.size()==(p.film.series?15:9):id+" "+page.dubs.size();
            for(String studio:p.film.series?new String[]{"JAM CLUB","2x2","SHIZA Project","Studio Band","TVShows"}:new String[]{"Дублированный","Реанимедиа"}){
                Anime.Dub dub=page.find(studio);assert dub!=null:studio;
                String first=Anime.resolve(p,page,dub,api);
                assert Anime.kodik(first):studio;
                if(p.film.series)for(int i=2;i<=12;i++){
                    String link=Anime.resolve(plan(lib,id,10000+i),page,dub,api);
                    assert Anime.kodik(link)&&!link.equals(first):studio+" "+i;
                }
            }
            System.out.println("Anixart metadata "+release+" studios "+page.dubs.size()+" validated exact links "+(p.film.series?60:2));
        }
    }
    static JSONObject item(String title,int number)throws Exception{
        return new JSONObject().put("position",number).put("sourceId",44).put("releaseId",1707).put("iframe",true)
            .put("url",embed).put("name",number+" серия")
            .put("release",new JSONObject().put("id",1707).put("title_ru",title).put("year",2015)
                .put("is_play_disabled",false).put("is_view_blocked",false))
            .put("source",new JSONObject().put("id",44).put("name","Kodik")
                .put("type",new JSONObject().put("id",4).put("name","Дубляж").put("is_sub",false)));
    }
    public static void main(String[] args)throws Exception{
        Library lib=new Library(new Context());
        PlayPlan p=plan(lib,"tv-4201",10001);
        Anime.Release r=Anime.match(p);
        Anime.Dub d=new Anime.Dub(4,"Дубляж");
        JSONObject v=item("Ванпанчмен",1);
        JSONArray a=new JSONArray().put(v);
        assert embed.equals(Anime.episode(p,r,d,44,a));
        assert Anime.episode(plan(lib,"tv-4201",20001),r,d,44,a)==null;
        assert Anime.episode(plan(lib,"tv-4201",10002),r,d,44,a)==null;
        assert Anime.episode(p,r,d,44,new JSONArray().put(item("Ванпанчмен 2",1)))==null;
        assert Anime.episode(p,r,d,44,new JSONArray().put(item("Ванпанчмен",1).put("name","1 серия реакция")))==null;
        for(String flag:new String[]{"is_adult","is_play_disabled","is_view_blocked","is_deleted","is_tpp_disabled"}){
            JSONObject row=item("Ванпанчмен",1);row.getJSONObject("release").put(flag,true);
            assert Anime.episode(p,r,d,44,new JSONArray().put(row))==null;
        }
        for(String bad:new String[]{embed+"?next=other",embed.replace("https:","http:"),embed.replace(".com/",".com.bad/"),embed.replace("seria","video")}){
            assert Anime.episode(p,r,d,44,new JSONArray().put(item("Ванпанчмен",1).put("url",bad)))==null;
        }
        assert Anime.match(plan(lib,"tv-41469",20008)).ordinal(plan(lib,"tv-41469",20008))==1;
        assert Anime.match(plan(lib,"tv-59698",10013)).ordinal(plan(lib,"tv-59698",10013))==1;
        assert Anime.match(plan(lib,"tv-1440",40001)).ax==2485;
        assert Anime.file("http://video.animetop.info/121.mp4",false).equals(Anime.CDN+"121.mp4");
        assert Anime.file("https://video.animetop.info.evil/121.mp4",false).isEmpty();
        assert Anime.file("https://video.animetop.info/720/121.mp4",false).isEmpty();
        String only="[{\"name\":\"1 серия\",\"std\":\"http://video.animetop.info/321.mp4\",\"hd\":\"http://video.animetop.info/720/321.mp4\"}]";
        assert Anime.vost(plan(lib,"tv-4201",10002),0,(u,b)->only).isEmpty();
        assert Anime.vost(p,480,(u,b)->only).size()==1;
        assert Anime.vost(p,0,(u,b)->only.replace("1 серия","Трейлер")).isEmpty();
        assert Anime.vost(p,0,(u,b)->only.replace("720/321","720/120")).isEmpty();
        ProviderHub.merge(p,Anime.vost(p,0,(u,b)->only));
        String libLink="https://cache.libria.fun/videos/media/ts/1210/1/480/abcdef0123456789.m3u8";
        p.add(libLink,"AniLibria",1600,true,false);
        p.prefs.edit().putString(Anime.prefKey(p),"AnimeVost").apply();p.sort();
        Set<String> failed=new HashSet<>();
        String first=p.choices.get(p.next(failed)).url;assert Anime.vost(first);
        failed.add(first);assert p.choices.get(p.next(failed)).url.equals(libLink);
        p.addKodik(embed,"Дубляж");p.addKodik(embed.replace("123/","456/"),"Другая студия");
        failed.add(embed);failed.add(libLink);
        assert Anime.vost(p.choices.get(p.next(failed)).url);
        failed.add(Anime.CDN+"321.mp4");failed.add(Anime.CDN+"720/321.mp4");assert p.next(failed)<0;
        p.prefs.edit().remove(Anime.prefKey(p)).apply();
        System.out.println("Voice policy passed: exact season, split cour, dub, HTTPS, blocked, unavailable, same-host failover");
        live(lib);
    }
}
