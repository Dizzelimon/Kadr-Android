package app.kadr;

import android.content.Context;
import org.json.*;
import java.util.*;

public final class AlphaEight {
    static JSONObject link(String url,String studio,int quality)throws Exception{
        return new JSONObject().put("url","https://"+url).put("studio",studio).put("quality",quality).put("lang","ru");
    }
    static String catalog(int number,JSONArray variants)throws Exception{
        JSONObject episode=new JSONObject().put("ep",number).put("variants",variants);
        JSONObject season=new JSONObject().put("season",1).put("episodes",new JSONArray().put(episode));
        JSONObject row=new JSONObject().put("id","caminandes").put("kp",12345).put("type","series")
            .put("seasons",new JSONArray().put(season));
        return new JSONObject().put("links",new JSONArray().put(row)).toString();
    }
    static List<ProviderHub.Entry> load(PlayPlan p,String body)throws Exception{
        return ProviderHub.read("https://media.example.org/{kp}/{season}/{ep}","12345",p,u->{
            assert u.endsWith("/12345/1/7");return body;
        });
    }
    static PlayPlan.Pick next(PlayPlan p,Set<String> failed){
        int n=p.next(failed);return n<0?null:p.choices.get(n);
    }
    static void episodes(Library l)throws Exception{
        Library.Film f=l.find("caminandes");
        l.prefs.edit().putString("studio","Второй").apply();
        PlayPlan p=new PlayPlan(l,f,10007,null);
        Set<String> failed=new HashSet<>();
        assert p.choices.isEmpty();
        JSONArray first=new JSONArray().put(link("a.example.org/S01E06.mp4","Первый",720));
        assert load(p,catalog(6,first)).isEmpty();
        assert load(p,catalog(7,first)).isEmpty();
        JSONArray group=new JSONArray()
            .put(link("a.example.org/1x07.mp4","Третий",360))
            .put(link("b.example.org/S01E07.mp4","Второй",720)
                .put("markers",new JSONObject().put("opening",AlphaSeven.span(1,81))))
            .put(link("b.example.org/S1E7_hd.mp4","Второй",1080))
            .put(link("bad.example.org/7.mp4","Второй",1080).put("ads",true));
        String valid=catalog(7,group);
        assert load(p,valid.replace("12345","22222")).isEmpty();
        assert load(p,valid.replace("caminandes","another")).isEmpty();
        List<ProviderHub.Entry> result=load(p,valid);
        assert result.size()==4:result.size();
        ProviderHub.merge(p,result,true);
        PlayPlan.Pick pick=next(p,failed);
        assert p.studio(pick).equals("Второй")&&p.quality(pick.url).equals("720p"):pick.url;
        assert p.markers.size()==1&&p.markers.get(pick.url).opening.end==81000;
        failed.add(pick.url);
        assert next(p,failed).url.startsWith("https://a.example.org/");
        assert !p.markers.containsKey(next(p,failed).url);
        assert p.choices.get(3).url.contains("bad.example.org");
        JSONArray flat=SourceCatalog.read(new JSONObject(valid));
        l.prefs.edit().putString("variants72:"+p.key,flat.toString()).apply();
        ServiceRegistry.CUSTOM.mode(l.prefs,ServiceRegistry.MANUAL);
        p=new PlayPlan(l,f,10007,null);
        assert p.choices.size()==4&&next(p,failed)==null&&p.manualOnly(p.choices.get(0));
        ServiceRegistry.CUSTOM.mode(l.prefs,ServiceRegistry.OFF);
        assert new PlayPlan(l,f,10007,null).choices.isEmpty();
        ServiceRegistry.CUSTOM.mode(l.prefs,ServiceRegistry.AUTO);
        p=new PlayPlan(l,f,10007,null);
        assert p.choices.size()==4&&p.markers.size()==1&&p.hasStudios();
        String legacy="{\"links\":[{\"id\":\"caminandes\",\"season\":1,\"ep\":7,\"url\":\"https://media.example.org/movie.mp4\"}]}";
        assert load(p,legacy).size()==1;
        for(String flag:new String[]{"is_trailer","is_preview","is_reaction","is_paid","is_short","is_blocked","is_livestream"}){
            String marked=valid.replace("\"seasons\":","\""+flag+"\":true,\"seasons\":");
            assert load(p,marked).isEmpty():flag;
        }
        for(String bad:new String[]{"season\":2","ep\":8","id\":\"other\"","is_allowed_embedding\":false","expiresAt\":1"}){
            String changed=valid.replace("\"url\":","\""+bad+",\"url\":");
            assert load(p,changed).isEmpty():bad;
        }
        assert load(p,valid.replace("1x07","reactions/1x07")).size()==3;
        assert load(p,valid.replace("\"seasons\":","\"description\":\"watching for the very first time\",\"seasons\":")).isEmpty();
        try{
            SourceCatalog.read(new JSONObject("{\"links\":[{\"url\":\"a\",\"variants\":[]}]}"));
            throw new AssertionError("mixed leaf and group");
        }catch(JSONException expected){}
    }
    static void policy(Library l)throws Exception{
        PlayPlan p=new PlayPlan(l,l.find("caminandes"),10007,null);
        for(String bad:new String[]{"Серия 8","Эпизод 6","S1E7 S2E7","1 сезон 8 серия","Сезон 2 серия 7","2 сезон","1x07 2x07",
                "S01E07-E08","Серии 7–9","S01E07 · комментарии стримера","Р.е.а.к.ц.и.я","watching for the very first time"}){
            assert Program.reject(bad,p):bad;
        }
        for(String ok:new String[]{"Серия 7","Сезон 1 серия 7","01 сезон 07 серия","1x07","S01E007","640x360","1080p","Кинопоказ"}){
            assert !Program.reject(ok,p):ok;
        }
        for(String path:new String[]{"reaction","reviews","трейлер","teaser","watchalong","обзор","preview","recap"})
            assert Program.promoUrl("https://video.example.org/"+path+"/full.mp4"):path;
        assert !Program.promoUrl("https://video.example.org/movie.mp4?token=review");
        assert !Program.wrongPath("https://video.example.org/1x07/640x360.mp4",p);
        assert Program.wrongPath("https://video.example.org/1x07/S02E07.mp4",p);
        assert ServiceRegistry.serviceFailure(new Exception(new java.net.SocketTimeoutException()));
        assert !ServiceRegistry.serviceFailure(new java.io.FileNotFoundException());
        assert !ServiceRegistry.serviceFailure(new javax.net.ssl.SSLHandshakeException("TLS"));
        assert ServiceRegistry.values().length==9;
        l.prefs.edit().putBoolean("provider1",false).apply();
        assert ServiceRegistry.RUTUBE.mode(l.prefs)==ServiceRegistry.OFF&&(l.mask()&2)==0;
        ServiceRegistry.RUTUBE.mode(l.prefs,ServiceRegistry.MANUAL);
        assert (l.mask()&2)!=0&&ServiceRegistry.RUTUBE.mode(l.prefs)==ServiceRegistry.MANUAL;
        Library.Film movie=l.find("kp-42350");
        assert FilmArchive.file(movie).endsWith(".webm");
        ServiceRegistry.COMMONS.mode(l.prefs,ServiceRegistry.MANUAL);
        PlayPlan plan=new PlayPlan(l,movie,0,null);
        assert plan.choices.stream().anyMatch(a->a.url.startsWith(FilmArchive.CDN)&&plan.manualOnly(a));
        ServiceRegistry.COMMONS.mode(l.prefs,ServiceRegistry.OFF);
        assert new PlayPlan(l,movie,0,null).choices.stream().noneMatch(a->a.url.startsWith(FilmArchive.CDN));
        String vk="https://vk.ru/video-211136476_456240041";
        PlayPlan unknown=new PlayPlan(l,l.find("caminandes"),20005,null);
        unknown.offer(Streams.convert(vk,"Полное видео",200),0);
        assert unknown.choices.size()==1&&unknown.manualOnly(unknown.choices.get(0));
        unknown.trustStudio(vk);
        assert !unknown.manualOnly(unknown.choices.get(0));
        ServiceRegistry.VK.mode(l.prefs,ServiceRegistry.MANUAL);
        assert unknown.manualOnly(unknown.choices.get(0));
    }
    public static void main(String[] args)throws Exception{
        Library l=new Library(new Context());
        episodes(l);policy(l);
        System.out.println("Alpha 8 PASS: nested and flat catalogs, exact episode, preferred dub, distinct host, markers, 9 services, manual mode, rejections");
    }
}
