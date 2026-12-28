package app.kadr;

import org.json.*;
import java.util.*;

/** One data-only parser for imported catalogs and replies to exact-episode lookups. */
final class SourceCatalog {
    private static final String[] GROUP={"seasons","episodes","variants"};
    private static final String[] KEYS={"id","kp","imdb","type","year","season","ep"};
    private static final String[] META={"title","author","feed_name","channel","description","label","studio",
        "lang","ru","quality","ads","duration","expiresAt","is_adult","is_paid","is_short","is_locked",
        "is_audio","is_hidden","is_deleted","is_blocked","is_livestream","is_allowed_embedding"};
    private final JSONArray rows=new JSONArray();
    private int nodes,characters;
    private static void reject()throws JSONException{throw new JSONException("Invalid playlist");}
    // Extended M3U imports are data only. Do not follow nested playlists, directives,
    // injected headers or arbitrary web pages. Exact IDs prevent title-based guesses.
    private static final java.util.regex.Pattern ATTR=java.util.regex.Pattern.compile(
        "\\G\\s+([A-Za-z0-9_-]{1,32})=\"([^\"\\r\\n]{0,180})\"");
    static JSONArray parse(String raw)throws JSONException{
        String text=raw.trim();
        if(text.startsWith("\ufeff"))text=text.substring(1).trim();
        if(!text.startsWith("#EXTM3U"))return read(new JSONObject(text));
        JSONArray result=new JSONArray();JSONObject item=null;
        for(String line:text.split("\\r?\\n")){
            line=line.trim();
            if(line.isEmpty())continue;
            if(line.startsWith("#EXT-X-"))reject();
            if(line.startsWith("#EXTINF:")){
                item=null;
                if(line.length()>4096)continue;
                int comma=line.indexOf(',',8);
                if(comma<0)continue;
                String head=line.substring(8,comma);
                int start=head.indexOf(' ');
                if(start<=0||!head.substring(0,start).matches("-?[0-9]{1,7}"))continue;
                JSONObject row=new JSONObject();
                int duration=Integer.parseInt(head.substring(0,start));
                if(duration>0)row.put("duration",duration);
                row.put("title",line.substring(comma+1).trim());
                java.util.regex.Matcher m=ATTR.matcher(head).region(start,head.length());
                boolean invalid=false;
                while(m.find()){
                    start=m.end();String k=m.group(1).toLowerCase(Locale.ROOT),v=m.group(2).trim();
                    if(k.equals("tvg-id"))k="id";
                    if(k.equals("tvg-language"))k="lang";
                    if(k.equals("episode"))k="ep";
                    if(k.equals("tvg-name"))k="label";
                    if(!(k.matches("id|kp|imdb|type|year|season|ep|studio|quality|lang|label|ads|channel|author|ru")))continue;
                    if(row.has(k)){invalid=true;break;}
                    if(k.matches("season|ep|year")&&!v.matches("[1-9][0-9]{0,3}")){invalid=true;break;}
                    if(k.matches("ads|ru"))row.put(k,"1".equals(v)||"true".equalsIgnoreCase(v));
                    else row.put(k,v);
                }
                if(invalid||!head.substring(start).trim().isEmpty()||row.has("season")!=row.has("ep"))continue;
                if(row.has("id")||row.has("kp")||row.has("imdb"))item=row;
            }else if(!line.startsWith("#")){
                if(item!=null&&line.startsWith("https://")&&Rules.validate(line)){
                    if(result.length()>=5000)reject();
                    result.put(item.put("url",line));
                }
                item=null;
            }else item=null;
        }
        return read(new JSONObject().put("links",result));
    }
    static JSONArray read(JSONObject doc)throws JSONException{
        SourceCatalog c=new SourceCatalog();
        c.expand(doc.getJSONArray("links"),new JSONObject(),0);
        return c.rows;
    }
    private void expand(JSONArray list,JSONObject parent,int depth)throws JSONException{
        for(int i=0;i<list.length();i++){
            if(++nodes>12000)reject();
            JSONObject src=list.optJSONObject(i);
            if(src==null)continue;
            int group=-1;
            for(int g=0;g<GROUP.length;g++)if(src.has(GROUP[g])){
                if(group>=0||g<depth||src.has("url"))reject();
                group=g;
            }
            if(depth==1&&(!src.has("season")||src.optInt("season",0)<1||group!=1))continue;
            if(depth==2&&(!src.has("ep")||src.optInt("ep",0)<1))continue;
            JSONObject row=new JSONObject();
            boolean skip=false;
            for(String key:KEYS){
                if(src.has(key)&&parent.has(key)&&!src.optString(key).equals(parent.optString(key)))skip=true;
                if(src.has(key))row.put(key,src.get(key));else if(parent.has(key))row.put(key,parent.get(key));
            }
            for(String key:KEYS)if(row.has(key)){
                Object value=row.get(key);
                if(!(value instanceof String||value instanceof Number)||value.toString().length()>120)skip=true;
            }
            if(skip||group==1&&row.optInt("season",0)<1)continue;
            if(src.has("episode")&&(!row.has("ep")||src.optInt("episode",-1)!=row.optInt("ep",0)))continue;
            if(src.has("is_allowed_embedding")&&!src.optBoolean("is_allowed_embedding",false)||
               src.optBoolean("is_blocked")||src.optBoolean("is_adult"))continue;
            if(Trust.reject(src,src.optString("title"))||Program.extra(src.optString("label"))||
               Program.extra(src.optString("studio"))||Trust.unwanted(src.optString("label"))||
               Trust.unwanted(src.optString("studio")))continue;
            // Do not let a clean child overwrite a warning on the enclosing record.
            if(group>=0&&(Program.extra(src.optString("title"))||Trust.unwanted(src.optString("title"))))continue;
            if(row.optInt("season")>0&&row.optInt("ep")>0&&
               (Program.mismatch(src.optString("title"),row.optInt("season"),row.optInt("ep"))||
                Program.mismatch(src.optString("label"),row.optInt("season"),row.optInt("ep"))))continue;
            for(String key:META){
                Object value=src.has(key)?src.get(key):parent.opt(key);
                if(value==null||JSONObject.NULL.equals(value))continue;
                if(key.equals("author")&&value instanceof JSONObject)value=((JSONObject)value).optString("name","");
                if(value instanceof String)value=Finder.trim((String)value,key.equals("description")?2500:180);
                if(value instanceof String||value instanceof Number||value instanceof Boolean)row.put(key,value);
            }
            if(parent.optBoolean("ads"))row.put("ads",true);
            if(parent.has("expiresAt"))row.put("expiresAt",Math.min(parent.optLong("expiresAt",0),row.optLong("expiresAt",0)));
            if(group>=0){
                expand(src.getJSONArray(GROUP[group]),row,group+1);
                continue;
            }
            if(rows.length()>=5000)reject();
            row.put("url",src.optString("url",""));
            // Markers belong only to this cut. Never copy them across variants.
            if(src.optJSONObject("markers")!=null)row.put("markers",src.getJSONObject("markers"));
            characters+=row.toString().length();
            if(characters>3000000)reject();
            rows.put(row);
        }
    }
    static String quality(JSONObject row){
        String q=row.optString("quality","").trim().toLowerCase(Locale.ROOT);
        if(q.matches("(?:240|360|480|540|576|720|1080|1440|2160)p?"))return q.endsWith("p")?q:q+"p";
        return q.matches("sd|hd|full hd|4k")?q.toUpperCase(Locale.ROOT):"";
    }
    static boolean goodFor(JSONObject v,PlayPlan plan){
        if(v.has("id")&&!v.optString("id").equals(plan.film.id)||
           v.has("type")&&!(plan.film.series?"series":"film").equals(v.optString("type"))||
           v.has("season")&&v.optInt("season",-1)!=plan.season||v.has("ep")&&v.optInt("ep",-1)!=plan.number||
           v.has("episode")&&v.optInt("episode",-1)!=plan.number||
           !plan.film.series&&plan.film.year>0&&v.optInt("year")>0&&v.optInt("year")!=plan.film.year)return false;
        String u=v.optString("url");
        return !Trust.reject(v,plan.film.title)&&!Program.reject(v.optString("title"),plan)&&
            !Program.reject(v.optString("label"),plan)&&!Program.reject(v.optString("studio"),plan)&&
            !Program.promoUrl(u)&&!Program.wrongPath(u,plan)&&!Program.tooShort(plan,v.optLong("duration",0))&&
            (!v.has("expiresAt")||v.optLong("expiresAt",0)>System.currentTimeMillis()/1000+5);
    }
}
