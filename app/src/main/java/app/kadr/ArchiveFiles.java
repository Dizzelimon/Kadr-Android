package app.kadr;
import java.util.*;
import org.json.*;

/** Files explicitly offered by the Internet Archive metadata endpoint. */
final class ArchiveFiles {
    static final class Item{
        final String url,name;
        final long size;
        Item(String u,String n,long bytes){url=u;name=n;size=bytes;}
    }
    static List<Item> list(String id,String raw)throws Exception{
        List<Item> files=new ArrayList<>();
        if(!id.matches("[A-Za-z0-9_.-]{2,140}")||id.contains(".."))return files;
        JSONObject obj=new JSONObject(raw);
        JSONObject meta=obj.optJSONObject("metadata");
        if(meta==null||!id.equals(meta.optString("identifier"))||obj.optBoolean("is_dark")||obj.optBoolean("is_restricted")||
            meta.optBoolean("access-restricted-item")||obj.has("darked")&&obj.optBoolean("darked"))return files;
        JSONArray rows=obj.getJSONArray("files");
        for(int i=0;i<rows.length()&&files.size()<80;i++){
            JSONObject row=rows.optJSONObject(i);if(row==null||row.optBoolean("private")||row.optBoolean("restricted"))continue;
            String name=row.optString("name","");long bytes=row.optLong("size",0);
            if(!name.toLowerCase(Locale.ROOT).matches("[^/\\\\]{1,280}[.](mp4|m4v|webm|mkv|ogv|mov)")||name.contains("..")||bytes<1000000||
                Trust.unwanted(name.replace('_',' ')))continue;
            files.add(new Item("https://archive.org/download/"+id+"/"+Finder.encode(name),name,bytes));
        }
        files.sort(Comparator.comparingLong(i->i.size));return files;
    }
}
