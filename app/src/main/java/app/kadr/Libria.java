package app.kadr;

import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import java.net.*;
import java.io.*;

/** Public release data only. No scraping external players, cached tokens or implicit numbering. */
final class Libria {
    static final String API="https://anilibria.top/api/v1/";
    static final class Release {
        final String card,name;
        final int season,first,last,id,year,releaseFirst;
        Release(String key,int s,int start,int end,int release,int date,String title){
            this(key,s,start,end,release,date,title,1);
        }
        Release(String key,int s,int start,int end,int release,int date,String title,int firstOrdinal){
            releaseFirst=firstOrdinal;
            card=key;season=s;first=start;last=end;id=release;year=date;name=title;
        }
    }
    // TVmaze seasons may span multiple releases. Never index the returned episodes by array offset.
    static final Release[] map={
        new Release("rt-your_name",0,0,0,6826,2016,"Твоё имя"),
        new Release("tv-4201",1,1,12,1210,2015,"Ванпанчмен"),
        new Release("tv-4201",2,1,12,8335,2019,"Ванпанчмен 2"),
        new Release("tv-4201",3,1,12,10083,2025,"Ванпанчмен 3"),
        new Release("tv-2051",1,1,24,8674,2011,"Врата Штейна"),
        new Release("tv-48450",1,1,24,8789,2020,"Магическая битва"),
        new Release("tv-48450",2,1,23,9470,2023,"Магическая битва 2"),
        new Release("tv-48450",3,1,12,10088,2026,"Магическая битва 3"),
        new Release("tv-69956",1,1,28,9542,2023,"Провожающая в последний путь Фрирен"),
        new Release("tv-69956",2,1,10,10085,2026,"Провожающая в последний путь Фрирен 2"),
        new Release("tv-18260",1,1,12,2622,2016,"Моб Психо 100"),
        new Release("tv-18260",2,1,13,8033,2019,"Моб Психо 100 2"),
        new Release("tv-18260",3,1,12,9262,2022,"Моб Психо 100 3"),
        new Release("tv-59698",1,1,12,9161,2022,"Семья шпиона"),
        new Release("tv-59698",1,13,25,9259,2022,"Семья шпиона. Часть 2"),
        new Release("tv-59698",2,1,12,9535,2023,"Семья шпиона 2"),
        new Release("tv-59698",3,1,13,10029,2025,"Семья шпиона 3"),
        new Release("tv-64632",1,1,12,9600,2024,"Поднятие уровня в одиночку"),
        new Release("tv-64632",2,1,13,9839,2025,"Поднятие уровня в одиночку 2: Восстаньте из тени"),
        new Release("tv-1440",1,1,12,432,2014,"Токийский Гуль"),
        new Release("tv-1440",2,1,12,433,2015,"Токийский Гуль √A (ТВ-2)"),
        new Release("tv-1440",3,1,12,6089,2018,"Токийский Гуль: Перерождение"),
        new Release("tv-1440",4,1,12,6089,2018,"Токийский Гуль: Перерождение",13),
        new Release("tv-13615",1,1,13,2114,2016,"Моя геройская академия"),
        new Release("tv-13615",2,1,25,3950,2017,"Моя геройская академия 2"),
        new Release("tv-13615",3,1,25,6191,2018,"Моя геройская академия 3"),
        new Release("tv-13615",4,1,25,8480,2019,"Моя геройская академия 4"),
        new Release("tv-13615",5,1,25,8948,2021,"Моя геройская академия 5"),
        new Release("tv-13615",6,1,25,9260,2022,"Моя геройская академия 6"),
        new Release("tv-13615",7,1,21,9710,2024,"Моя геройская академия 7"),
        new Release("tv-13615",8,1,11,10031,2025,"Моя геройская академия: Финал"),
        new Release("tv-81686",1,1,13,9915,2025,"Моя геройская академия: Вне закона"),
        new Release("tv-81686",2,1,13,10098,2026,"Моя геройская академия: Вне закона 2"),
        new Release("tv-41469",1,1,26,8325,2019,"Клинок, рассекающий демонов"),
        new Release("tv-41469",2,1,7,9103,2021,"Клинок, Рассекающий Демонов: Бесконечный Поезд (ТВ)"),
        new Release("tv-41469",2,8,18,9093,2021,"Клинок, Рассекающий Демонов: Квартал Красных Фонарей"),
        new Release("tv-41469",3,1,11,9406,2023,"Клинок, Рассекающий Демонов: Деревня Кузнецов"),
        new Release("tv-41469",4,1,8,9660,2024,"Клинок, Рассекающий Демонов: Тренировка Хашира"),
        new Release("tv-5193",1,1,25,1337,2014,"Волейбол!!"),
        new Release("tv-5193",2,1,25,1217,2015,"Волейбол!! 2"),
        new Release("tv-5193",3,1,10,3052,2016,"Волейбол!! 3 Карасуно против Шираторизавы"),
        new Release("tv-5193",4,1,25,8546,2020,"Волейбол!! К вершине"),
        new Release("tv-2071",1,1,64,9528,2009,"Стальной алхимик: Братство"),
        new Release("tv-34013",1,1,13,5620,2018,"Виолетта Эвергарден"),
        // The channel guide uses years instead of seasons. Show the numbered release as a single list.
        new Release("tv-1505",1,1,50,10290,1999,"Ван-Пис"),
        // The channel guide uses years instead of seasons. Show the numbered release as a single list.
        new Release("tv-1905",1,1,361,8452,2004,"Блич")
    };
    static void guide(String card,Map<Integer,TreeSet<Integer>> result){
        for(Release r:map)if(r.card.equals(card)&&r.season>0)
            for(int i=r.first;i<=r.last;i++)Guide.put(result,r.season,i);
    }
    static boolean mapped(String id){for(Release r:map)if(r.card.equals(id))return true;return false;}
    static boolean eligible(PlayPlan p){
        if(p.film.personal)return false;
        for(Release r:map)if(r.card.equals(p.film.id))return true;
        return p.film.genres.contains("Аниме")&&p.film.year>0&&p.season<=1;
    }
    static boolean available(JSONObject o,boolean series){
        JSONObject type=o.optJSONObject("type");
        return type!=null&&(series?"TV":"MOVIE").equals(type.optString("value"))
            &&Boolean.FALSE.equals(o.opt("is_blocked_by_geo"))
            &&Boolean.FALSE.equals(o.opt("is_blocked_by_copyrights"));
    }
    static Release match(PlayPlan p,ProviderHub.Read read)throws Exception{
        boolean known=false;
        for(Release r:map)if(r.card.equals(p.film.id)){
            known=true;
            if(r.season==p.season&&r.first<=p.number&&r.last>=p.number)return r;
        }
        if(known||!eligible(p))return null;
        String title=p.film.title;
        String normalized=Library.normalize(title);
        if(normalized.length()<3||title.length()>130)return null;
        JSONArray candidates=new JSONArray(read.read(API+"app/search/releases?query="+Finder.encode(title)));
        Release unique=null;
        for(int i=0;i<candidates.length();i++){
            JSONObject row=candidates.optJSONObject(i);
            if(row==null||!available(row,p.film.series)||row.optInt("year")!=p.film.year)continue;
            JSONObject name=row.optJSONObject("name");
            if(name==null||!normalized.equals(Library.normalize(name.optString("main")))&&
                !normalized.equals(Library.normalize(name.optString("english"))))continue;
            int id=row.optInt("id");
            if(id<1||unique!=null&&unique.id!=id)return null;
            unique=new Release(p.film.id,p.season,p.film.series?1:0,p.number,id,p.film.year,name.optString("main"));
        }
        return unique;
    }
    static ProviderHub.Entry find(PlayPlan p,int quality,ProviderHub.Read client)throws Exception{
        List<ProviderHub.Entry> list=findAll(p,quality,client);
        return list.isEmpty()?null:list.get(0);
    }
    static List<ProviderHub.Entry> findAll(PlayPlan p,int quality,ProviderHub.Read client)throws Exception{
        List<ProviderHub.Entry> out=new ArrayList<>();
        Release r=match(p,client);
        if(r==null||Thread.currentThread().isInterrupted())return out;
        JSONObject data=new JSONObject(client.read(API+"anime/releases/"+r.id));
        if(!available(data,p.film.series)||data.optInt("id")!=r.id||data.optInt("year")!=r.year||
            r.name.isEmpty()||!r.name.equals(data.getJSONObject("name").optString("main")))return out;
        int target=p.number-r.first+r.releaseFirst;
        JSONArray episodes=data.getJSONArray("episodes");
        if(!p.film.series&&episodes.length()!=1)return out;
        JSONObject row=null;
        for(int i=0;i<episodes.length();i++){
            JSONObject ep=episodes.optJSONObject(i);
            if(ep==null||ep.optDouble("ordinal",-1)!=target||ep.optInt("release_id")!=r.id)continue;
            if(row!=null)return out;
            row=ep;
        }
        // A release episode name belongs to the story, not to an uploader. Search commentary
        // terms like "Посмотрим" occur in actual titles. Retain the promo and duration guards.
        if(row==null||row.optLong("duration",0)<1||Program.tooShort(p,row.optLong("duration"))||
            Program.extra(row.optString("name")))return out;
        int cap=quality==0?720:quality;
        for(int h:new int[]{1080,720,480}){
            if(h>cap)continue;
            String url=row.optString("hls_"+h);
            String prefix="https://cache.libria.fun/videos/media/ts/"+r.id+"/"+target+"/"+h+"/";
            if(url.startsWith(prefix)&&Rules.validate(url)&&url.substring(prefix.length()).matches(
                    "[a-fA-F0-9]{16,128}[.]m3u8(?:[?](?:countryIso=[A-Z]{2}|isAuthorized=[01]|isWithVideoAds(?:Always)?=[01])(?:&(?:countryIso=[A-Z]{2}|isAuthorized=[01]|isWithVideoAds(?:Always)?=[01])){0,3})?")){
                boolean ads=url.contains("isWithVideoAds=1")||url.contains("isWithVideoAdsAlways=1");
                out.add(new ProviderHub.Entry(url,"AniLibria · "+h+"p"+(ads?" · реклама":""),true,ads,Segments.read(row,"stop")));
            }
        }
        return out;
    }
    static String read(String url)throws Exception{
        if(!url.startsWith(API)||Thread.currentThread().isInterrupted())throw new IOException();
        HttpURLConnection conn=(HttpURLConnection)new URL(url).openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(6000);conn.setReadTimeout(12000);
        conn.setRequestProperty("Accept","application/json");
        try{
            if(conn.getResponseCode()!=200)throw new IOException();
            try(InputStream input=conn.getInputStream()){
                return new String(Library.readLimited(input,1500000),"UTF-8");
            }
        }finally{conn.disconnect();}
    }
    private static final ExecutorService pool=Executors.newFixedThreadPool(2,r->{
        Thread t=new Thread(r,"kadr-libria");t.setDaemon(true);return t;
    });
    private final Future<List<ProviderHub.Entry>> job;
    private final long deadline;
    Libria(PlayPlan p,int quality,boolean enabled){
        deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(mapped(p.film.id)?18:25);
        job=enabled&&eligible(p)?pool.submit(()->findAll(p,quality,Libria::read)):null;
    }
    List<ProviderHub.Entry> get(){
        if(job==null)return Collections.emptyList();
        try{return job.get(Math.max(0,deadline-System.nanoTime()),TimeUnit.NANOSECONDS);}
        catch(InterruptedException e){Thread.currentThread().interrupt();}
        catch(ExecutionException|TimeoutException unavailable){}
        finally{job.cancel(true);}
        return Collections.emptyList();
    }
}
