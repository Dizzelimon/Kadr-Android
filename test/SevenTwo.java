package app.kadr;
import android.content.Context;
import java.util.*;
import org.json.*;

public class SevenTwo {
    public static void main(String[] args)throws Exception{
        Context c=new Context();Library lib=new Library(c);
        Library.Film movie=lib.find("tears-of-steel"),series=lib.find("caminandes");
        PlayPlan local=new PlayPlan(lib,movie,0,null);
        assert local.choices.get(0).url.equals("asset:video/tears-of-steel.mp4");
        assert PlayPlan.pairAt(series,1)==10002;
        assert PlayPlan.indexOf(series,1,2)==1;
        assert PlayPlan.indexOf(series,2,1)==-1;
        assert PlayPlan.guide(c,series).get(1).contains(2);
        assert PlayPlan.episodeTag("https://cdn.example.org/a/S02E005.mp4?x=12")==20005;
        assert PlayPlan.episodeTag("https://cdn.example.org/a/01x12.mp4")==10012;
        assert PlayPlan.episodeTag("https://cdn.example.org/a/1920x1080.mp4")==0;
        String key=series.id+":2:5";
        JSONArray choices=new JSONArray();
        for(String line:new String[]{"S02E005-alt.mp4","S02E005-ads.m3u8","S03E05.mp4","S02E005-best.mpd","S02E005-alt.mp4","S02E004.mp4","en.mp4"}){
            choices.put(new JSONObject().put("url","https://cdn.example.org/"+line).put("ru",!line.startsWith("en"))
                .put("studio",line.contains("alt")?"Второй":line.startsWith("en")?"Original":"Любимый").put("ads",line.contains("ads")));
        }
        choices.put(new JSONObject().put("url","http://cdn.example.org/S02E005.mp4"));
        choices.put(new JSONObject().put("url","https://cdn.example.org/mismatch.mp4").put("ep",7));
        lib.prefs.edit().putString("studio","любимый").putString("variants72:"+key,choices.toString()).putInt("at72:"+series.id,20005).apply();
        PlayPlan test=new PlayPlan(lib,series,20005,null);
        assert test.idx<0&&test.part<0;
        assert PlayPlan.initial(c,lib,series)==20005;
        assert test.choices.size()==4:test.choices.size();
        Set<String> failed=new HashSet<>();
        for(String suffix:new String[]{"best.mpd","alt.mp4","en.mp4","ads.m3u8"}){
            int i=PlayPlan.best(test.choices,failed);
            assert i>=0&&test.choices.get(i).url.endsWith(suffix):suffix;
            failed.add(test.choices.get(i).url);
        }
        assert PlayPlan.best(test.choices,failed)==-1;
        assert new PlayPlan(lib,series,20004,null).choices.isEmpty();
        assert !Rules.validate("http://example.org/a.mp4");
        assert !Rules.validate("https://kinopoisk.me/film/1111/");
        assert !Rules.validate("https://localhost/1.m3u8");
        assert new PlayPlan(lib,series,20005,"https://cdn.example.org/override.mp4").choices.get(0).url.endsWith("override.mp4");
        // A season with a gap must still address ep 3, even when the first provider lacks it.
        JSONArray eps=new JSONArray();
        eps.put(new JSONObject().put("season",2).put("ep",1).put("url","https://one.example.org/S02E01.mp4"));
        JSONArray third=new JSONArray()
            .put(new JSONObject().put("url","https://one.example.org/S02E01.mp4").put("ru",true))
            .put(new JSONObject().put("url","https://two.example.org/S02E03.mp4").put("lang","ru"))
            .put(new JSONObject().put("url","https://three.example.org/S02E03.m3u8").put("lang","ru"));
        eps.put(new JSONObject().put("season",2).put("ep",3).put("sources",third));
        JSONArray input=new JSONArray().put(new JSONObject().put("title","Пример").put("series",true).put("episodes",eps));
        Playlists.Batch imported=Playlists.parse(input.toString().getBytes("UTF-8"));
        Library.Film sparse=new Library.Film(imported.rows.getJSONObject(0),true);
        assert PlayPlan.pairAt(sparse,1)==20003;
        assert PlayPlan.indexOf(sparse,2,2)<0;
        assert Guide.next(PlayPlan.guide(c,sparse),2,1)==20003;
        PlayPlan exact=new PlayPlan(lib,sparse,20003,null);
        assert exact.choices.size()==2;
        assert exact.choices.get(0).url.equals("https://two.example.org/S02E03.mp4");
        assert new PlayPlan(lib,sparse,20002,null).choices.isEmpty();
        exact.successful(exact.choices.get(1));
        assert new PlayPlan(lib,sparse,20003,null).choices.get(0).url.equals("https://three.example.org/S02E03.m3u8");
        String export=Backup.write(lib,Profiles.web(c));
        assert !export.contains("https://")&&!export.contains("stable:")&&!export.contains("variants72:");
        lib.prefs.edit().remove("at72:"+series.id).apply();
        Backup.restore(export,lib,Profiles.web(c));
        assert PlayPlan.initial(c,lib,series)==20005;
        System.out.println("7.2 passed: sparse season, missing primary, exact backup, remembering a working source, progress restore");
        System.out.println("7.2 passed: exact episode, missing row, no cross-season fallback, favorite studio, RU, ad flag, retries, duplicates, HTTPS, manual source");
    }
}
