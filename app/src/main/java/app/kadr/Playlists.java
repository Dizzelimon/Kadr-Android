package app.kadr;

import org.json.JSONArray;
import org.json.JSONObject;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** Accept only inert metadata and HTTPS links. No headers, scripts or file paths from playlists. */
final class Playlists {
    static final int MAX_BYTES = 2*1024*1024, MAX_ROWS = 1500;
    static final class Batch {
        final JSONArray rows = new JSONArray();
        final Set<String> ids = new HashSet<>();
        int skipped, clips;
        void add(JSONObject row) throws Exception {
            int count = row.has("episodes") ? row.getJSONArray("episodes").length() : row.has("parts") ? row.getJSONArray("parts").length() : 1;
            if (clips+count>MAX_ROWS) throw new Exception("Не больше 1500 видео за один импорт");
            if (ids.add(row.getString("id"))) { rows.put(row); clips+=count; }
            else skipped++;
        }
    }
    static String id(String url, boolean page) {
        return (page?"page-":"media-")+UUID.nameUUIDFromBytes(url.getBytes(StandardCharsets.UTF_8));
    }
    static boolean valid(String url) {
        try {
            URI uri=new URI(url);
            return url.startsWith("https://") && url.length()<=4096 && uri.getHost()!=null && uri.getUserInfo()==null;
        } catch (Exception bad) { return false; }
    }
    static boolean website(String url) {
        String host=URI.create(url).getHost().toLowerCase(Locale.ROOT);
        for (String provider : new String[]{"youtube.com","youtu.be","rutube.ru","ok.ru","vk.ru","vk.com","vkvideo.ru","yandex.ru","ya.ru","mosfilm.ru","kinopoisk.ru","youtube-nocookie.com","ntv.ru","1tv.ru","smotrim.ru","ctc.ru"})
            if (host.equals(provider)||host.endsWith("."+provider)) return true;
        return false;
    }
    private static String title(String name,String url) {
        name=name.replaceAll("[\\p{Cntrl}]"," ").trim();
        if(name.isEmpty()) {
            URI uri=URI.create(url);
            String path=uri.getPath();
            name=path.substring(path.lastIndexOf('/')+1);
            if(name.isEmpty()) name=uri.getHost();
        }
        return name.substring(0,Math.min(160,name.length()));
    }
    private static void one(Batch batch,String name,String link,boolean page,boolean ru,String genre) throws Exception {
        if(!valid(link)){batch.skipped++;return;}
        link=VkVideo.canonical(link);
        name=title(name,link);
        page=page||website(link)||Streams.convert(link,"",0)!=null;
        JSONObject row=new JSONObject().put("id",id(link,page)).put("title",name).put("ru",ru);
        if(!genre.isEmpty() && genre.length()<48) row.put("genres",new JSONArray().put(genre));
        if(page) row.put("official",link);
        else row.put("episodes",new JSONArray().put(new JSONObject().put("id","main").put("url",link).put("name",name)));
        batch.add(row);
    }
    private static void variants(Batch result, JSONObject f, JSONArray eps) throws Exception {
        if(eps==null)eps=new JSONArray().put(f);
        if(eps.length()>300)throw new Exception("Раздели сериал на части до 300 серий");
        JSONArray parts=new JSONArray(), direct=new JSONArray();
        boolean ru=f.optBoolean("ru",false),hasRu=false;
        String first="";
        for(int j=0;j<eps.length();j++){
            JSONObject item=eps.optJSONObject(j);
            if(item==null){result.skipped++;continue;}
            JSONArray links=item.optJSONArray("sources");
            if(links==null)links=new JSONArray().put(item);
            if(links.length()>16)throw new Exception("Не больше 16 вариантов на одно видео");
            List<JSONObject> ordered=new ArrayList<>();
            Set<String> seen=new HashSet<>();
            for(int i=0;i<links.length();i++){
                JSONObject src=links.optJSONObject(i);
                if(src==null){result.skipped++;continue;}
                String url=src.optString("url","").trim();
                url=VkVideo.canonical(url);
                if(!valid(url)||!seen.add(url)){result.skipped++;continue;}
                Streams.Choice provider=Streams.convert(url,"",0);
                if(website(url)&&(provider==null||provider.kind.equals("page"))){result.skipped++;continue;}
                int h=Math.max(0,Math.min(4320,src.optInt("height")));
                boolean rus=AudioChoice.russian(src.optString("lang"))||src.optBoolean("ru");
                hasRu|=rus;
                String label=(provider==null?"Файл":provider.label)+(rus?" · RU":"")+(h>0?" · "+h+"p":"");
                ordered.add(new JSONObject().put("url",url).put("label",label).put("ru",rus).put("studio",Finder.trim(src.optString("studio"),60)).put("ads",src.optBoolean("ads")).put("score",(rus?10000:0)+h));
            }
            if(ordered.isEmpty())continue;
            ordered.sort((a,b)->Integer.compare(b.optInt("score"),a.optInt("score")));
            String url=ordered.get(0).getString("url");
            String label=title(item.optString("name","Серия "+(j+1)),url);
            JSONObject part=new JSONObject().put("name",label);
            JSONArray versions=new JSONArray(),files=new JSONArray();
            for(JSONObject o:ordered){
                String uri=o.getString("url");
                if(Streams.convert(uri,"",0)!=null)versions.put(o);
                else if(Rules.validate(uri))files.put(o);
            }
            if(versions.length()>0){
                if(first.isEmpty())first=versions.getJSONObject(0).getString("url");
                if(files.length()>0)part.put("files",files);
                result.skipped+=ordered.size()-versions.length()-files.length();
                parts.put(part.put("videos",versions).put("season",item.optInt("season",1)).put("ep",item.optInt("ep",j+1)));
            }else{
                if(first.isEmpty())first=url;
                part.put("id",id(url,false)).put("url",url).put("season",Math.max(0,Math.min(999,item.optInt("season"))));
                if(ordered.size()>1)part.put("backup",ordered.get(1).getString("url"));
                part.put("ep",Math.min(9999,Math.max(0,item.optInt("ep")))).put("sources",new JSONArray(ordered));
                direct.put(part);
            }
        }
        if(first.isEmpty())return;
        if(direct.length()>0&&parts.length()>0)throw new Exception("Раздели прямые ссылки и площадки на разные карточки");
        boolean series=f.optBoolean("series",false)||eps.length()>1;
        JSONObject entry=new JSONObject().put("title",title(f.optString("title",""),first)).put("series",series)
            .put("ru",ru||hasRu).put("id",(series?"series-":"")+id(first,parts.length()>0));
        if(!f.optString("genre","").isEmpty())entry.put("genres",new JSONArray().put(f.optString("genre")));
        result.add(parts.length()>0?entry.put("parts",parts):entry.put("episodes",direct));
    }
    private static void json(Batch result,JSONArray data) throws Exception {
        if(data==null) throw new Exception("Нужен массив фильмов или объект с полем items");
        for(int i=0;i<data.length();i++){
            JSONObject f=data.optJSONObject(i);
            if(f==null){result.skipped++;continue;}
            JSONArray eps=f.optJSONArray("episodes");
            boolean ru=f.optBoolean("ru",false);
            String name=f.optString("title","");
            if(eps==null && !f.has("sources")) {
                one(result,name,f.optString("url",f.optString("official","")).trim(),f.has("official")||f.optBoolean("website",false),ru,f.optString("genre",""));
            } else variants(result,f,eps);
        }
    }
    static Batch parse(byte[] bytes) throws Exception {
        if(bytes.length>MAX_BYTES)throw new Exception("Размер списка больше 2 МБ");
        String s=new String(bytes,StandardCharsets.UTF_8).replace("\uFEFF","").trim();
        if(s.indexOf('\ufffd')>=0) s=new String(bytes,java.nio.charset.Charset.forName("windows-1251")).trim();
        Batch result=new Batch();
        if(s.startsWith("[")||s.startsWith("{")) {
            json(result,s.startsWith("[")?new JSONArray(s):new JSONObject(s).optJSONArray("items"));
        } else {
            if(s.contains("#EXT-X-")) throw new Exception("Это поток HLS. Добавь его через «Ссылка на видео»");
            Pattern group=Pattern.compile("group-title=\"([^\"]+)\"",Pattern.CASE_INSENSITIVE);
            String name="",genre="";
            for(String raw:s.split("\\r?\\n")){
                String line=raw.trim();
                if(line.startsWith("#EXTINF:")){
                    int p=line.indexOf(',');
                    name=p<0?"":line.substring(p+1).trim();
                    Matcher m=group.matcher(line);
                    genre=m.find()?m.group(1):"";
                } else if(!line.isEmpty() && !line.startsWith("#")){
                    int tab=line.indexOf('\t');
                    if(tab>0){name=line.substring(0,tab);line=line.substring(tab+1).trim();}
                    one(result,name,line,false,false,genre);
                    name=genre="";
                }
            }
        }
        if(result.rows.length()==0) throw new Exception("Нет подходящих HTTPS-ссылок. Нужен JSON, M3U или TXT");
        return result;
    }
}
