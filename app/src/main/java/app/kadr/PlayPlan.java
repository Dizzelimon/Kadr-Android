package app.kadr;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.*;
import org.json.*;

/** All candidates are scoped to a title and an exact season/episode, never a list offset. */
final class PlayPlan {
    static final class Pick {
        final String url,title;
        final int score;
        final Streams.Choice embed;
        Pick(String url,String title,int score){this(url,title,score,null);}
        Pick(String url,String title,int score,Streams.Choice embed){
            this.url=url;this.title=title;this.score=score;this.embed=embed;
        }
    }
    private final Library library;
    final Library.Film film;
    final Library.Episode row;
    final int season,number,idx,part;
    final String key;
    final ArrayList<Pick> choices=new ArrayList<>();
    final ArrayList<Streams.Choice> providers=new ArrayList<>();
    final SharedPreferences prefs;
    final String favorite;
    final boolean numbered;
    final Set<String> withAds=new HashSet<>(),russian=new HashSet<>();
    final Map<String,Segments> markers=new HashMap<>();
    final Set<String> seen=new HashSet<>();
    private final Set<String> approvedRt=new HashSet<>();
    void approveRt(String url){
        String canonical=identity(url);
        if(canonical.startsWith("https://rutube.ru/play/embed/"))approvedRt.add(canonical);
    }
    private final Set<String> approvedVk=new HashSet<>(),explicit=new HashSet<>(),custom=new HashSet<>();
    private final Map<String,String> studios=new HashMap<>(),qualities=new HashMap<>();
    private void personalLink(String url){
        explicit.add(identity(url));trustYoutube(url);approveRt(url);
    }
    void trustStudio(String url){
        trustYoutube(url);approveRt(url);
        if(Streams.VK.matcher(url).matches())approvedVk.add(identity(url));
    }
    String studio(Pick pick){
        if(pick==null)return "";
        String builtIn=Anime.studio(pick);
        return builtIn.isEmpty()?studios.getOrDefault(pick.url,""):builtIn;
    }
    String quality(String url){
        String nativeName=Anime.quality(url);
        return nativeName.isEmpty()?qualities.getOrDefault(url,""):nativeName;
    }
    boolean hasStudios(){return !studios.isEmpty();}
    void meta(String url,String studio,String quality,boolean list){
        String id=identity(url);
        if(list)custom.add(id);
        if(!studio.isEmpty())studios.putIfAbsent(id,studio);
        if(!quality.isEmpty())qualities.putIfAbsent(id,quality);
    }
    private boolean explicit(String url){return film.personal||explicit.contains(url);}
    private final Set<String> archive=new HashSet<>();
    void archiveFile(String url){archive.add(url);}
    private ServiceRegistry service(String url,Streams.Choice c){
        return archive.contains(url)?ServiceRegistry.ARCHIVE:ServiceRegistry.find(url,c);
    }
    boolean permitted(String url,Streams.Choice c){
        if(explicit(url))return true;
        ServiceRegistry service=service(url,c);
        return (service==null||service.enabled(prefs))&&(!custom.contains(url)||ServiceRegistry.CUSTOM.enabled(prefs));
    }
    boolean manualOnly(Pick pick){
        if(explicit(pick.url))return false;
        if(!prefs.getBoolean("network",true)&&PlaybackHealth.online(pick.url)&&idx>=0&&row.url!=null&&
                (row.url.startsWith("asset:")||row.url.startsWith("content:")))return true;
        ServiceRegistry service=service(pick.url,pick.embed);
        if(service!=null&&service.mode(prefs)!=ServiceRegistry.AUTO||
           custom.contains(pick.url)&&ServiceRegistry.CUSTOM.mode(prefs)!=ServiceRegistry.AUTO)return true;
        if(service==ServiceRegistry.RUTUBE)return !approvedRt.contains(pick.url);
        if(service==ServiceRegistry.VK)return !approvedVk.contains(pick.url);
        return false;
    }
    boolean reserve(Pick current,Set<String> failed){
        for(Pick pick:choices)if(pick!=current&&!manualOnly(pick)&&!failed.contains(pick.url)&&
                !(Anime.isKodik(pick)&&current!=null&&Anime.isKodik(current)))return true;
        return false;
    }
    String availability(long now){
        long ago=now-prefs.getLong("played89:"+key,0);
        if(prefs.contains("played89:"+key)&&ago>=0&&ago<86400000L&&prefs.getBoolean("remember",true)&&
                (prefs.getBoolean("network",true)||idx>=0&&row.url!=null&&row.url.startsWith("asset:")))return "Недавно воспроизводилось";
        int i=next(Collections.emptySet());
        if(i>=0){
            Pick p=choices.get(i);
            if(p.url.startsWith("asset:")||p.url.startsWith("content:"))return "На устройстве";
            if(prefs.getBoolean("network",true))return p.embed==null?"Есть прямая ссылка":"Есть встроенный плеер";
        }
        if(!prefs.getBoolean("network",true))return "Онлайн-поиск выключен";
        if(Anime.match(this)!=null&&ServiceRegistry.VOST.enabled(prefs))return "Проверим озвучку при запуске";
        if(!choices.isEmpty())return "Есть варианты для ручного выбора";
        if(!Channels.label(film).isEmpty())return "В меню «Источник» · "+Channels.label(film);
        return "Поиск видео при запуске";
    }
    int next(Set<String> failed){
        int reserve=-1,delayed=-1;
        long now=System.currentTimeMillis();
        Set<String> attempted=new HashSet<>();
        for(String link:failed){
            String key=ServiceRegistry.family(link);
            if(!key.isEmpty())attempted.add(key);
        }
        for(int i=0;i<choices.size();i++){
            Pick pick=choices.get(i);
            if(manualOnly(pick)||failed.contains(pick.url))continue;
            String group=ServiceRegistry.family(pick.url);
            if(attempted.contains(group)){
                if(Anime.isKodik(pick))continue;
                if(reserve<0)reserve=i;
            }else if(PlaybackHealth.rank(prefs,pick,now)<0){
                if(delayed<0)delayed=i;
            }else return i;
        }
        return delayed>=0?delayed:reserve;
    }
    Pick addKodik(String url,String studio){
        if(!ServiceRegistry.ANIX.enabled(prefs)||!Anime.kodik(url)||excluded.contains(url)||studio==null||studio.isEmpty())return null;
        Streams.Choice c=new Streams.Choice(studio,url,"kodik",0);
        if(library.blocked(c))return null;
        for(Pick p:choices)if(p.url.equals(url))return p;
        if(!seen.add(url))return null;
        Pick p=new Pick(url,studio+" · Kodik",900,c);
        choices.add(p);sort();
        return p;
    }
    void discard(String url){
        excluded.add(url);
        choices.removeIf(p->p.url.equals(url));
        providers.removeIf(c->url.equals(Feed.canonical(c)));
    }
    void hide(Pick pick,int start,int previousDuration){
        if(pick==null||pick.embed==null)return;
        library.reject(pick.embed);
        discard(pick.url);
        restorePosition(start,previousDuration);
    }
    void restorePosition(int start,int previousDuration){
        String id=film.id+":"+row.id;
        // A reaction must not advance the real episode or become the remembered source.
        prefs.edit().remove("played89:"+key).remove("stable:"+key).remove("stableTime:"+key)
            .putInt("p:"+id,Math.max(0,start)).putInt("d:"+id,Math.max(0,previousDuration)).apply();
    }
    // An uploader name or a high score from a feed cannot attest the origin of a YouTube video.
    private final Set<String> allowedYT=new HashSet<>();
    void trustYoutube(String url){
        java.util.regex.Matcher m=Streams.YT.matcher(url);
        if(m.matches())allowedYT.add(m.group(1));
    }
    private void studioLinks(JSONObject p){
        if(film.personal)return;
        if(film.id.startsWith("mf-")){
            trustYoutube(p.optString("YouTube"));
            if(Streams.VK.matcher(p.optString("VK Видео")).matches())approvedVk.add(identity(p.optString("VK Видео")));
        }
        if(!ServiceRegistry.YOUTUBE.enabled(prefs)||!film.id.startsWith("kp-"))return;
        JSONArray videos=p.optJSONArray("videos");
        if(videos==null)return;
        for(int i=0;i<videos.length();i++){
            JSONObject row=videos.optJSONObject(i);
            if(row!=null&&row.optString("label").matches("YouTube · (?:СТВ|All Media)"))
                trustYoutube(row.optString("url"));
        }
    }
    // Legacy aliases can repeat the URL from a metadata-rich record but omit its title.
    final Set<String> excluded=new HashSet<>();
    static String identity(String url){
        Streams.Choice candidate=Streams.convert(url,"",0);
        String key=Feed.canonical(candidate);
        return key.isEmpty()?url:key;
    }
    static int episodeTag(String url){
        String path;
        try{path=java.net.URI.create(url).getPath();}catch(Exception malformed){return 0;}
        if(path==null)return 0;
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?i)(?:^|[^a-z0-9])(?:s(\\d{1,3})[ ._-]*e(\\d{1,4})|(\\d{1,3})x(\\d{1,4}))(?!\\d)").matcher(path);
        while(m.find()){
            int j=m.group(1)==null?3:1;
            int s=Integer.parseInt(m.group(j)),e=Integer.parseInt(m.group(j+1));
            if(j==3&&s>=240&&e>=120)continue; // e.g. 640x360 rendition
            return pair(s,e);
        }
        return 0;
    }
    static int pair(int s,int e){return s*10000+e;}
    static int pairAt(Library.Film f,int index){
        if(!f.series||index<0||index>=f.episodes.size())return 0;
        Library.Episode ep=f.episodes.get(index);
        int s=Math.max(1,ep.season),n=0;
        for(int i=0;i<=index;i++)if(Math.max(1,f.episodes.get(i).season)==s)n++;
        return pair(s,ep.number>0?ep.number:n);
    }
    static int indexOf(Library.Film f,int s,int e){
        if(!f.series)return f.episodes.isEmpty()?-1:0;
        int ordinal=0;
        for(int i=0;i<f.episodes.size();i++){
            Library.Episode ep=f.episodes.get(i);
            if(Math.max(1,ep.season)!=s)continue;
            ordinal++;
            if((ep.number>0?ep.number:ordinal)==e)return i;
        }
        return -1;
    }
    private static final java.util.regex.Pattern PART_NUMBER=java.util.regex.Pattern.compile(
        "(?iu)^\\s*(?:серия|часть)\\s+(\\d{1,4})\\s*$");
    static int partCode(JSONObject part){
        int s=part.optInt("season"),e=part.optInt("ep");
        if(s>0&&s<=999&&e>0&&e<=9999)return pair(s,e);
        // Some studio collections contain explicitly numbered Russian titles only.
        if(part.has("season")||part.has("ep"))return 0;
        java.util.regex.Matcher m=PART_NUMBER.matcher(part.optString("name"));
        if(!m.matches())return 0;
        int n=Integer.parseInt(m.group(1));
        return n>0?pair(1,n):0;
    }
    static int partOf(Library.Film f,int s,int e){
        if(!f.series)return f.parts.isEmpty()?-1:0;
        for(int i=0;i<f.parts.size();i++){
            JSONObject p=f.parts.get(i);
            if(partCode(p)==pair(s,e))return i;
        }
        return -1;
    }
    static TreeMap<Integer,TreeSet<Integer>> guide(Context ctx,Library.Film f){
        TreeMap<Integer,TreeSet<Integer>> m=Guide.local(ctx,f,Profiles.prefs(ctx,"kadr-library").getString("guide7:"+f.id,""));
        if(f.series)for(JSONObject part:f.parts){
            int code=partCode(part);
            if(code>0)Guide.put(m,code/10000,code%10000);
        }
        HashMap<Integer,Integer> counts=new HashMap<>();
        for(Library.Episode ep:f.episodes){
            int s=Math.max(1,ep.season),n=counts.getOrDefault(s,0)+1; counts.put(s,n);
            Guide.put(m,s,ep.number>0?ep.number:n);
        }
        return m;
    }
    static int initial(Context ctx,Library lib,Library.Film f){
        if(!f.series)return 0;
        int wanted=lib.prefs.getInt("at72:"+f.id,0);
        if(wanted>10000&&wanted<10000000&&wanted%10000>0)return wanted;
        if(!f.episodes.isEmpty())return pairAt(f,lib.resume(f));
        SharedPreferences old=Profiles.web(ctx);
        int s=old.getInt("season:"+f.id,0),n=old.getInt("episode:"+f.id,0);
        if(s>0&&n>0&&s<=999&&n<=9999)return pair(s,n);
        int i=old.getInt("last:"+f.id,-1);
        if(i>=0&&i<f.parts.size()){
            JSONObject p=f.parts.get(i);
            int code=partCode(p);if(code>0)return code;
        }
        return pair(1,1);
    }
    static String id(int s,int e){return "native-"+s+"-"+e;}
    static int saved(Context ctx,Library lib,Library.Film f,int code){
        int s=code/10000,e=code%10000,idx=indexOf(f,s,e);
        if(idx>=0)return lib.position(f,f.episodes.get(idx));
        String pos="p:"+f.id+":"+id(s,e);
        if(lib.prefs.contains(pos))return lib.prefs.getInt(pos,0);
        SharedPreferences old=Profiles.web(ctx);int p=partOf(f,s,e);
        int fallback=p<0?0:old.getInt("time:"+f.id+"."+p+".0.0",0);
        return old.getInt("time:"+f.id+"."+Math.max(0,p)+"."+s+"."+e,fallback)*1000;
    }
    PlayPlan(Library lib,Library.Film f,int code,String requested){
        library=lib;film=f;prefs=lib.prefs;favorite=prefs.getString("studio","").trim();
        season=f.series?code/10000:0;number=f.series?code%10000:0;
        if(f.series&&(season<1||season>999||number<1||number>9999))throw new IllegalArgumentException();
        idx=indexOf(f,season,number);part=partOf(f,season,number);numbered=idx<0;
        key=f.id+":"+season+":"+number;
        if(idx>=0)row=f.episodes.get(idx);
        else try{
            row=new Library.Episode(new JSONObject().put("id",id(season,number)).put("name",label()).put("season",season).put("ep",number));
        }catch(JSONException e){throw new IllegalStateException(e);}
        if(requested!=null&&Rules.validate(requested)){personalLink(requested);add(requested,"Выбранный",9000,false,false);}
        if(prefs.getBoolean("network",true)&&ServiceRegistry.COMMONS.covers(this)){
            String archive=FilmArchive.file(f);
            if(!archive.isEmpty())add(archive,"Викисклад · "+f.year,1800,true,false);
        }
        if(idx>=0){
            boolean local=row.url.startsWith("asset:")||row.url.startsWith("content:");
            addArray(row.sources);
            add(row.url,local?"На устройстве":"Основной",local?7500:1400,f.ru||f.dub||row.id.equals("caminandes-1"),false);
            add(row.backup,"Резервный",200,false,false);
        }
        String pin=prefs.getString("manual7:"+key,"");
        if(Rules.validate(pin)){trustStudio(pin);add(pin,"Моя ссылка",2700,false,false);}
        if(ServiceRegistry.CUSTOM.enabled(prefs)){
            String stored=prefs.getString("variants72:"+key,"");
            if(!stored.isEmpty()){
                try{addArray(new JSONArray(stored),true);}catch(Exception ignored){}
            }else{
                String legacy=prefs.getString("feed7:"+key,"");
                if(Rules.validate(legacy)){meta(legacy,"","",true);add(legacy,"Из списка",1000,false,false);}
            }
        }
        if(part>=0){
            JSONObject p=f.parts.get(part);studioLinks(p);addArray(p.optJSONArray("files"));addArray(p.optJSONArray("videos"));
        }
        if(prefs.getBoolean("network",true)&&prefs.getBoolean("provider1",true)){
            Library.Film other=Studio.alternative(lib,f);
            if(other!=null)for(Streams.Choice c:Streams.get(other,0))
                if("rt".equals(c.kind))Streams.add(providers,c);
        }
        if(prefs.getBoolean("network",true)){
            Library.Film owner=Studio.mosfilm(lib,f);
            if(owner!=null){
                JSONObject source=owner.parts.get(0);
                for(String provider:new String[]{"VK Видео","YouTube","RUTUBE"}){
                    String url=source.optString(provider,"");
                    Streams.Choice candidate=Streams.convert(url,"Мосфильм",0);
                    if(!Program.embeddable(candidate))continue;
                    if(!"rt".equals(candidate.kind))trustStudio(url);
                    Streams.add(providers,candidate);
                }
            }
        }
        if(part>=0||!f.series)for(Streams.Choice c:Streams.get(f,Math.max(0,part)))Streams.add(providers,c);
        Offline.Target t=Offline.Target.get(f,Math.max(part,0),season,number);
        Streams.Choice pinned=lib.pinned(t);
        if(pinned!=null&&"vk".equals(pinned.kind))approvedVk.add(Feed.canonical(pinned));
        if(pinned!=null&&"yt".equals(pinned.kind))allowedYT.add(pinned.url);
        if(pinned!=null&&"rt".equals(pinned.kind))approveRt(Feed.canonical(pinned));
        Streams.add(providers,pinned);
        lib.sortVideo(providers);
        int rank=0;
        for(Streams.Choice c:providers)offer(c,rank++);
        sort();
    }
    void offer(Streams.Choice c,int rank){
        if(!Program.embeddable(c)||library.blocked(c)||Program.reject(c.label,this))return;
        if("yt".equals(c.kind)&&!film.personal&&!allowedYT.contains(c.url))return;
        String link=Feed.canonical(c);
        if(!permitted(link,c)||excluded.contains(link)||!seen.add(link))return;
        int score=100-Math.min(90,rank);
        if(c.score>=9000&&c.label.equals("Выбранный"))score=20000;
        else if(c.label.equals("Моя ссылка")||c.label.equals("Моя публикация"))score=2400;
        if(russian.contains(c.url))score+=200;
        if(Rules.studioScore(c.label,favorite)>0)score+=3400;
        if(withAds.contains(c.url)&&prefs.getBoolean("ads",true))score-=10000;
        if(remembered(link))score+=450;
        String brand=Offline.brand(c),label=Finder.trim(c.label,70);
        if(!label.startsWith(brand))label=brand+" · "+label;
        choices.add(new Pick(link,label,score,c));
    }
    boolean remembered(String link){
        return prefs.getBoolean("remember",true)&&System.currentTimeMillis()-prefs.getLong("stableTime:"+key,0)<30L*86400000
            &&prefs.getInt("stable:"+key,0)==link.hashCode();
    }
    String label(){return film.splitMovie?"Часть "+number:film.series?"Сезон "+season+"  ·  Серия "+number:film.title;}
    void addArray(JSONArray arr){addArray(arr,false);}
    void addArray(JSONArray arr,boolean list){
        if(arr==null)return;
        for(int i=0;i<arr.length();i++){
            JSONObject v=arr.optJSONObject(i);if(v==null)continue;
            String url=v.optString("url"),studio=v.optString("studio","").trim();
            if(!Rules.validate(url))continue;
            if(list&&!SourceCatalog.goodFor(v,this))continue;
            if(Trust.reject(v,film.title)||Program.reject(studio,this)||Program.reject(v.optString("title"),this)||Program.reject(v.optString("label"),this)||
                Program.tooShort(this,v.optInt("duration"))||v.has("season")&&v.optInt("season")!=season||
                v.has("ep")&&v.optInt("ep")!=number){
                String key=identity(url);
                excluded.add(key);
                choices.removeIf(p->p.url.equals(key));
                providers.removeIf(p->identity(p.url).equals(key)||Feed.canonical(p).equals(key));
                continue;
            }
            String label=studio.isEmpty()?v.optString("label","Источник "+(i+1)):studio;
            boolean ru=v.optBoolean("ru")||AudioChoice.russian(v.optString("lang"))||label.contains("· RU");
            if(list&&!seen.contains(identity(url)))meta(url,Finder.trim(studio,50),SourceCatalog.quality(v),true);
            add(url,label,1200,ru,v.optBoolean("ads"));
            if(list&&film.series&&seen.contains(url)){
                Segments marks=Segments.read(v.optJSONObject("markers"),"end");
                if(marks!=null)markers.putIfAbsent(url,marks);
            }
        }
    }
    void add(String url,String title,int weight,boolean ru,boolean ads){
        if(url==null||url.isEmpty()||Program.promoUrl(url)||Program.badLabel(title,film))return;
        if(!excluded.isEmpty()&&excluded.contains(identity(url)))return;
        if(Program.wrongPath(url,this))return;
        Streams.Choice c=Streams.convert(url,title,weight);
        if(c!=null){
            if(ads)withAds.add(c.url);
            if(ru)russian.add(c.url);
            if(!"page".equals(c.kind))Streams.add(providers,c);
            return;
        }
        if(!permitted(url,null)||!(url.startsWith("asset:video/")||url.startsWith("https://")||url.startsWith("content:"))||!seen.add(url))return;
        int score=weight+(ru?2300:0)+(Rules.studioScore(title,favorite)>0?3400:0)-(ads&&prefs.getBoolean("ads",true)?10000:0);
        if(prefs.getBoolean("remember",true)&&System.currentTimeMillis()-prefs.getLong("stableTime:"+key,0)<30L*86400000
            &&prefs.getInt("stable:"+key,0)==url.hashCode())score+=650;
        String name=Finder.trim(title,42);
        choices.add(new Pick(url,name+(ru&&!name.contains("RU")?"  ·  RU":""),score));
    }
    void successful(Pick pick){
        PlaybackHealth.record(prefs,pick,true,System.currentTimeMillis());
        if(pick!=null&&!manualOnly(pick)&&prefs.getBoolean("remember",true))
            prefs.edit().putInt("stable:"+key,pick.url.hashCode()).putLong("stableTime:"+key,System.currentTimeMillis()).apply();
    }
    void sort(){
        String selected=Anime.norm(Anime.preference(this));
        final long now=System.currentTimeMillis();
        choices.sort((a,b)->{
        int order=Boolean.compare(manualOnly(a),manualOnly(b));
        if(order!=0)return order;
        if((a.score>=7500)!=(b.score>=7500))return a.score>=7500?-1:1;
        // An exact dub match must not cancel the ad-free preference.
        if((a.score<0)!=(b.score<0))return a.score<0?1:-1;
        if(!selected.isEmpty()&&a.score<7500&&b.score<7500){
            boolean af=selected.equals(Anime.norm(studio(a)));
            boolean bf=selected.equals(Anime.norm(studio(b)));
            if(af!=bf)return af?-1:1;
        }
        // Keep equally suitable direct streams in our player before a website.
        if((a.embed==null)!=(b.embed==null))return a.embed==null?-1:1;
        int aBoost=PlaybackHealth.rank(prefs,a,now)>0?300:0,bBoost=PlaybackHealth.rank(prefs,b,now)>0?300:0;
        return Integer.compare(b.score+bBoost,a.score+aBoost);
    });}
    static int best(List<Pick> picks,Set<String> failed){
        for(int i=0;i<picks.size();i++)if(!failed.contains(picks.get(i).url))return i;
        return -1;
    }
}
