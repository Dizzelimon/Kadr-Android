package app.kadr;

import org.json.*;
import java.util.*;
import java.util.regex.Matcher;

/** Public, moderated metadata deltas on top of the immutable offline catalog. */
final class Feed {
    static final String KEY="feed6";
    final LinkedHashMap<String,JSONObject> cards=new LinkedHashMap<>();
    final Map<String,List<JSONObject>> links=new HashMap<>();
    final Set<String> blocked=new HashSet<>();
    final ArrayList<String> featured=new ArrayList<>();
    String headline="";
    static String id(String s){
        if(!s.matches("[a-zA-Z0-9_-]{1,115}")||s.matches("(series-)?(media|page)-.*"))throw new IllegalArgumentException("Неверный ID");
        return s;
    }
    static String canonical(Streams.Choice c){
        if(c==null)return "";
        if(c.kind.equals("yt") && c.url.matches("[a-zA-Z0-9_-]{11}"))return "https://www.youtube.com/watch?v="+c.url;
        if(c.kind.equals("rt")&&!c.url.contains("&p="))return c.url.split("\\?")[0];
        if(c.kind.equals("ia"))return c.url;
        if(c.kind.equals("vk")){
            Matcher m=java.util.regex.Pattern.compile("oid=(-?[0-9]+)&id=([0-9]+)").matcher(c.url);
            if(m.find())return "https://vk.com/video"+m.group(1)+"_"+m.group(2);
        }
        if(c.kind.equals("ok"))return c.url.split("\\?")[0].replace("/videoembed/","/video/");
        return "";
    }
    static String normalizeUrl(String url){
        String s=canonical(url.length()>300?null:Streams.convert(url,"",0));
        if(s.isEmpty())throw new IllegalArgumentException("Нужна открытая ссылка на конкретное видео");
        return s;
    }
    static JSONArray array(JSONObject obj,String name,int max)throws Exception{
        JSONArray a=obj.has(name)?obj.getJSONArray(name):new JSONArray();
        if(a.length()>max)throw new IllegalArgumentException("Слишком много записей");
        return a;
    }
    static String caption(String value,int max){
        if(value.trim().isEmpty()||value.length()>max)throw new IllegalArgumentException("Проверь название");
        return value.trim();
    }
    Feed(String raw)throws Exception{
        if(raw.getBytes("UTF-8").length>680000)throw new IllegalArgumentException("Слишком большой выпуск каталога");
        JSONObject doc=new JSONObject(raw);
        if(doc.optInt("format",1)!=1)throw new IllegalArgumentException("Обнови Кадр");
        JSONArray items=array(doc,"cards",1500);
        for(int i=0;i<items.length();i++){
            JSONObject r=items.getJSONObject(i);
            String key=id(r.getString("id"));int year=r.getInt("year");
            if(year<1880||year>2100||r.optInt("minutes")<0||r.optInt("minutes")>1000)throw new IllegalArgumentException("Проверь год и длительность");
            JSONObject card=new JSONObject().put("id",key).put("title",caption(r.getString("title"),150))
                .put("year",year).put("minutes",r.optInt("minutes")).put("series",r.optBoolean("series"))
                .put("description",Finder.trim(r.optString("description",""),1500))
                .put("genres",new JSONArray().put(caption(r.optString("genre","Новинки"),50)));
            String image=r.optString("image","");
            if(image.matches("https://(st\\.kp\\.yandex\\.net|image\\.tmdb\\.org|static\\.tvmaze\\.com)/[\\w./-]{1,280}"))card.put("image",image);
            cards.put(key,card);
        }
        JSONArray deny=array(doc,"blocked",3200);
        for(int i=0;i<deny.length();i++)blocked.add(normalizeUrl(deny.getString(i)));
        JSONArray selected=array(doc,"featured",40);
        for(int i=0;i<selected.length();i++)featured.add(id(selected.getString(i)));
        headline=caption(doc.optString("headline","Выбор редакции"),60);
        JSONArray add=array(doc,"links",2500);
        for(int i=0;i<add.length();i++){
            JSONObject x=add.getJSONObject(i);
            String key=id(x.getString("id")),url=normalizeUrl(x.getString("url"));
            int s=x.optInt("season"),e=x.optInt("ep");
            if(s<0||s>999||e<0||e>9999||(s==0)!=(e==0))throw new IllegalArgumentException("Проверь номер серии и сезон");
            if(blocked.contains(url))continue;
            JSONObject row=new JSONObject().put("url",url).put("season",s).put("ep",e).put("ru",x.optBoolean("ru"));
            links.computeIfAbsent(key,t->new ArrayList<>()).add(row);
        }
    }
    static boolean usable(JSONObject p){
        JSONArray vs=p.optJSONArray("videos");
        if(vs!=null&&vs.length()>0)return true;
        return p.has("YouTube")||p.has("RUTUBE")||p.has("VK Видео")||p.has("OK");
    }
    void patch(Library.Film f)throws Exception{
        List<JSONObject> rows=links.get(f.id);
        if(rows==null||!f.episodes.isEmpty())return;
        f.parts=new ArrayList<>(f.parts);
        for(JSONObject link:rows){
            int s=link.getInt("season"),n=link.getInt("ep");
            if(f.series!=(s>0))continue;
            JSONObject part=null;int idx=-1;
            for(int j=0;j<f.parts.size();j++){
                JSONObject test=f.parts.get(j);
                if(Streams.season(test)==s&&Streams.episode(test)==n){idx=j;part=new JSONObject(test.toString());break;}
            }
            if(part==null)part=new JSONObject().put("name",s>0?"Сезон "+s+" · Серия "+n:f.title).put("season",s).put("ep",n);
            boolean ru=link.getBoolean("ru");
            JSONArray next=new JSONArray().put(new JSONObject().put("url",link.getString("url"))
                .put("label",ru?"Кадр · проверено RU":"Кадр · проверено").put("score",ru?60000:55000));
            JSONArray old=part.optJSONArray("videos");
            if(old!=null)for(int k=0;k<old.length();k++)if(!link.getString("url").equals(old.getJSONObject(k).optString("url")))next.put(old.get(k));
            part.put("videos",next);
            if(idx<0)f.parts.add(part);else f.parts.set(idx,part);
            f.ru|=ru;f.curated=true;
        }
    }
    void apply(List<Library.Film> films)throws Exception{
        HashMap<String,JSONObject> missing=new LinkedHashMap<>(cards);
        for(int i=0;i<films.size();i++){
            Library.Film f=films.get(i);
            JSONObject change=missing.remove(f.id);
            if(change==null&&!links.containsKey(f.id))continue;
            Library.Film copy=new Library.Film(f,change);
            patch(copy);films.set(i,copy);
        }
        for(JSONObject card:missing.values()){
            Library.Film f=new Library.Film(card,false);patch(f);films.add(f);
        }
    }
}
