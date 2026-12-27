package app.kadr;

import android.content.Context;
import java.util.*;
import org.json.*;
public class SevenOne {
    public static void main(String[] args)throws Exception{
        assert Rules.id("41519",false).equals("41519");
        assert Rules.id("https://www.kinopoisk.ru/film/41519/?utm_source=share",false).equals("41519");
        assert Rules.id("https://kinopoisk.me/series/655800#abc",true).equals("655800");
        assert Rules.id("https://kinopoisk.me/series/655800/",false).isEmpty();
        assert Rules.link("655800",true).equals("https://www.kinopoisk.me/series/655800/");
        assert Rules.allow("https://fbfind.online/series/655800/","655800",true);
        assert Rules.allow("https://fbfind.online/watch?id=32898","32898",false);
        assert Rules.allow("https://fbfind.online/watch?id=404900","404900",true);
        for(String bad:new String[]{"https://fbfind.online/watch?id=404901","https://fbfind.online/watch?id=404900&next=1",
            "https://fbfind.online/watch?id=404900#x","https://fbfind.online/watch?id=404900&id=12",
            "https://kinopoisk.me/watch?id=404900","https://fbfind.online.evil.org/watch?id=404900",
            "http://fbfind.online/watch?id=404900","https://fbfind.online/watch?id=404900%26x"})
            assert !Rules.allow(bad,"404900",true):bad;
        for(String raw:new String[]{"","0","-1","/film/1234","https://kinopoisk.ru.evil.org/film/41519/",
                "http://kinopoisk.ru/film/41519","https://kinopoisk.ru@other.tld/film/41519","https://kinopoisk.ru/film/12/other","javascript:alert(1)"}){
            assert Rules.id(raw,false).isEmpty();
        }
        for(String bad:new String[]{"https://kinopoisk.me:82/film/41519","https://fbfind.online@a.org/film/41519",
                "https://fbfind.online/film/415190","https://fbfind.online/series/41519","https://fbfind.online/film/41519/?u=test",
                "https://fbfind.online/film/41519/../","https://example.com","intent://test","file:///a","http://kinopoisk.me/film/41519"}){
            assert !Rules.allow(bad,"41519",false):bad;
        }
        for(String url:new String[]{"https://example.org/t.mp4","https://cdn.example.org/t.m3u8","https://cdn.example.org/t.mpd","https://vk.ru/video-1_22","https://youtu.be/AbCdEfG1234"})assert Rules.validate(url):url;
        for(String url:new String[]{"https://localhost/t.mp4","https://example.com/a.html","https://example.com/a.mp4?token=abc","file:///data/a.mp4","http://example.com/a.mp4","https://127.0.0.1/data.mp4"})assert !Rules.validate(url):url;
        Context c=new Context();Library l=new Library(c);
        assert Arrays.equals(Ids.get(c,"tv-305"),new String[]{"655800","tt2085059"});
        assert Ids.get(c,"tv-6516")[0].equals("838050");
        assert Ids.get(c,"imdb-tt2085059")[0].equals("655800");
        assert Ids.get(c,"kp-41519")[0].equals("41519");
        assert "tv-305".equals(Ids.lookup(c,"series-655800"));
        assert Ids.get(c,"bogus")[0].isEmpty();
        assert new Library.Search("Уэнсдэй").rank(l.find("tv-53647"))>=0;
        assert new Library.Search("Последние из нас").rank(l.find("tv-46562"))>=0;
        Library.Film mirror=l.find("tv-305");
        String before=Backup.write(l,Profiles.web(c));
        TreeMap<Integer,TreeSet<Integer>> guide=Guide.local(c,mirror,"");
        assert Guide.count(c,mirror)==32;
        assert guide.size()==7&&guide.get(7).size()==6;
        assert Guide.next(guide,6,5)==70001;
        assert Guide.next(guide,7,6)==0;
        assert Guide.local(c,mirror,"[[8,1],[8,1],[1,-1],[0,2]]").get(8).size()==1;
        assert mirror.parts.size()==10&&Streams.season(mirror.parts.get(0))==6;
        assert Backup.write(l,Profiles.web(c)).equals(before);
        l.prefs.edit().putString("kp:tv-305","100000").putString("studio","LostFilm").apply();
        assert "100000".equals(Ids.get(c,"tv-305")[0]);
        Profiles.state(c).edit().putString("profile","-guest2").apply();
        assert "655800".equals(Ids.get(c,"tv-305")[0]);
        List<Streams.Choice> versions=new ArrayList<>();
        versions.add(new Streams.Choice("Other","A","yt",10));
        versions.add(new Streams.Choice("Сериал · LOSTFILM","B","rt",1));
        l.sortVideo(versions);assert versions.get(0).url.equals("B");
        assert CaptionTranslation.endpoint("https://example.org/translate");
        assert !CaptionTranslation.endpoint("https://example.org/translate?key=secret");
        assert !CaptionTranslation.endpoint("http://example.org/translate");
        List<String> lines=Collections.nCopies(54,"hello");List<Integer> marks=new ArrayList<>();
        List<String> ru=CaptionTranslation.russian(lines,payload->{
            JSONObject r=new JSONObject(payload);
            assert r.getString("target").equals("ru");
            int n=r.getJSONArray("q").length();assert n>0&&n<=24;
            return new JSONObject().put("translatedText",new JSONArray(Collections.nCopies(n,"привет"))).toString();
        },marks::add);
        assert marks.equals(Arrays.asList(24,48,54));
        assert ru.size()==54&&ru.get(53).equals("привет");
        boolean failed=false;
        try{CaptionTranslation.russian(lines,v->"{\"translatedText\":[\"ошибка\"]}",marks::add);}catch(Exception ex){failed=true;}
        assert failed;
        System.out.println("7.1 passed: URL parsing, redirects, provider links, voice order, TV/IMDb mapping, alternate titles, guide, profile, backup, simulated translation batches");
    }
}
