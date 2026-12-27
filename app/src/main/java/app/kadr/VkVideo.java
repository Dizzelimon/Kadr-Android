package app.kadr;
import java.util.*;
import java.util.regex.*;
import java.io.*;
import org.json.*;

/** Public VK Video links. Never send browser state or follow login pages. */
final class VkVideo {
    static final String GROUP="https://vk.ru/topfilm2020";
    static final String[] SEEDS={"-211136476_456240041","-170333242_456239914","-220018529_456239367","-134385259_456242937","-218217231_456240237"};
    static String canonical(String url){
        Matcher m=Streams.VK.matcher(url);
        return m.matches()?"https://vk.ru/video"+m.group(1)+"_"+m.group(2):url;
    }
    static String clean(String s){
        return Finder.trim(s.replaceAll("<[^>]{1,512}>"," ").replace("&quot;","\"").replace("&#39;","'").replace("&#039;","'").replace("&nbsp;"," ").replace("&amp;","&"),180);
    }
    private static final Pattern ATTR=Pattern.compile("([a-zA-Z-]+)\\s*=\\s*([\"'])(.*?)\\2",Pattern.DOTALL);
    static String attr(String tag,String name){
        Matcher m=ATTR.matcher(tag);
        while(m.find())if(m.group(1).equalsIgnoreCase(name))return m.group(3).replace("&amp;","&");
        return "";
    }
    static String meta(String raw,String key){
        Matcher m=Pattern.compile("(?is)<meta\\s+[^>]{1,4096}>").matcher(raw);
        while(m.find()){
            String tag=m.group();
            if(key.equals(attr(tag,"property"))||key.equals(attr(tag,"itemprop"))||key.equals(attr(tag,"name")))return attr(tag,"content");
        }
        return "";
    }
    private static final Pattern ANCHOR=Pattern.compile("(?is)<a\\s+[^>]{1,1800}>");
    private static final Pattern TIME=Pattern.compile("(?<!\\d)(?:\\d{1,2}:)?\\d{1,2}:[0-5]\\d(?!\\d)");
    private static final Pattern VIDEO=Pattern.compile("(?:https://(?:(?:m|www)\\.)?(?:vk\\.ru|vkvideo\\.ru|vk\\.com))?/video(-?[0-9]{1,16}_[0-9]{1,16})(?:[/?#].*)?");
    static JSONArray parse(String raw)throws Exception{
        Map<String,JSONObject> items=new LinkedHashMap<>();
        Matcher link=ANCHOR.matcher(raw);
        boolean page=false;
        while(link.find()&&items.size()<180){
            String tag=link.group();
            Matcher id=VIDEO.matcher(attr(tag,"href"));
            if(!id.matches())continue;
            page=true;
            String key=id.group(1);
            int end=Math.min(raw.length(),link.end()+2500);
            String sub=raw.substring(link.end(),end);
            int stop=sub.indexOf("</a>");
            if(stop>=0)sub=sub.substring(0,stop);
            String title=attr(tag,"title");
            if(title.isEmpty())title=attr(tag,"aria-label");
            if(title.isEmpty())title=clean(sub);
            title=clean(TIME.matcher(title).replaceAll(" "));
            Matcher dur=TIME.matcher(clean(sub)+" "+attr(tag,"aria-label"));
            int seconds=dur.find()?Finder.seconds(dur.group()):0;
            JSONObject row=items.get(key);
            if(row==null){row=new JSONObject().put("link","https://vk.ru/video"+key);items.put(key,row);}
            if(title.length()>1&&(!row.has("title")||row.optString("title").length()<title.length()))row.put("title",title);
            if(seconds>0)row.put("duration",seconds);
        }
        if(!page&&!raw.contains("video_search_empty"))throw new IOException("VK не вернул открытый список");
        JSONArray result=new JSONArray();
        for(JSONObject row:items.values())if(row.has("title"))result.put(row);
        return result;
    }
    static JSONArray group()throws Exception{
        JSONArray rows=parse(Finder.fetch(GROUP,4500000)),result=new JSONArray();
        for(int i=0;i<rows.length()&&result.length()<60;i++){
            JSONObject r=rows.getJSONObject(i);
            if(Trust.reject(r,"")||r.optInt("duration")<900)continue;
            String link=r.getString("link");
            result.put(new JSONObject().put("id",Playlists.id(link,true)).put("title",r.getString("title")).put("official",link)
                .put("minutes",r.getInt("duration")/60).put("genres",new JSONArray().put("VK Видео")).put("producer","topfilm2020"));
        }
        return result;
    }
    static JSONObject seed(int n,String title,String image)throws Exception{
        String link="https://vk.ru/video"+SEEDS[n];
        return new JSONObject().put("id",Playlists.id(link,true)).put("title",title.isEmpty()?"VK Видео · 0"+(n+1):title)
            .put("genres",new JSONArray().put("VK Видео")).put("image",image).put("official",link)
            .put("description","Из твоей подборки VK Видео. Публикация "+SEEDS[n]+". Доступность зависит от автора и площадки.");
    }
    static JSONObject load(int n)throws Exception{
        String raw=Finder.fetch("https://vk.ru/video"+SEEDS[n],3800000);
        String title=clean(meta(raw,"og:title")).replaceFirst("(?i)\\s*[-|—–]\\s*(?:VK Видео|ВКонтакте|VK)$","").trim();
        if(title.length()<2||title.matches("(?iu).*(вход|войти|недоступн|авторизац|access denied|sign in|login|заблокир).*")||title.matches("(?iu)VK( Видео)?|ВКонтакте"))throw new IOException();
        String image=meta(raw,"og:image");
        if(!image.matches("https://[a-zA-Z0-9.-]+\\.(?:userapi\\.com|vk\\.com|vk\\.ru|vkvideo\\.ru|vkuseraudio\\.net)/[^\\s]{1,1400}"))image="";
        return seed(n,title,image);
    }
    static JSONArray collection(android.content.SharedPreferences p){
        JSONArray results=new JSONArray();
        try{
            for(int i=0;i<SEEDS.length;i++){
                JSONObject row=null;
                try{row=new JSONObject(p.getString("vk-card:"+i,""));}catch(Exception ignored){}
                results.put(row==null?seed(i,"",""):row);
            }
            JSONArray group=new JSONArray(p.getString("vk-group","[]"));Set<String> ids=new HashSet<>();
            for(int i=0;i<results.length();i++)ids.add(results.getJSONObject(i).getString("id"));
            for(int i=0;i<group.length();i++)if(ids.add(group.getJSONObject(i).getString("id")))results.put(group.get(i));
        }catch(Exception ignored){}
        return results;
    }
}
