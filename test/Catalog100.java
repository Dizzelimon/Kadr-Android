package app.kadr;
import android.content.Context;
import java.util.*;
import java.nio.file.*;
/** Export only built-in candidates using a fresh test profile. No personal lists or history. */
public class Catalog100 {
    static Set<String> names=new HashSet<>();
    static Library l;
    static void group(String key,int limit,java.util.function.Predicate<Library.Film> accept)throws Exception{
        for(Library.Film f:l.films){
            if(!accept.test(f)||!names.add(f.normalizedTitle))continue;
            int pair=f.series?10001:0;
            PlayPlan p=new PlayPlan(l,f,pair,null);
            Anime.Release av=Anime.match(p);
            if(av!=null){
                String snapshots=System.getenv("VOICE_SAMPLES");
                if(snapshots==null){
                    Thread.sleep(1200);
                    ProviderHub.merge(p,Anime.vost(p,480,Anime::read));
                }else{
                    Path file=Paths.get(snapshots,"avp"+av.vost+".json");
                    ProviderHub.merge(p,Anime.vost(p,480,(url,b)->new String(Files.readAllBytes(file),"UTF-8")));
                }
            }
            String url="",route="none";
            int index=p.next(Collections.emptySet());
            if(index>=0){
                PlayPlan.Pick pick=p.choices.get(index);
                if(pick.embed==null&&pick.url.startsWith("https://")){route="direct";url=pick.url;}
                else route="embed";
            }else if(!p.choices.isEmpty()||!Channels.label(f).isEmpty())route="manual";
            System.out.println(String.join("\t",key,f.id,f.title.replace("\t"," "),""+pair,route,url));
            if(--limit==0)return;
        }
        throw new AssertionError(key+" short by "+limit);
    }
    public static void main(String[] args)throws Exception{
        l=new Library(new Context());
        group("archive",30,f->!FilmArchive.file(f).isEmpty());
        group("series",10,f->f.id.startsWith("tv-")&&f.series&&!Anime.mapped(f.id));
        group("anime",20,f->f.series&&Anime.mapped(f.id));
        group("animation",10,f->f.id.startsWith("ru-"));
        group("mosfilm",10,f->f.id.startsWith("mf-")&&!f.series);
        group("movies",10,f->f.id.startsWith("kp-")&&!f.series);
        group("channel",10,f->!Channels.label(f).isEmpty());
        if(names.size()!=100)throw new AssertionError();
    }
}
