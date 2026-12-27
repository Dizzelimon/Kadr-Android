package app.kadr;
import java.util.*;
import org.json.*;
import android.content.Context;

public final class Eight {
    static StreamProbe.Reply reply(int code,String type,String data)throws Exception {
        return new StreamProbe.Reply(code,type,data.getBytes("UTF-8"));
    }
    public static void main(String[] args)throws Exception{
        assert Rules.flicksLink("https://www.kinopoisk.me/series/404900/");
        assert !Rules.flicksLink("https://kinopoisk.ru/film/123?kinopoisk.me/");
        assert !Rules.flicksLink("https://kinopoisk.me.example.org/film/123/");
        Library lib=new Library(new Context());
        lib.prefs.edit().putString("studio","TestStudio").apply();
        PlayPlan p=new PlayPlan(lib,lib.find("tv-169"),10001,null);
        String a="https://first.example.org/list.json",b="https://second.example.org/{type}/{kp}/{season}/{ep}.json";
        String base="https://media.example.org/",good=base+"full.mp4",bad=base+"lost.mp4";
        JSONObject row=new JSONObject().put("kp","404900").put("season",1).put("ep",1).put("type","series")
            .put("url",good).put("duration",3486).put("studio","TestStudio").put("ru",true);
        JSONArray rows=new JSONArray().put(row);
        for(Object[] change:new Object[][]{{"ep",2},{"season",2},{"kp","1"},{"url",base+"trailer.mp4"},{"duration",90},{"expiresAt",100},{"type","film"},{"title","Трейлер"}})
            rows.put(new JSONObject(row.toString()).put((String)change[0],change[1]));
        String json=new JSONObject().put("links",rows).toString();
        List<ProviderHub.Entry> results=ProviderHub.collect(a+"\n"+b,"404900",p,u->{
            if(u.equals(a))return "{\"links\":[{\"id\":\"tv-169\",\"season\":1,\"ep\":2,\"url\":\""+bad+"\"}]}";
            assert u.equals("https://second.example.org/series/404900/1/1.json");
            return json;
        });
        assert results.size()==1:results.size();
        assert results.get(0).ru&&results.get(0).url.equals(good);
        ProviderHub.merge(p,results);
        p.add(bad,"TestStudio",5000,true,false);p.sort();
        StreamProbe.Reply missing=reply(404,"",""),ok=reply(206,"video/mp4","1234ftyp"),
            manifest=reply(200,"","#EXTM3U\n#EXTINF:4\nchunk.ts\n"),html=reply(200,"","<html>error");
        Set<String> failed=ProviderHub.missing(Arrays.asList(bad,good),(u,n)->u.equals(bad)?missing:ok);
        assert failed.equals(Collections.singleton(bad));
        assert p.choices.get(PlayPlan.best(p.choices,failed)).url.equals(good);
        assert StreamProbe.check(base+"a.m3u8",(u,n)->u.equals(base+"chunk.ts")?missing:manifest)==StreamProbe.Status.MISSING;
        assert StreamProbe.check(base+"a.m3u8",(u,n)->u.equals(base+"chunk.ts")?ok:manifest)==StreamProbe.Status.MEDIA;
        assert StreamProbe.check(good,(u,n)->html)==StreamProbe.Status.MISSING;
        assert StreamProbe.check(good,(u,n)->{throw new java.io.IOException();})==StreamProbe.Status.UNKNOWN;
        assert ProviderHub.collect(a+"\n"+b,"404900",p,u->{if(u.equals(a))throw new java.io.IOException();return json;}).size()==1;
        for(String url:new String[]{"http://example.org/a","https://127.0.0.1/a","https://{kp}.example.org/a"}){
            try{ProviderHub.addresses(url);throw new AssertionError(url);}catch(IllegalArgumentException expected){}
        }
        System.out.println("Eight OK: exact episode, fallback, studio, HLS, promo filters, Flicksbar");
    }
}
