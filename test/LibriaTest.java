package app.kadr;

import android.content.Context;
import java.util.*;
import java.nio.file.*;
import org.json.*;

public final class LibriaTest {
    static JSONObject release(int id,int year,String title,int ep)throws Exception{
        String path="https://cache.libria.fun/videos/media/ts/"+id+"/"+ep+"/";
        JSONObject part=new JSONObject().put("ordinal",ep).put("release_id",id).put("duration",1440);
        for(int h:new int[]{480,720,1080})part.put("hls_"+h,path+h+"/abcdef1234567890.m3u8");
        return new JSONObject().put("id",id).put("type",new JSONObject().put("value","TV"))
            .put("year",year).put("is_blocked_by_geo",false).put("is_blocked_by_copyrights",false)
            .put("name",new JSONObject().put("main",title)).put("episodes",new JSONArray().put(part));
    }
    public static void main(String[] args)throws Exception{
        Context ctx=new Context();
        Library lib=new Library(ctx);
        PlayPlan p=new PlayPlan(lib,lib.find("tv-59698"),10013,null);
        JSONObject data=release(9259,2022,"Семья шпиона. Часть 2",1);
        ProviderHub.Read read=u->{assert u.endsWith("/9259");return data.toString();};
        ProviderHub.Entry entry=Libria.find(p,0,read);
        assert entry!=null&&entry.ru&&entry.url.contains("/9259/1/720/");
        assert Libria.find(p,480,read).url.contains("/480/");
        assert Libria.find(p,Integer.MAX_VALUE,read).url.contains("/1080/");
        assert Libria.find(p,360,read)==null;
        assert Libria.find(new PlayPlan(lib,p.film,10014,null),0,read)==null;
        assert Libria.find(new PlayPlan(lib,p.film,40001,null),0,read)==null;
        assert PlayPlan.guide(ctx,p.film).get(1).size()==25;
        assert Libria.find(p,0,u->new JSONObject(data.toString()).put("is_blocked_by_geo",true).toString())==null;
        assert Libria.find(p,0,u->new JSONObject(data.toString()).put("is_blocked_by_copyrights",true).toString())==null;
        assert Libria.find(p,0,u->data.toString().replace("libria.fun","libria.fun.example.org"))==null;
        assert Libria.find(p,0,u->data.toString().replace("/9259/1/","/9259/2/"))==null;
        PlayPlan other=new PlayPlan(lib,lib.find("tv-63451"),10001,null);
        JSONObject title=release(123,2022,other.film.title,1);
        assert Libria.find(other,0,u->u.contains("search")?"["+title+"]":title.toString())!=null;
        assert Libria.match(other,u->"["+title+","+release(456,2022,other.film.title,1)+"]")==null;
        assert Libria.match(other,u->"["+release(456,2023,other.film.title,1)+"]")==null;
        String next="https://media.example.org/backup.mp4";
        ProviderHub.merge(p,Arrays.asList(entry,new ProviderHub.Entry(next,"Другой",false,false)));
        StreamProbe.Reply manifest=new StreamProbe.Reply(200,"","#EXTM3U\nchunk.ts\n".getBytes("UTF-8"));
        Set<String> failed=ProviderHub.missing(Arrays.asList(entry.url,next),(u,n)->u.equals(entry.url)?
            manifest:new StreamProbe.Reply(u.endsWith(".ts")?403:206,"video/mp4",new byte[]{1}));
        assert failed.contains(entry.url)&&p.choices.get(PlayPlan.best(p.choices,failed)).url.equals(next);
        System.out.println("Libria checks OK: season split, quality, policy flags, host, ambiguous matches and forbidden segment fallback");
        String dir=System.getenv("LIBRIA_SAMPLES");
        if(dir==null)return;
        int verified=0;
        for(Libria.Release r:Libria.map){
            Library.Film f=lib.find(r.card);
            assert f!=null:r.card;
            String raw=new String(Files.readAllBytes(Paths.get(dir,r.id+".json")),"UTF-8");
            for(int ep=r.first;ep<=r.last;ep++){
                PlayPlan plan=new PlayPlan(lib,f,PlayPlan.pair(r.season,ep),null);
                ProviderHub.Entry item=Libria.find(plan,720,u->raw);
                assert item!=null:r.id+" "+r.card+" "+ep;
                ProviderHub.merge(plan,Collections.singletonList(item));
                assert plan.choices.stream().anyMatch(x->x.url.equals(item.url)):item.url;
                verified++;
            }
        }
        System.out.println("Verified "+verified+" exact episode/movie entries across "+Libria.map.length+" mappings");
    }
}
