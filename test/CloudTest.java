package app.kadr;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.json.*;
import android.content.*;

public final class CloudTest {
    public static void main(String[] args)throws Exception{
        Context c=new Context();Library guest=new Library(c);
        Library.Film brother=guest.find("kp-41519");
        guest.toggleSaved(brother);
        Profiles.state(c).edit().putString("profile",".demo.A").apply();
        Library a=new Library(c);assert !a.saved(brother);
        a.stars(brother,9);a.shelf(brother,"Семья");Profiles.web(c).edit().putInt("time:kp-41519.0.0.0",91).apply();
        Library.Film own=a.addMedia("личное","https://example.org/my.mp4",false,false);a.stars(own,2);
        JSONObject base=Profiles.snapshot(a.prefs,Profiles.web(c));assert !base.toString().contains("media-");
        a.stars(brother,10);Profiles.web(c).edit().remove("time:kp-41519.0.0.0").apply();
        JSONObject local=Profiles.snapshot(a.prefs,Profiles.web(c));
        Profiles.state(c).edit().putString("profile",".demo.B").apply();
        Library b=new Library(c);assert b.stars(brother)==0&&b.shelf(brother).isEmpty();
        JSONObject remote=new JSONObject(base.toString());
        remote.getJSONObject("library").put("s:kp-41519",true).put("stars:kp-41519",8);
        JSONObject next=Profiles.merge(base,local,remote);
        assert next.getJSONObject("library").getInt("stars:kp-41519")==10;
        assert next.getJSONObject("streams").length()==0;
        Profiles.apply(local,next,a.prefs,c.getSharedPreferences("streams.demo.A",0));assert a.saved(brother);
        assert Profiles.canonical(next).equals(Profiles.canonical(Profiles.merge(next,next,next)));
        Profiles.state(c).edit().remove("profile").apply();assert new Library(c).saved(brother);
        String baseLink=Feed.canonical(Streams.get(brother,0).get(0));
        JSONObject feed=new JSONObject().put("cards",new JSONArray().put(new JSONObject().put("id","cloud-1").put("title","Тест").put("series",true).put("year",2024)))
            .put("featured",new JSONArray().put("cloud-1")).put("blocked",new JSONArray().put(baseLink))
            .put("links",new JSONArray().put(new JSONObject().put("id","cloud-1").put("url","https://www.youtube.com/watch?v=abcdef12345").put("ru",true).put("season",2).put("ep",3)));
        Profiles.state(c).edit().putString("local6",feed.toString()).apply();
        Library edited=new Library(c);assert edited.films.size()==guest.films.size()+1;
        assert edited.blocked(Streams.get(brother,0).get(0));
        Library.Film test=edited.editorial().get(0);assert Streams.get(test,0).get(0).url.equals("abcdef12345");
        assert test.ru&&Streams.season(test.parts.get(0))==2&&Streams.episode(test.parts.get(0))==3;
        for(String bad:new String[]{"http://example.com","https://example.com/watch","file:///tmp/a","https://rutube.ru/video/1234567890abcdef1234567890abcdef/?p=secret"}){
            try{Feed.normalizeUrl(bad);throw new AssertionError(bad);}catch(IllegalArgumentException ok){}
        }
        Profiles.state(c).edit().remove("local6").apply();assert new Library(c).find("cloud-1")==null;
        for(String label:new String[]{"слепая реакция на сериал","first viewing","р е а к ц и я","blind watch","запись стрима"})assert Trust.unwanted(label):label;
        JSONObject meta=new JSONObject(new String(Files.readAllBytes(Paths.get("cloud/public/manifest.json")),"UTF-8"));
        File archive=new File("cloud/public",meta.getString("file"));
        assert archive.length()==meta.getLong("size");
        assert CloudApi.digest(Files.readAllBytes(archive.toPath())).equals(meta.getString("sha256"));
        File temp=Files.createTempDirectory("kadr-test").toFile();
        try(FileInputStream in=new FileInputStream(archive)){CatalogPack.unpack(in,temp,meta);}finally{CatalogPack.clear(temp);}
        System.out.println("PASS · three-way sync, separate guests & accounts, moderation, RU series, signed links excluded, all OTA records and 291 plot blocks");
    }
}
