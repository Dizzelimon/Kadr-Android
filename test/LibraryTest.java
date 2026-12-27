package app.kadr;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.*;
import org.json.*;

public class LibraryTest {
    static List<Finder.Hit> query(String name,String author,String description,int time,int season,int number)throws Exception{
        JSONObject video=new JSONObject().put("id","0112233445566778899aabbccddeeff0").put("title",name)
            .put("author",new JSONObject().put("name",author)).put("description",description).put("duration",time);
        return Finder.parse(1,new JSONObject().put("results",new JSONArray().put(video)).toString(),season>0?"Во все тяжкие":"Брат",season>0?2008:1997,season>0?48:100,season,number,true);
    }
    public static void main(String[]args)throws Exception{
        Context c=new Context();
        Library l=new Library(c);
        assert l.films.size()>=112500;
        Library.Film tv=l.find("tv-169"),movie=l.find("kp-41519"),files=l.find("caminandes");
        assert l.status(movie)==0;
        l.status(movie,1);l.toggleSaved(movie);l.shelf(movie,"Лучшее");l.stars(movie,9);
        assert l.saved(movie)&&l.status(movie)==1&&l.stars(movie)==9&&l.shelf(movie).equals("Лучшее");
        l.recordStream(movie,0,21);assert l.status(movie)==2&&l.history(true).contains(movie);
        l.streamComplete(movie,0,false);assert l.status(movie)==3&&!l.history(true).contains(movie);
        assert !l.recommend(null).contains(movie);
        l.recordStream(movie,0,35);assert l.status(movie)==6;
        l.status(movie,4);assert !l.history(true).contains(movie);
        l.status(movie,5);assert !l.history(true).contains(movie);
        l.status(movie,3);l.addWatch(901);l.rate(movie,1);
        l.status(tv,1);l.recordStream(tv,0,18);l.streamComplete(tv,0,false);
        assert l.status(tv)==2&&l.partWatched(tv,0)&&!l.partWatched(tv,1);
        for(int i=1;i<tv.parts.size();i++)l.streamComplete(tv,i,false);
        assert l.status(tv)==3;
        l.status(files,1);l.progress(files,files.episodes.get(0),21000,80000,false);assert l.status(files)==2;
        for(Library.Episode e:files.episodes)l.progress(files,e,80000,80000,true);
        assert l.status(files)==3;
        Library.Film personal=l.addMedia("Импорт","https://example.org/movie.mp4?demo=true",false,false);
        l.status(personal,1);
        SharedPreferences web=new SharedPreferences();web.edit().putInt("time:tv-169.0.0.0",45).apply();
        String backup=Backup.write(l,web);
        assert !backup.contains("example.org")&&!backup.contains("personal");
        Library fresh=new Library(new Context());SharedPreferences web2=new SharedPreferences();
        Backup.restore(backup,fresh,web2);
        assert fresh.status(movie)==3&&fresh.stars(movie)==9&&fresh.shelf(movie).equals("Лучшее")&&fresh.saved(movie);
        assert fresh.partWatched(tv,61)&&fresh.watchTime()==901&&web2.getInt("time:tv-169.0.0.0",0)==45;
        JSONObject invalid=new JSONObject(backup);invalid.getJSONObject("library").put("personal","[]");
        try{Backup.restore(invalid.toString(),fresh,web2);throw new AssertionError();}catch(Exception expected){}
        List<Streams.Choice> list=Streams.get(movie,0);int original=list.size();
        l.reject(list.get(0));l.sortVideo(list);assert list.size()==original-1;l.restoreSources();
        list=Streams.get(movie,0);l.sortVideo(list);assert list.size()==original;
        int plots=0;
        for(Library.Film f:l.films)if(f.id.startsWith("tv-")&&f.source().contains("tvmaze.com")&&!f.image.startsWith("https:")&&!f.image.isEmpty()){
            if(++plots%251==1){assert !f.synopsis(c).isEmpty():f.id;assert f.image().startsWith("https://static.tvmaze.com/");}
        }
        assert plots>=74425;
        for(String marker:new String[]{"РЕАКЦИЯ НА ФИЛЬМ","реагирую","пересказ","первая реакция","Смотрю впервые","смотрим вместе","стример смотрит","разбор концовки","трейлер","нарезка","краткий сюжет","reacting to","first time watching","movie commentary","watch-along","REACTS","reaction","реакт","film review","обзор","прохождение","разбор фильма","игра летсплей","подкаст","тизер"}){
            assert query("Брат 1997 "+marker,"","",6040,0,0).isEmpty():marker;
            assert query("Брат 1997",marker,"",6040,0,0).isEmpty():marker;
        }
        assert query("Брат 1997","Блог","Моя реакция на фильм...",6040,0,0).isEmpty();
        assert query("Брат 1997","Мосфильм","",6000,0,0).get(0).confidence>=90;
        assert query("Брат","Кино","",6000,0,0).get(0).confidence<90;
        assert query("Во все тяжкие S01E02","","",2820,1,2).get(0).confidence>=90;
        assert query("Во все тяжкие S01E03","","",2820,1,2).isEmpty();
        assert query("Во все тяжкие S01E02","","",100,1,2).isEmpty();
        assert !Trust.reject(new JSONObject().put("title","Цепная реакция (1996)"),"Цепная реакция");
        String metadata="{\"metadata\":{\"identifier\":\"abc\"},\"files\":[{\"name\":\"one film.mp4\",\"size\":3300000},{\"name\":\"../unsafe.mp4\",\"size\":4000000},{\"name\":\"two.mp4\",\"private\":true,\"size\":4400000},{\"name\":\"review.mp4\",\"size\":3000000}]}";
        List<ArchiveFiles.Item> items=ArchiveFiles.list("abc",metadata);
        assert items.size()==1&&items.get(0).url.endsWith("one%20film.mp4");
        assert ArchiveFiles.list("abc",new JSONObject(metadata).put("is_dark",true).toString()).isEmpty();
        System.out.println("Library, statuses, backup, episode completion, source rejection, TV plots, archive files and metadata filters passed");
    }
}
