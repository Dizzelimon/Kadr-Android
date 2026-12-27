package app.kadr;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class Library {
    static final class Episode {
        final String id, name, url, backup, source, license, format;
        final int minutes,season,number;
        final JSONArray sources;
        Episode(JSONObject row) {
            id = row.optString("id");
            name = row.optString("name");
            url = row.optString("url");
            backup = row.optString("backup");format=row.optString("format","");
            source = row.optString("source");
            license = row.optString("license");
            sources=row.optJSONArray("sources");number=Math.max(0,Math.min(9999,row.optInt("ep")));
            minutes = row.optInt("minutes");season=Math.max(0,row.optInt("season"));
        }
    }

    static final class Film {
        final String director, cast;
        final String id, title, original, description, producer, poster, image, source, license, official, searchText, scoreSource, normalizedTitle, normalizedOriginal;
        final int year, minutes;
        final double publicRating;
        final int criticsPercent;
        final boolean series, personal, classic, dub; boolean ru,curated,splitMovie;
        List<JSONObject> parts;
        final String[] terms;
        final List<String> genres = new ArrayList<>(3);
        private int plot=-1;
        String source(){return plot<0?source:"https://www.tvmaze.com/shows/"+source;}
        String image(){return plot<0?image:"https://static.tvmaze.com/uploads/images/medium_portrait/"+image;}
        String synopsis(Context ctx) {
            if(plot<0||!description.isEmpty())return !description.isEmpty()?description:(!producer.isEmpty()?producer+"  ·  ":"")+title+(year>0?" ("+year+")":"");
            try(DataInputStream input=new DataInputStream(new BufferedInputStream(CatalogPack.stream(ctx,loadedPack,"plots/"+(plot/256)+".bin")))){
                for(int i=0;i<plot%256;i++)input.skipBytes(input.readUnsignedShort());
                return input.readUTF();
            }catch(Exception ignored){return producer;}
        }
        final List<Episode> episodes;

        Film(DataInputStream in, int offset,Map<Integer,String> ruTitles) throws IOException {
            parts=Collections.emptyList();episodes=Collections.emptyList();
            if(offset>=0){plot=offset;
                int number=in.readInt();id="tv-"+number;year=in.readUnsignedShort();minutes=in.readUnsignedShort();
                publicRating=in.readUnsignedByte()/10.0;
                int n=in.readUnsignedByte();
                for(int i=0;i<n;i++)genres.add(in.readUTF().intern());
                String base=in.readUTF(),local=ruTitles.get(number);title=local==null?base:local;image=in.readUTF();
                source=in.readUTF();
                description="";producer=in.readUTF().intern();
                String normalized=in.readUTF();
                normalizedTitle=local==null?normalized:normalize(local);
                original=local==null?"":base;normalizedOriginal=local==null?"":normalized;
                poster=cast=director=official=scoreSource="";
                license="CC BY-SA";searchText=(local==null?normalizedTitle:normalizedTitle+" "+normalized)+ExtraIndex.alias(id);terms=null;
                criticsPercent=0;series=true;classic=publicRating>=8;personal=ru=dub=false;
                return;
            }
            int kp=in.readInt();
            id="kp-"+kp; year=in.readUnsignedShort();minutes=in.readUnsignedShort();
            publicRating=in.readUnsignedByte()/10.0;poster=in.readBoolean()?id:"";
            int n=in.readUnsignedByte();
            for(int i=0;i<n;i++)genres.add(in.readUTF().intern());
            title=in.readUTF();original=in.readUTF();director=in.readUTF();cast=in.readUTF();
            description=in.readUTF(); normalizedTitle=in.readUTF();normalizedOriginal=in.readUTF();searchText=in.readUTF();
            terms=null;producer="";license=official=scoreSource="";criticsPercent=0;
            classic=publicRating>=8;series=personal=ru=dub=false;
            image="https://st.kp.yandex.net/images/film_iphone/iphone360_"+kp+".jpg";
            source="https://www.kinopoisk.ru/film/"+kp+"/";
        }
        Film(Film old,JSONObject changes) {
            id=old.id;poster=old.poster;cast=old.cast;director=old.director;original=old.original;producer=old.producer;
            source=old.source;image=old.image;license=old.license;official=old.official;scoreSource=old.scoreSource;
            publicRating=old.publicRating;criticsPercent=old.criticsPercent;classic=old.classic;personal=old.personal;
            parts=old.parts;episodes=old.episodes;ru=old.ru;series=old.series;splitMovie=old.splitMovie;dub=old.dub;plot=old.plot;
            genres.addAll(old.genres);normalizedOriginal=old.normalizedOriginal;
            title=changes==null?old.title:changes.optString("title",old.title);
            year=changes==null?old.year:changes.optInt("year",old.year);
            minutes=changes==null||changes.optInt("minutes")==0?old.minutes:changes.optInt("minutes");
            description=changes==null||changes.optString("description").isEmpty()?old.description:changes.optString("description");
            if(changes!=null) {
                String genre=changes.optJSONArray("genres").optString(0);
                if(!genres.contains(genre))genres.add(genre);
            }
            normalizedTitle=normalize(title);searchText=normalizedTitle+" "+old.searchText;terms=searchText.split(" ");
        }
        Film(JSONObject row, boolean personal) {
            parts=new ArrayList<>();episodes=new ArrayList<>();
            director=row.optString("director");cast=row.optString("cast");
            id = row.optString("id");
            title = row.optString("title");
            original = row.optString("original");
            description = row.optString("description");
            producer = row.optString("producer");
            poster = row.optString("poster");
            image = row.optString("image");
            official = row.optString("official");
            publicRating = row.optDouble("rating", 0);
            criticsPercent = row.optInt("percent");
            scoreSource = row.optString("scoreSource");
            source = row.optString("source");
            license = row.optString("license");
            year = row.optInt("year");
            minutes = row.optInt("minutes");
            splitMovie=!personal&&!row.optBoolean("series")&&Studio.parts(row);
            series = row.optBoolean("series") || splitMovie;
            classic = row.optBoolean("classic");
            this.personal = personal;
            ru = row.optBoolean("ru", false);
            dub = row.optBoolean("dub", false);
            JSONArray partsJson = row.optJSONArray("parts");
            if (partsJson != null) for(int j=0;j<partsJson.length();j++) {
                JSONObject part=partsJson.optJSONObject(j);
                if(part!=null) parts.add(part);
            }
            JSONArray tags = row.optJSONArray("genres");
            if (tags != null) for (int i = 0; i < tags.length(); i++) genres.add(tags.optString(i));
            normalizedTitle = normalize(title);
            normalizedOriginal = normalize(original);
            searchText = String.join(" ", normalizedTitle, normalizedOriginal,
                normalize(director+" "+cast+" "+producer + " " + String.join(" ", genres) + " " + year + " " + row.optString("aliases")));
            terms = searchText.split(" ");
            JSONArray items = row.optJSONArray("episodes");
            if (items != null) {
                for (int i = 0; i < items.length(); i++) {
                    JSONObject item = items.optJSONObject(i);
                    if (item != null) episodes.add(new Episode(item));
                }
            }
        }
    }

    final List<Film> films = new ArrayList<>();
    final SharedPreferences prefs;
    private final List<Film> playable = new ArrayList<>();
    private final Set<String> tags=new TreeSet<>();
    private void index(Film f){tags.addAll(f.genres);if(!f.episodes.isEmpty()||Streams.embedded(f))playable.add(f);}
    List<Film> playable(){return playable;}
    
    private static volatile List<Film> bundled;
    private static File loadedPack;
    private static List<Film> defaultPlayable;
    private static Set<String> defaultTags;
    private static List<Film> classics;
    List<Film> classics(){return classics==null?Collections.emptyList():classics;}
    private static final java.util.regex.Pattern MARK = java.util.regex.Pattern.compile("\\p{M}");
    private static final java.util.regex.Pattern SEPARATOR = java.util.regex.Pattern.compile("[^\\p{L}\\p{N}]+");

    Feed feed;
    List<Film> editorial(){
        List<Film> list=new ArrayList<>();
        if(feed!=null)for(String id:feed.featured){Film f=find(id);if(f!=null&&rating(f)>=0)list.add(f);}
        return list;
    }
    Library(Context context) {
        prefs = Profiles.prefs(context,"kadr-library");
        films.addAll(bundledFilms(context));
        String raw=Profiles.state(context).getString(Profiles.state(context).contains("project")?Feed.KEY:"local6","");
        if(!raw.isEmpty())try{
            Feed loaded=new Feed(raw);loaded.apply(films);feed=loaded;
        }catch(Exception invalid){films.clear();films.addAll(bundledFilms(context));}
        int built=films.size();
        if(feed!=null){for(Film f:films)index(f);}else if(defaultPlayable!=null){playable.addAll(defaultPlayable);tags.addAll(defaultTags);}
        JSONArray extra;
        try{extra=new JSONArray(prefs.getString("extra-tv","[]"));}catch(Exception ignored){extra=new JSONArray();}
        append(films,extra,false);
        ExtraIndex.restore(films,prefs);
        append(films, VkVideo.collection(prefs), false);
        JSONArray personal=personalRows();
        for(int i=0;i<personal.length();i++){
            JSONObject r=personal.optJSONObject(i);
            if(r==null)continue;
            if(Streams.VK.matcher(r.optString("official")).matches()&&find(Playlists.id(VkVideo.canonical(r.optString("official")),true))!=null)continue;
            films.add(new Film(r,true));
        }
        for(int i=built;i<films.size();i++)index(films.get(i));
    }

    private static List<Film> bundledFilms(Context context) {
        List<Film> cached = bundled;
        if (cached != null) return cached;
        synchronized (Library.class) {
            if (bundled != null) return bundled;
            loadedPack=CatalogPack.active(context);
            List<Film> parsed = new ArrayList<>();
            try (InputStream input = CatalogPack.stream(context,loadedPack,"catalog.json")) {
                byte[] bytes = readLimited(input, 16 * 1024 * 1024);
                Map<Integer,String> local=ExtraIndex.localizations(context);
                JSONArray rows=new JSONArray(new String(bytes,StandardCharsets.UTF_8));
                ExtraIndex.localize(rows,local);append(parsed,rows,false);
                try(DataInputStream db=new DataInputStream(new BufferedInputStream(CatalogPack.stream(context,loadedPack,"films.bin"),65536))){
                    int count=db.readInt();
                    if(count<1||count>100000)throw new IOException("Bad index");
                    for(int i=0;i<count;i++)parsed.add(new Film(db,-1,local));
                } catch(Exception failure){if(loadedPack!=null)throw failure;android.util.Log.e("Kadr","Extended catalog unavailable",failure);}
                try(DataInputStream db=new DataInputStream(new BufferedInputStream(CatalogPack.stream(context,loadedPack,"shows.bin"),131072))){
                    int count=db.readInt();
                    if(count<1||count>120000)throw new IOException("Bad series index");
                    for(int i=0;i<count;i++)parsed.add(new Film(db,i,local));
                }catch(Exception failure){if(loadedPack!=null)throw failure;android.util.Log.e("Kadr","Series index unavailable",failure);}
                defaultTags=new TreeSet<>();defaultPlayable=new ArrayList<>();classics=new ArrayList<>();
                for(Film f:parsed){
                    defaultTags.addAll(f.genres);
                    if(!f.episodes.isEmpty()||Streams.embedded(f))defaultPlayable.add(f);
                    if(f.classic)classics.add(f);
                }
                bundled = java.util.Collections.unmodifiableList(parsed);
                return bundled;
            } catch (Exception failure) {
                if(loadedPack!=null){Profiles.state(context).edit().remove("packVersion").apply();loadedPack=null;return bundledFilms(context);}
                android.util.Log.e("Kadr", "Could not read bundled catalog", failure);
                return java.util.Collections.emptyList();
            }
        }
    }

    static byte[] readLimited(InputStream input, int limit) throws java.io.IOException {
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        byte[] block = new byte[8192];
        int read;
        while ((read = input.read(block)) != -1) {
            if (output.size() + read > limit) throw new java.io.IOException("File exceeds size limit");
            output.write(block, 0, read);
        }
        return output.toByteArray();
    }

    private static void append(List<Film> films, JSONArray rows, boolean personal) {
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row != null && !row.optString("id").isEmpty()) films.add(new Film(row, personal));
        }
    }

    private JSONArray personalRows() {
        try { return new JSONArray(prefs.getString("personal", "[]")); }
        catch (Exception ignored) { return new JSONArray(); }
    }

    void syncPersonal(){
        JSONArray rows=personalRows();
        Set<String> ids=new HashSet<>();
        for(Film f:films)if(f.personal)ids.add(f.id);
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            if(row!=null&&ids.add(row.optString("id"))){Film f=new Film(row,true);films.add(f);index(f);}
        }
    }
    Film addMedia(String title, String url, boolean local, boolean website) {
        return addMedia(title,url,local,website,"");
    }
    Film addMedia(String title,String url,boolean local,boolean website,String format) {
        if(website)url=VkVideo.canonical(url);
        String id = Playlists.id(url,website)+(format.isEmpty()?"":"-"+format);
        Film existing = find(id);
        if (existing != null) return existing;
        try {
            JSONObject item = new JSONObject().put("id", "main").put("name", title).put("url", url).put("format",format);
            JSONObject row = new JSONObject().put("id", id).put("title", title);
            if (website) row.put("description", "Сохранённая веб-страница.").put("official", url);
            else row.put("description", local ? "Видео с этого устройства." : "Видео по добавленной вами ссылке.")
                .put("episodes", new JSONArray().put(item));
            JSONArray rows = personalRows().put(row);
            prefs.edit().putString("personal", rows.toString()).apply();
            Film film = new Film(row, true);
            films.add(film);index(film);
            return film;
        } catch (org.json.JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    int merge(Playlists.Batch batch) throws Exception {
        JSONArray all=personalRows();
        Set<String> ids=new java.util.HashSet<>();
        for(Film f:films) ids.add(f.id);
        List<Film> added=new ArrayList<>();
        for(int i=0;i<batch.rows.length();i++){
            JSONObject row=batch.rows.getJSONObject(i);
            if(!ids.add(row.getString("id"))) continue;
            all.put(row);
            added.add(new Film(row,true));
        }
        if(added.isEmpty())return 0;
        String value=all.toString();
        if(all.length()>3000||value.length()>4000000)throw new Exception("Нет места в личном каталоге");
        prefs.edit().putString("personal",value).apply();
        films.addAll(added);for(Film f:added)index(f);
        return added.size();
    }

    void remove(Film film) {
        if (!film.personal) return;
        JSONArray rows = new JSONArray();
        JSONArray previous = personalRows();
        for (int i = 0; i < previous.length(); i++) {
            JSONObject row = previous.optJSONObject(i);
            if (row != null && !film.id.equals(row.optString("id"))) rows.put(row);
        }
        SharedPreferences.Editor edit = prefs.edit().putString("personal", rows.toString())
            .remove("list:"+film.id).remove("stars:"+film.id).remove("shelf:"+film.id).remove("changed:"+film.id).remove("m:" + film.id).remove("s:" + film.id).remove("r:" + film.id)
            .remove("recent:" + film.id).remove("stream:"+film.id);
        for(int i=0;i<film.parts.size();i++)edit.remove("done:"+film.id+":"+i);
        for (Episode episode : film.episodes) {
            String key = key(film, episode);
            for (String prefix : new String[]{"p:", "d:", "w:", "a:", "audio5:", "sub:"}) edit.remove(prefix + key);
        }
        edit.apply();
        films.remove(film);playable.remove(film);
    }

    Film find(String id) {
        for (Film film : films) if (film.id.equals(id)) return film;
        return null;
    }

    boolean saved(Film film) { return prefs.getBoolean("s:" + film.id, false); }
    void toggleSaved(Film film) { prefs.edit().putBoolean("s:" + film.id, !saved(film)).apply(); }
    int rating(Film film) { return prefs.getInt("r:" + film.id, 0); }
    void rate(Film film, int rating) { prefs.edit().putInt("r:" + film.id, rating).apply(); }
    boolean autoNext() { return prefs.getBoolean("auto-next", true); }
    void setAutoNext(boolean enabled) { prefs.edit().putBoolean("auto-next", enabled).apply(); }
    boolean fillScreen() { return prefs.getBoolean("fill-screen", false); }
    void setFillScreen(boolean fill) { prefs.edit().putBoolean("fill-screen", fill).apply(); }
    float playbackSpeed() { return prefs.getFloat("speed", 1f); }
    void setPlaybackSpeed(float speed) { prefs.edit().putFloat("speed", speed).apply(); }

    private String key(Film film, Episode episode) { return film.id + ":" + episode.id; }
    int position(Film film, Episode episode) { return prefs.getInt("p:" + key(film, episode), 0); }
    int duration(Film film, Episode episode) { return prefs.getInt("d:" + key(film, episode), 0); }
    boolean watched(Film film, Episode episode) { return prefs.getBoolean("w:" + key(film, episode), false); }
    int audio(Film film, Episode episode) { return prefs.getInt("a:" + key(film, episode), -1); }
    void audio(Film film, Episode episode, int track) { prefs.edit().putInt("a:" + key(film, episode), track).apply(); }
    String subtitles(Film film, Episode episode) { return prefs.getString("sub:" + key(film, episode), ""); }
    void subtitles(Film film, Episode episode, String uri) { prefs.edit().putString("sub:" + key(film, episode), uri).apply(); }

    void progress(Film film, Episode episode, int position, int duration, boolean completed) {
        if (duration <= 0) return;
        String key = key(film, episode);
        SharedPreferences.Editor edit = prefs.edit()
            .putInt("p:" + key, completed ? 0 : Math.min(position, duration - 1))
            .putInt("d:" + key, duration)
            .putString("recent:" + film.id, episode.id)
            .putLong("m:" + film.id, System.currentTimeMillis());
        if (completed) edit.putBoolean("w:" + key, true);
        boolean finished=completed && (!film.series||film.episodes.stream().allMatch(e->e==episode||watched(film,e)));
        if(finished||completed||position>=Math.min(15000,duration/3))mark(edit,film,finished);
        edit.apply();
    }

    int resume(Film film) {
        String recent = prefs.getString("recent:" + film.id, "");
        for (int i = 0; i < film.episodes.size(); i++) {
            Episode episode = film.episodes.get(i);
            if (!episode.id.equals(recent)) continue;
            if (position(film, episode) > 0) return i;
            if (watched(film, episode) && i + 1 < film.episodes.size() && !watched(film, film.episodes.get(i + 1))) return i + 1;
            break;
        }
        int firstUnwatched = -1;
        for (int i = 0; i < film.episodes.size(); i++) {
            Episode episode = film.episodes.get(i);
            if (position(film, episode) > 0) return i;
            if (firstUnwatched == -1 && !watched(film, episode)) firstUnwatched = i;
        }
        return Math.max(firstUnwatched, 0);
    }

    void recordStream(Film film,int part,int seconds) {
        SharedPreferences.Editor edit=prefs.edit().putLong("m:"+film.id,System.currentTimeMillis()).putBoolean("stream:"+film.id,true);
        if(seconds>=15)mark(edit,film,false);
        edit.apply();
    }
    boolean partWatched(Film f,int index){return prefs.getBoolean("done:"+f.id+":"+index,false);}
    void streamComplete(Film film,int index,boolean numbered){
        SharedPreferences.Editor e=prefs.edit();
        boolean all=!numbered;
        if(!numbered){
            e.putBoolean("done:"+film.id+":"+index,true);
            for(int i=0;i<film.parts.size();i++)if(i!=index&&!partWatched(film,i)){all=false;break;}
        }
        if(all)e.remove("stream:"+film.id);else e.putBoolean("stream:"+film.id,true);
        mark(e,film,all);e.apply();
    }
    static final String[] LABELS={"Без статуса","В планах","Смотрю","Просмотрено","На паузе","Брошено","Пересматриваю"};
    int status(Film f){
        int n=prefs.getInt("list:"+f.id,-1);
        if(n>=0&&n<LABELS.length)return n;
        if(!f.episodes.isEmpty()&&f.episodes.stream().allMatch(e->watched(f,e)))return 3;
        if(prefs.getLong("m:"+f.id,0)>0&&(prefs.getBoolean("stream:"+f.id,false)||f.episodes.stream().anyMatch(e->position(f,e)>0||watched(f,e))))return 2;
        return 0;
    }
    private void mark(SharedPreferences.Editor e,Film f,boolean done){
        int current=status(f);
        int next=done?3:current==3||current==6?6:2;
        e.putInt("list:"+f.id,next).putLong("changed:"+f.id,System.currentTimeMillis());
    }
    void status(Film f,int n){
        if(n>=0&&n<LABELS.length)prefs.edit().putInt("list:"+f.id,n).putLong("changed:"+f.id,System.currentTimeMillis()).apply();
    }
    int stars(Film f){return prefs.getInt("stars:"+f.id,0);}
    void stars(Film f,int n){if(n>=0&&n<=10)prefs.edit().putInt("stars:"+f.id,n).apply();}
    String shelf(Film f){return prefs.getString("shelf:"+f.id,"");}
    void shelf(Film f,String value){prefs.edit().putString("shelf:"+f.id,value.trim()).apply();}
    long updated(Film f){return Math.max(prefs.getLong("changed:"+f.id,0),prefs.getLong("m:"+f.id,0));}
    List<Film> mine(){
        Set<String> ids=new HashSet<>();
        for(String k:prefs.getAll().keySet()){
            int i=k.indexOf(':');
            if(i>0&&(k.startsWith("s:")||k.startsWith("list:")||k.startsWith("m:")||k.startsWith("r:")||k.startsWith("shelf:")||k.startsWith("stars:")))ids.add(k.substring(i+1));
        }
        List<Film> out=new ArrayList<>();
        if(ids.isEmpty()&&prefs.getString("personal","[]").equals("[]"))return out;
        for(Film f:films)if(ids.contains(f.id)||f.personal)out.add(f);
        out.sort(Comparator.comparingLong(this::updated).reversed());return out;
    }
    void addWatch(int seconds){if(seconds>0)prefs.edit().putLong("watchSeconds",watchTime()+seconds).apply();}
    long watchTime(){return prefs.getLong("watchSeconds",0);}
    boolean economy(){return prefs.getBoolean("eco",false);}
    boolean avoidAds(){return prefs.getBoolean("ads",true);}
    private String badKey(Streams.Choice c){return "bad:"+UUID.nameUUIDFromBytes(c.url.getBytes(StandardCharsets.UTF_8));}
    void reject(Streams.Choice c){prefs.edit().putBoolean(badKey(c),true).apply();}
    boolean blocked(Streams.Choice c){return prefs.getBoolean(badKey(c),false)||(feed!=null&&feed.blocked.contains(Feed.canonical(c)));}
    void restoreSources(){restoreSources(prefs);}
    static void restoreSources(SharedPreferences prefs){
        SharedPreferences.Editor e=prefs.edit();for(String k:prefs.getAll().keySet())if(k.startsWith("bad:"))e.remove(k);e.apply();
    }
    void reliability(Streams.Choice c,boolean good){
        String k="reliable:"+c.kind;
        prefs.edit().putInt(k,Math.min(5,Math.max(-5,prefs.getInt(k,0)+(good?1:-2)))).apply();
    }
    

    List<Film> history(boolean ongoing) {
        List<Film> result = new ArrayList<>();
        Map<String,?> values=prefs.getAll();
        for (Film film : mine()) {
            if (!values.containsKey("m:" + film.id)) continue;
            if(ongoing&&prefs.getInt("list:"+film.id,-1)>=0&&status(film)!=2&&status(film)!=6)continue;
            if (ongoing && !prefs.getBoolean("stream:"+film.id,false) && film.episodes.stream().noneMatch(e -> position(film, e) > 0)
                && (!film.series || film.episodes.stream().allMatch(e -> watched(film, e)))) continue;
            result.add(film);
        }
        result.sort(Comparator.comparingLong((Film f) -> prefs.getLong("m:" + f.id, 0)).reversed());
        return result;
    }

    Set<String> genres() {
        return new LinkedHashSet<>(tags);
    }

    private static int weight(Map<String,?> data,String key){
        Object x=data.get(key);return x instanceof Integer?(int)x:0;
    }
    List<Film> recommend(Film anchor) {return recommend(anchor,anchor==null);}
    List<Film> recommend(Film anchor,boolean readyOnly) {
        Map<String,?> data=prefs.getAll();
        Set<String> signalIds=new HashSet<>();
        for(String key:data.keySet())if(key.startsWith("s:")||key.startsWith("m:")||key.startsWith("r:"))signalIds.add(key.substring(2));
        Map<String,Integer> genres=new HashMap<>(),directors=new HashMap<>(),castVotes=new HashMap<>();
        long now=System.currentTimeMillis();
        for(String k:data.keySet())if(k.startsWith("list:")||k.startsWith("stars:"))signalIds.add(k.substring(k.indexOf(':')+1));
        Set<String> suppress=new HashSet<>();
        for(Film f:mine()){
            if(!signalIds.contains(f.id))continue;
            int vote=weight(data,"r:"+f.id);
            int w=vote*5+(Boolean.TRUE.equals(data.get("s:"+f.id))?3:0);
            int score=stars(f),state=status(f);
            if(score>0)w+=(score-6)*2;
            if(state==1)w+=2;
            if(state==5)w-=5;
            if(state==3)w+=2;
            if(state==3&&prefs.getBoolean("hide-watched",true)||state==5||state==4||score>0&&score<5)suppress.add(f.id);
            Object played=data.get("m:"+f.id);
            if(played instanceof Long && vote>=0)w+=now-(long)played<14L*86400000?2:1;
            if(w==0)continue;
            for(String g:f.genres)genres.merge(g,w,Integer::sum);
            if(!f.cast.isEmpty())for(String actor:f.cast.split(", "))if(!actor.isEmpty())castVotes.merge(actor,w,Integer::sum);
            if(!f.director.isEmpty())directors.merge(f.director,w,Integer::sum);
        }
        class Pick {
            Film film;int score;
            Pick(Film f,int s){film=f;score=s;}
        }
        int limit=anchor==null?64:28;
        PriorityQueue<Pick> best=new PriorityQueue<>(Comparator.comparingInt(p->p.score));
        String[] actors=anchor==null||anchor.cast.isEmpty()?new String[0]:anchor.cast.split(", ");
        for(Film f:readyOnly?playable:films){
            if(f.title.startsWith("VK Видео · ")||f==anchor||f.personal||suppress.contains(f.id)||anchor!=null&&anchor.id.equals(f.id))continue;
            boolean ready=!f.episodes.isEmpty()||Streams.embedded(f);
            if(readyOnly&&!ready||anchor==null&&!readyOnly&&ready||signalIds.contains(f.id)&&weight(data,"r:"+f.id)<0)continue;
            int score=(int)Math.round(f.publicRating*2)+(f.ru?10:0)+(ready?10:0)+(f.classic?3:0);
            if(signalIds.contains(f.id)&&data.containsKey("m:"+f.id))score-=30;
            if(signalIds.contains(f.id)&&Boolean.TRUE.equals(data.get("s:"+f.id)))score+=3;
            if(f.curated)score+=8;
            if(!f.cast.isEmpty()&&!castVotes.isEmpty()){
                int boost=0;
                for(String name:f.cast.split(", "))boost+=castVotes.getOrDefault(name,0);
                score+=Math.max(-12,Math.min(15,boost));
            }
            int shared=0;
            for(String g:f.genres){
                score+=Math.max(-9,Math.min(12,genres.getOrDefault(g,0)));
                if(anchor!=null && anchor.genres.contains(g))shared++;
            }
            if(!f.director.isEmpty())score+=Math.max(-20,Math.min(24,directors.getOrDefault(f.director,0)*3));
            if(anchor!=null){
                boolean filmmaker=!anchor.director.isEmpty()&&anchor.director.equals(f.director);
                int overlap=0;
                for(String name:actors)if(f.cast.contains(name))overlap++;
                String a=anchor.normalizedTitle,b=f.normalizedTitle;
                boolean seriesLink=a.length()>3&&b.length()>3&&(a.startsWith(b+" ")||b.startsWith(a+" "));
                if(shared==0&&!filmmaker&&overlap==0&&!seriesLink&&!anchor.genres.isEmpty())continue;
                score+=shared*16+(filmmaker?65:0)+overlap*17+(seriesLink?48:0);
                if(anchor.series==f.series)score+=9;
                if(anchor.year>0&&f.year>0)score+=Math.max(0,10-Math.abs(anchor.year-f.year)/2);
            }
            int shuffle=f.id.hashCode()^(int)(now/86400000L);shuffle*=0x45d9f3b;score+=Math.floorMod(shuffle^(shuffle>>>16),6);
            if(best.size()<limit||best.peek().score<score){
                best.add(new Pick(f,score));if(best.size()>limit)best.remove();
            }
        }
        LinkedList<Film> out=new LinkedList<>();while(!best.isEmpty())out.addFirst(best.remove().film);
        if(anchor==null){
            Set<String> seen=new HashSet<>();List<Film> lower=new ArrayList<>();
            for(Iterator<Film> it=out.iterator();it.hasNext();){
                Film f=it.next();
                if(!f.director.isEmpty()&&!seen.add(f.director)){it.remove();lower.add(f);}
            }
            out.addAll(lower);
        }
        return out;
    }
    int mask(){return ServiceRegistry.mask(prefs);}
    String sources(){
        ArrayList<String> list=new ArrayList<>();int mask=mask();
        for(int i=0;i<Finder.NAMES.length;i++)if((mask&(1<<i))!=0)list.add(Finder.NAMES[i]);return String.join(", ",list);
    }
    boolean network(){return prefs.getBoolean("network",true)&&mask()!=0;}
    boolean accept(Finder.Hit hit,boolean exact){return hit.provider!=0&&(hit.provider!=1||hit.trustedChannel)&&!blocked(hit.choice())&&(!exact||!prefs.getBoolean("strict",false)||hit.confidence>=90);}
    Streams.Choice pinned(Offline.Target target){
        Streams.Choice c=Streams.convert(prefs.getString("pinned:"+target.key,""),"Моя публикация",75000);
        return c==null||blocked(c)?null:c;
    }
    void remember(String key,Streams.Choice c){
        String url=Feed.canonical(c);
        if(!url.isEmpty()&&prefs.getBoolean("remember",true)&&!blocked(c))
            prefs.edit().putString("choice:"+key,url).putLong("picked:"+key,System.currentTimeMillis()).apply();
    }
    Streams.Choice previous(String key){
        if(!prefs.getBoolean("remember",true)||System.currentTimeMillis()-prefs.getLong("picked:"+key,0)>30L*86400000){
            if(!network()||!prefs.getBoolean("prefetch",false)||System.currentTimeMillis()-prefs.getLong("matchtime:"+key,0)>2L*86400000)return null;
            Streams.Choice found=Streams.convert(prefs.getString("match:"+key,""),"",0);
            return found==null||"yt".equals(found.kind)||"rt".equals(found.kind)||blocked(found)?null:found;
        }
        Streams.Choice c=Streams.convert(prefs.getString("choice:"+key,""),"",25000);
        return c==null||"yt".equals(c.kind)||"rt".equals(c.kind)||blocked(c)?null:c;
    }
    void network(boolean enabled){prefs.edit().putBoolean("network",enabled).apply();}
    String preferred(){return prefs.getString("preferred","auto");}
    void noteAd(){
        long period=System.currentTimeMillis()/86400000L;
        int count=prefs.getLong("ad-day",-1L)==period?prefs.getInt("rt-count",0):0;
        prefs.edit().putLong("ad-day",period).putInt("rt-count",Math.min(100,count+1)).apply();
    }
    boolean manyAds(){return prefs.getLong("ad-day",-1L)==System.currentTimeMillis()/86400000L && prefs.getInt("rt-count",0)>=2;}
    void sortVideo(List<Streams.Choice> items){
        items.removeIf(this::blocked);
        items.sort((a,b)->Integer.compare(b.score+40*prefs.getInt("reliable:"+b.kind,0),a.score+40*prefs.getInt("reliable:"+a.kind,0)));
        String p=preferred();
        if(!p.equals("auto"))items.sort(Comparator.comparingInt(x->x.kind.equals(p)?0:1));
        String studio=prefs.getString("studio","");
        if(!studio.isEmpty())items.sort(Comparator.comparingInt(x->-Rules.studioScore(x.label,studio)));
        if(avoidAds()&&preferred().equals("auto")&&manyAds())items.sort(Comparator.comparingInt(x->x.kind.equals("rt")?1:0));
    }
    void prefer(String value){prefs.edit().putString("preferred",value).apply();}
    static String why(Film a,Film b){
        if(!a.director.isEmpty()&&a.director.equals(b.director))return a.director;
        for(String g:b.genres)if(a.genres.contains(g))return g;
        return b.series?"Сериал":"Фильм";
    }

    static String normalize(String input) {
        String normalized = Normalizer.normalize(input.toLowerCase(Locale.ROOT), Normalizer.Form.NFKD);
        return SEPARATOR.matcher(MARK.matcher(normalized).replaceAll("")).replaceAll(" ").trim();
    }

    static final class Search {
        private final String query;
        private final String[] tokens;
        Search(String input) {
            query = normalize(input);
            tokens = query.isEmpty() ? new String[0] : query.split(" ");
        }

        int rank(Film film) {
            if (tokens.length == 0) return 0;
            if (film.normalizedTitle.equals(query) || film.normalizedOriginal.equals(query)) return 0;
            if (film.normalizedTitle.startsWith(query) || film.normalizedOriginal.startsWith(query)) return 1;
            if (film.searchText.contains(query)) return 2;
            boolean fuzzy = false;
            for (String token : tokens) {
                if (film.searchText.contains(token)||film.plot>=0&&token.length()==4&&token.equals(String.valueOf(film.year))) continue;
                if (token.length() < 4) return -1;
                boolean near = false;
                if(film.terms==null){
                    if(tokens.length==1&&oneEdit(token,film.normalizedTitle)){fuzzy=true;continue;}
                    return -1;
                }
                for (String word : film.terms) if (oneEdit(token, word)) { near = true; break; }
                if (!near) return -1;
                fuzzy = true;
            }
            return fuzzy ? 4 : 3;
        }
    }

    private static boolean oneEdit(String a, String b) {
        if (Math.abs(a.length() - b.length()) > 1) return false;
        if (a.length() > b.length()) return oneEdit(b, a);
        int i = 0, j = 0, edits = 0;
        while (i < a.length() && j < b.length()) {
            if (a.charAt(i) == b.charAt(j)) { i++; j++; continue; }
            if (++edits > 1) return false;
            if (a.length() == b.length()) {
                if (i + 1 < a.length() && a.charAt(i) == b.charAt(j + 1) && a.charAt(i + 1) == b.charAt(j)) {
                    i += 2;
                    j += 2;
                    continue;
                }
                i++;
            }
            j++;
        }
        return edits + b.length() - j <= 1;
    }
}
