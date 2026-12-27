package app.kadr;
import java.util.*;
import android.content.Context;
import org.json.*;

public class SearchTest {
    public static void main(String[] args)throws Exception{
        Library lib=new Library(new Context());
        assert lib.films.size()>=100000;
        Set<String> ids=new HashSet<>();
        for(Library.Film f:lib.films)assert ids.add(f.id):f.id;
        Library.Film film=lib.find("kp-41519"),sequel=lib.find("kp-41520"),hero=lib.find("kp-976642");
        assert new Library.Search("Балабанов").rank(film)>=0;
        assert new Library.Search("бодров").rank(film)>=0;
        assert hero.year==2017&&Streams.get(hero,0).size()==2;
        assert Streams.get(lib.find("channel-5d9f73805f"),0).isEmpty();
        assert Streams.get(hero,0).stream().noneMatch(c->c.kind.equals("page"));
        List<Streams.Choice> picks=Streams.get(film,0);
        assert picks.size()>=2;
        lib.prefer("rt");lib.sortVideo(picks);
        assert picks.get(0).kind.equals("rt");
        lib.noteAd();lib.noteAd();lib.sortVideo(picks);assert picks.get(0).kind.equals("rt");
        lib.prefer("auto");lib.sortVideo(picks);assert picks.get(0).kind.equals("yt");
        List<Library.Film> similar=lib.recommend(film);
        assert !similar.contains(film)&&similar.subList(0,5).contains(sequel);
        lib.rate(sequel,-1);
        assert !lib.recommend(film).contains(sequel);
        lib.rate(sequel,0);
        lib.rate(film,1);lib.toggleSaved(film);lib.recordStream(film,0,57);
        assert lib.recommend(null).stream().limit(12).anyMatch(f->f.director.contains("Балабанов"));
        assert lib.recommend(null,false).stream().noneMatch(f->Streams.embedded(f)||!f.episodes.isEmpty());
        lib.network(false);assert !lib.network();
        String id="abcdefghijk";
        String page="{\"videoRenderer\":{\"videoId\":\""+id+"\",\"title\":{\"runs\":[{\"text\":\"Брат (фильм в HD)\"}]},\"lengthText\":{\"simpleText\":\"1:35:24\"}}}";
        List<Finder.Hit> results=Finder.parse(0,page,"Брат",1997,100,0,0,true);
        assert results.size()==1&&results.get(0).seconds==5724;
        String mobile=page.replace("videoRenderer","videoWithContextRenderer").replace("title","headline").replace("\"","\\x22");
        assert Finder.parse(0,mobile,"Брат",1997,100,0,0,true).size()==1;
        for(String invalid:new String[]{"Брат 2","Брат обзор","Брат 1998","Брат. Как снимали фильм","Брат 3 (1997)"}){
            assert Finder.parse(0,page.replace("Брат (фильм в HD)",invalid),"Брат",1997,100,0,0,true).isEmpty():invalid;
        }
        assert Finder.parse(0,page.replace("1:35:24","2:45"),"Брат",1997,100,0,0,true).isEmpty();
        String doc="{\"response\":{\"docs\":[{\"title\":\"Solaris\",\"identifier\":\"safe_id\"},{\"title\":\"Solaris\",\"identifier\":\"../unsafe\"}]}}";
        assert Finder.parse(2,doc,"Solaris",0,0,0,0,false).size()==1;
        System.out.println("Verified "+ids.size()+" cards, filters, ranking, watch history, source priority, search responses and exclusions.");
    }
}
