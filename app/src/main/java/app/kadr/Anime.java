package app.kadr;

import java.net.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;
import org.json.*;

/** An exact release is separate from the studio, the source, and the episode.
 * No account, third-party executables, token forwarding or extraction from players. */
final class Anime {
    static final String AX="https://api.anixart.app/",AV="https://api.animevost.org/v1/";
    static final String CDN="https://video.animetop.info/";
    static final String VOST="AnimeVost",LIB="AniLibria";
    static final class Release {
        final String card,title;
        final int season,first,last,year,ax,vost;
        Release(String card,int season,int first,int last,int year,int ax,int vost,String title){
            this.card=card;this.season=season;this.first=first;this.last=last;
            this.year=year;this.ax=ax;this.vost=vost;this.title=title;
        }
        boolean contains(PlayPlan p){
            return card.equals(p.film.id)&&season==p.season&&first<=p.number&&p.number<=last;
        }
        int ordinal(PlayPlan p){return p.film.series?p.number-first+1:0;}
    }
    // Two services split cours differently. AnimeVost uses the season's original numbering.
    static final Release[] releases={
        new Release("tv-27",1,1,25,1997,3057,271,"Берсерк"),
        new Release("tv-1925",1,1,26,1995,3042,449,"Евангелион"),
        new Release("tv-2061",1,1,13,2004,3048,796,"Эльфийская песнь"),
        new Release("tv-10773",1,1,12,2016,1611,1580,"Город, в котором меня нет"),
        new Release("tv-4928",1,1,13,2010,1844,429,"Ангельские ритмы!"),
        new Release("tv-4924",1,1,26,2004,3041,718,"Самурай Чамплу"),
        new Release("tv-4297",1,1,51,2003,3107,395,"Стальной алхимик"),
        new Release("tv-42155",1,1,24,2019,2836,2308,"Сага о Винланде"),
        new Release("tv-42155",2,1,24,2023,18378,2933,"Сага о Винланде 2"),
        new Release("tv-40",1,1,37,2006,3020,154,"Тетрадь Смерти"),
        new Release("tv-1121",1,1,26,1998,2128,335,"Ковбой Бибоп"),
        new Release("tv-63451",1,1,12,2022,17632,2872,"Человек-бензопила"),
        new Release("tv-495",1,1,220,2002,609,7,"Наруто"),
        new Release("tv-488",1,1,500,2007,1971,5,"Наруто: Ураганные хроники"),
        new Release("tv-919",1,1,25,2013,1256,58,"Атака титанов"),
        new Release("tv-919",2,1,12,2017,2028,1806,"Атака титанов 2"),
        new Release("tv-919",3,1,12,2018,2487,1913,"Атака титанов 3"),
        new Release("tv-919",3,13,22,2019,2725,1913,"Атака титанов 3. Часть 2"),
        new Release("tv-919",4,1,16,2020,16264,2536,"Атака титанов: Финал"),
        new Release("tv-919",4,17,28,2022,18103,2536,"Атака титанов: Финал. Часть 2"),
        new Release("rt-your_name",0,0,0,2016,12350,1742,"Твоё имя"),
        new Release("tv-4201",1,1,12,2015,1707,1468,"Ванпанчмен"),
        new Release("tv-4201",2,1,12,2019,2724,1754,"Ванпанчмен 2"),
        new Release("tv-4201",3,1,12,2025,19043,3610,"Ванпанчмен 3"),
        new Release("tv-2051",1,1,24,2011,1528,669,"Врата Штейна"),
        new Release("tv-48450",1,1,24,2020,16648,2497,"Магическая битва"),
        new Release("tv-48450",2,1,23,2023,18777,3014,"Магическая битва 2"),
        new Release("tv-48450",3,1,12,2026,19723,3774,"Магическая битва 3: Смертельная миграция"),
        new Release("tv-69956",1,1,28,2023,19081,3044,"Провожающая в последний путь Фрирен"),
        new Release("tv-69956",2,1,10,2026,20055,3706,"Провожающая в последний путь Фрирен 2"),
        new Release("tv-18260",1,1,12,2016,1775,1697,"Моб Психо 100"),
        new Release("tv-18260",2,1,13,2019,2605,2198,"Моб Психо 100 ТВ-2"),
        new Release("tv-18260",3,1,12,2022,18350,2875,"Моб Психо 100 3"),
        new Release("tv-59698",1,1,12,2022,18604,2798,"Семья шпиона"),
        new Release("tv-59698",1,13,25,2022,18678,2798,"Семья шпиона. Часть 2"),
        new Release("tv-59698",2,1,12,2023,19215,3074,"Семья шпиона 2"),
        new Release("tv-59698",3,1,13,2025,19907,3612,"Семья шпиона 3"),
        new Release("tv-64632",1,1,12,2024,18983,3131,"Поднятие уровня в одиночку"),
        new Release("tv-64632",2,1,13,2025,19839,3342,"Поднятие уровня в одиночку 2: Восстаньте из тени"),
        new Release("tv-1440",1,1,12,2014,1216,857,"Токийский Гуль"),
        new Release("tv-1440",2,1,12,2015,1349,1095,"Токийский гуль √A"),
        new Release("tv-1440",3,1,12,2018,2484,1992,"Токийский гуль: Перерождение"),
        new Release("tv-1440",4,1,12,2018,2485,2114,"Токийский гуль: Перерождение 2"),
        new Release("tv-13615",1,1,13,2016,1685,1658,"Моя геройская академия"),
        new Release("tv-13615",2,1,25,2017,2079,1857,"Моя геройская академия 2"),
        new Release("tv-13615",3,1,25,2018,2355,1984,"Моя геройская академия 3"),
        new Release("tv-13615",4,1,25,2019,2896,2332,"Моя геройская академия 4"),
        new Release("tv-13615",5,1,25,2021,16987,2581,"Моя геройская академия 5"),
        new Release("tv-13615",6,1,25,2022,18342,2862,"Моя геройская академия 6"),
        new Release("tv-13615",7,1,21,2024,19348,3178,"Моя геройская академия 7"),
        new Release("tv-13615",8,1,11,2025,20073,3614,"Моя геройская академия 8: Финал"),
        new Release("tv-81686",1,1,13,2025,20151,3496,"Моя геройская академия: Вне закона"),
        new Release("tv-81686",2,1,13,2026,20383,3704,"Моя геройская академия: Вне закона 2"),
        new Release("tv-41469",1,1,26,2019,2804,2252,"Клинок, рассекающий демонов"),
        new Release("tv-41469",2,1,7,2021,18344,2708,"Клинок, рассекающий демонов: Бесконечный поезд"),
        new Release("tv-41469",2,8,18,2021,17920,2708,"Клинок, рассекающий демонов: Квартал красных фонарей"),
        new Release("tv-41469",3,1,11,2023,18784,2948,"Клинок, рассекающий демонов: Деревня кузнецов"),
        new Release("tv-41469",4,1,8,2024,19449,3148,"Клинок, рассекающий демонов: Тренировка столпов"),
        new Release("tv-5193",1,1,25,2014,1219,769,"Волейбол!!"),
        new Release("tv-5193",2,1,25,2015,1612,1473,"Волейбол!! 2"),
        new Release("tv-5193",3,1,10,2016,12607,1745,"Волейбол!! 3"),
        new Release("tv-5193",4,1,25,2020,2925,2362,"Волейбол!! К вершине"),
        new Release("tv-2071",1,1,64,2009,307,398,"Стальной алхимик: Братство"),
        new Release("tv-34013",1,1,13,2018,2299,1998,"Вайолет Эвергарден"),
        new Release("tv-1505",1,1,50,1999,3019,179,"Ван-Пис"),
        new Release("tv-1905",1,1,361,2004,665,116,"Блич"),
    };
    static boolean mapped(String id){
        for(Release r:releases)if(r.card.equals(id))return true;
        return false;
    }
    static void guide(String id,Map<Integer,TreeSet<Integer>> result){
        for(Release r:releases)if(r.season>0&&r.card.equals(id))
            for(int i=r.first;i<=r.last;i++)Guide.put(result,r.season,i);
    }
    static Release match(PlayPlan p){
        for(Release r:releases)if(r.contains(p))return r;
        return null;
    }
    static boolean eligible(PlayPlan p){
        return !p.film.personal&&(match(p)!=null||(!Libria.mapped(p.film.id)&&!mapped(p.film.id)&&p.season<=1&&
            p.film.genres.contains("Аниме")&&p.film.year>0&&p.film.normalizedTitle.length()>=3&&p.film.title.length()<120));
    }
    static final class Dub {
        final int id;final String name;
        Dub(int id,String name){this.id=id;this.name=name;}
    }
    static final class ListPage {
        final Release release;
        final List<Dub> dubs;
        ListPage(Release r,List<Dub> d){release=r;dubs=Collections.unmodifiableList(d);}
        Dub find(String name){
            String key=norm(name);
            if(!key.isEmpty())for(Dub d:dubs)if(key.equals(norm(d.name)))return d;
            return null;
        }
    }
    static String norm(String s){return s==null?"":Library.normalize(s).replace(" ","");}
    static String prefKey(PlayPlan p){return "dub86:"+p.film.id;}
    static String preference(PlayPlan p){return p.prefs.getString(prefKey(p),p.favorite);}
    static final ExecutorService workers=Executors.newFixedThreadPool(5,r->{
        Thread t=new Thread(r,"kadr-voices");t.setDaemon(true);return t;
    });
    interface Api { String read(String url,String body)throws Exception; }
    static String fetch(String url,String body)throws Exception{
        if(Thread.currentThread().isInterrupted()||!(url.startsWith(AX)||url.startsWith(AV)))throw new IOException();
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);c.setConnectTimeout(5200);c.setReadTimeout(10500);
        c.setRequestProperty("Accept","application/json");c.setRequestProperty("User-Agent","Kadr/8 Android");
        c.setUseCaches(false);
        try{
            if(body!=null){
                c.setRequestMethod("POST");c.setDoOutput(true);
                c.setRequestProperty("Content-Type",url.startsWith(AX)?"application/json":"application/x-www-form-urlencoded");
                if(url.startsWith(AX))c.setRequestProperty("API-Version","v2");
                byte[] bytes=body.getBytes("UTF-8");c.setFixedLengthStreamingMode(bytes.length);
                try(OutputStream out=c.getOutputStream()){out.write(bytes);}
            }
            if(c.getResponseCode()!=200)throw new IOException();
            try(InputStream in=c.getInputStream()){
                return new String(Library.readLimited(in,1800000),"UTF-8");
            }
        }finally{c.disconnect();}
    }
    // Only public metadata and episode lists, in memory for up to five minutes.
    // Search phrases are never cached. Failures are never cached.
    private static final LinkedHashMap<String,Cache> cache=new LinkedHashMap<>(32,.75f,true);
    private static final class Cache {
        final String value;final long time=System.nanoTime();
        Cache(String v){value=v;}
    }
    static void clear(){synchronized(cache){cache.clear();}}
    static String read(String url,String body)throws Exception{
        if(url.contains("/search"))return fetch(url,body);
        String key=url+" "+body;
        synchronized(cache){
            Cache hit=cache.get(key);
            if(hit!=null&&System.nanoTime()-hit.time<TimeUnit.MINUTES.toNanos(5))return hit.value;
        }
        String value=fetch(url,body);
        if(value.length()<=240000&& (url.startsWith(AV)?new JSONArray(value).length()>0:
                new JSONObject(value).optInt("code",-1)==0&&!value.contains("\"is_view_blocked\":true"))){
            synchronized(cache){
                cache.put(key,new Cache(value));
                if(cache.size()>24)cache.remove(cache.keySet().iterator().next());
            }
        }
        return value;
    }
    private static JSONArray items(Api api,String url,String body,String field)throws Exception{
        JSONObject obj=new JSONObject(api.read(AX+url,body));
        if(obj.optInt("code",-1)!=0)throw new IOException();
        return obj.getJSONArray(field);
    }
    private static boolean allowed(JSONObject item){
        return item!=null&&!item.optBoolean("is_deleted")&&!item.optBoolean("is_view_blocked")&&
            !item.optBoolean("is_play_disabled")&&!item.optBoolean("is_tpp_disabled")&&!item.optBoolean("is_adult");
    }
    static boolean same(PlayPlan p,String title){
        String v=Library.normalize(title);
        return !v.isEmpty()&&(v.equals(p.film.normalizedTitle)||v.equals(p.film.normalizedOriginal));
    }
    static Release discover(PlayPlan p,Api api,boolean anix)throws Exception{
        if(!eligible(p))return null;
        Release r=match(p);if(r!=null)return r;
        String q=p.film.title;
        JSONArray rows=anix?items(api,"search/releases/0",new JSONObject().put("query",q).put("searchBy",0).toString(),"releases"):
            new JSONObject(api.read(AV+"search","name="+URLEncoder.encode(q,"UTF-8")+"&page=1&quantity=20")).getJSONArray("data");
        Release hit=null;
        for(int i=0;i<rows.length();i++){
            JSONObject item=rows.optJSONObject(i);
            if(!allowed(item)||item.optInt("year")!=p.film.year||item.optInt("id")<=0)continue;
            String title=item.optString("title_ru","");
            if(!anix){
                if(!(p.film.series?"ТВ":"полнометражный фильм").equals(item.optString("type")))continue;
                title=item.optString("title","").split(" / |\\[",2)[0].trim();
            }
            if(!same(p,title))continue;
            if(hit!=null)return null;
            hit=new Release(p.film.id,p.season,p.film.series?1:0,Math.max(1,p.number),p.film.year,
                anix?item.optInt("id"):0,anix?0:item.optInt("id"),title);
        }
        return hit;
    }

    static ListPage catalog(PlayPlan p,Api api)throws Exception{
        Release r=discover(p,api,true);
        if(r==null||r.ax<=0)return null;
        JSONArray rows=items(api,"episode/"+r.ax,null,"types");
        ArrayList<Dub> dubs=new ArrayList<>();
        Set<String> names=new HashSet<>();
        for(int i=0;i<rows.length()&&dubs.size()<55;i++){
            JSONObject v=rows.optJSONObject(i);
            if(!allowed(v)||!Boolean.FALSE.equals(v.opt("is_sub"))||v.optInt("id")<=0||v.optInt("episodes_count")<1)continue;
            String name=v.optString("name","").trim();
            if(name.isEmpty()||name.length()>72||name.contains("\n")||Trust.unwanted(name)||Program.extra(name)||
               Library.normalize(name).contains("не работает")||!names.add(norm(name)))continue;
            dubs.add(new Dub(v.optInt("id"),name));
        }
        return new ListPage(r,dubs);
    }

    static final Pattern KODIK=Pattern.compile("https://kodikplayer[.]com/(seria|video)/[0-9]{1,12}/[a-zA-Z0-9_-]{12,96}/(?:360|480|720|1080)p/?");
    static boolean kodik(String url){return url!=null&&KODIK.matcher(url).matches();}
    static boolean isKodik(PlayPlan.Pick pick){return pick!=null&&pick.embed!=null&&"kodik".equals(pick.embed.kind);}
    static boolean vost(String url){return url!=null&&url.startsWith(CDN);}
    static boolean libria(String url){return url!=null&&url.startsWith("https://cache.libria.fun/videos/media/ts/");}
    static String quality(String url){
        if(vost(url))return url.startsWith(CDN+"720/")?"720p":"SD";
        if(kodik(url))return url.substring(url.lastIndexOf('/')+1);
        if(libria(url)){
            String[] part=url.substring(0,url.lastIndexOf('/')).split("/");
            return part[part.length-1]+"p";
        }
        return "";
    }
    static String studio(PlayPlan.Pick pick){
        if(pick==null)return "";
        if(isKodik(pick))return pick.embed.label;
        return vost(pick.url)?VOST:libria(pick.url)?LIB:"";
    }
    static boolean goodSource(JSONObject s,Dub dub){
        if(!allowed(s)||!"Kodik".equalsIgnoreCase(s.optString("name")))return false;
        JSONObject t=s.optJSONObject("type");
        return t!=null&&t.optInt("id")==dub.id&&!t.optBoolean("is_sub")&&norm(dub.name).equals(norm(t.optString("name")));
    }
    static String episode(PlayPlan p,Release r,Dub dub,int source,JSONArray rows){
        if(!r.contains(p)||r.ax<1||source<1)return null;
        int target=r.ordinal(p);
        String found=null;
        // Anixart serializes repeated objects as an integer reference to the first @id.
        Map<Integer,JSONObject> releasesByRef=new HashMap<>(),sourcesByRef=new HashMap<>();
        for(int i=0;i<rows.length();i++){
            JSONObject v=rows.optJSONObject(i);if(v==null)continue;
            JSONObject a=v.optJSONObject("release"),b=v.optJSONObject("source");
            if(a!=null&&a.optInt("@id")>0)releasesByRef.put(a.optInt("@id"),a);
            if(b!=null&&b.optInt("@id")>0)sourcesByRef.put(b.optInt("@id"),b);
            if(v.optInt("position",-1)!=target||v.optInt("releaseId")!=r.ax||v.optInt("sourceId")!=source)continue;
            if(a==null)a=releasesByRef.get(v.optInt("release"));
            if(b==null)b=sourcesByRef.get(v.optInt("source"));
            if(!allowed(v)||!allowed(a)||a.optInt("id")!=r.ax||a.optInt("year")!=r.year||
                   !Library.normalize(a.optString("title_ru")).equals(Library.normalize(r.title))||
                   !goodSource(b,dub)||b.optInt("id")!=source||!Boolean.TRUE.equals(v.opt("iframe")))continue;
            if(!Boolean.FALSE.equals(a.opt("is_view_blocked"))||!Boolean.FALSE.equals(a.opt("is_play_disabled")))continue;
            JSONObject cat=a.optJSONObject("category");
            if(cat!=null&&!(p.film.series?"Сериал":"Фильм").equals(cat.optString("name")))continue;
            String label=v.optString("name",""),url=v.optString("url","");
            Matcher m=KODIK.matcher(url);
            if(Trust.unwanted(label)||Program.extra(label)||!m.matches()||!m.group(1).equals(p.film.series?"seria":"video"))continue;
            if(p.film.series&&!label.matches("(?iu)0*"+target+"\\s+серия(?:\\s.*)?"))continue;
            if(found!=null&&!url.equals(found))return null;
            found=url;
        }
        return found;
    }
    static String resolve(PlayPlan p,ListPage page,Dub dub,Api api)throws Exception{
        if(page==null||dub==null||!page.dubs.contains(dub)||!page.release.contains(p))return null;
        String path="episode/"+page.release.ax+"/"+dub.id;
        JSONArray sources=items(api,path,null,"sources");
        for(int i=0;i<sources.length()&&i<12;i++){
            if(Thread.currentThread().isInterrupted())return null;
            JSONObject source=sources.optJSONObject(i);
            if(!goodSource(source,dub)||source.optInt("episodes_count")<1||source.optInt("id")<=0)continue;
            int id=source.optInt("id");
            String url=episode(p,page.release,dub,id,items(api,path+"/"+id,null,"episodes"));
            if(url!=null)return url;
        }
        return null;
    }
    static final Pattern FILE=Pattern.compile("https?://video[.]animetop[.]info/(720/)?([0-9]{1,16})[.]mp4");
    static String file(String url,boolean hd){
        Matcher m=FILE.matcher(url);
        if(!m.matches()||hd!=(m.group(1)!=null))return "";
        // The playlist sometimes lists HTTP. Only send requests to the HTTPS endpoint.
        return CDN+(hd?"720/":"")+m.group(2)+".mp4";
    }
    static List<ProviderHub.Entry> vost(PlayPlan p,int maxHeight,Api api)throws Exception{
        Release r=discover(p,api,false);
        if(r==null||r.vost<1||!r.contains(p))return Collections.emptyList();
        JSONArray rows=new JSONArray(api.read(AV+"playlist","id="+r.vost));
        JSONObject hit=null;
        for(int i=0;i<rows.length();i++){
            JSONObject v=rows.optJSONObject(i);if(!allowed(v))continue;
            String name=v.optString("name","").trim();
            if(!name.matches(p.film.series?"(?iu)0*"+p.number+"\\s+серия":"(?iu)фильм"))continue;
            if(hit!=null)return Collections.emptyList();
            hit=v;
        }
        if(hit==null)return Collections.emptyList();
        String hd=file(hit.optString("hd",""),true),sd=file(hit.optString("std",""),false);
        if(!hd.isEmpty()&&!sd.isEmpty()&&!hd.substring(hd.lastIndexOf('/')).equals(sd.substring(sd.lastIndexOf('/'))))return Collections.emptyList();
        List<ProviderHub.Entry> list=new ArrayList<>();
        Segments markers=Segments.read(hit.optJSONObject("markers"),"end");
        if(!hd.isEmpty()&&(maxHeight==0||maxHeight>=720))list.add(new ProviderHub.Entry(hd,VOST+" · HD",true,false,markers));
        if(!sd.isEmpty())list.add(new ProviderHub.Entry(sd,VOST+" · SD",true,false,markers));
        return list;
    }
}
