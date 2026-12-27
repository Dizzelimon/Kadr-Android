package app.kadr;
import android.content.SharedPreferences;
import java.util.*;
import org.json.*;

/** Only typed shelf and playback data. No file handles, catalog URLs or access grants. */
final class Backup {
    static final String[] NORMAL={"s","r","stars","list","shelf","changed","m","stream","p","d","w","done","recent","at72"};
    static final String[] WEB={"time","length","last","season","episode"};
    static String type(String key,boolean web){
        int cut=key.indexOf(':');
        if(cut<1||key.length()>220||!key.substring(cut+1).matches("[a-zA-Z0-9_:.\\-]+"))return "";
        String prefix=key.substring(0,cut);
        return Arrays.asList(web?WEB:NORMAL).contains(prefix)?prefix:"";
    }
    static JSONObject export(SharedPreferences p,boolean web)throws Exception{
        JSONObject rows=new JSONObject();
        for(Map.Entry<String,?> e:p.getAll().entrySet())if(!type(e.getKey(),web).isEmpty())rows.put(e.getKey(),e.getValue());
        return rows;
    }
    static String write(Library l,SharedPreferences web)throws Exception{
        return new JSONObject().put("kadr",5).put("library",export(l.prefs,false)).put("streams",export(web,true)).put("seconds",l.watchTime()).toString(2);
    }
    static void restore(String raw,Library l,SharedPreferences web)throws Exception{
        JSONObject doc=new JSONObject(raw);
        if(doc.getInt("kadr")!=5)throw new Exception();
        JSONObject a=doc.getJSONObject("library"),b=doc.getJSONObject("streams");
        if(a.length()+b.length()>50000)throw new Exception();
        SharedPreferences.Editor edit=l.prefs.edit(),second=web.edit();
        read(a,edit,false);read(b,second,true);
        edit.putLong("watchSeconds",Math.max(l.watchTime(),Math.min(4000000000L,doc.optLong("seconds"))));
        edit.apply();second.apply();
    }
    static void read(JSONObject obj,SharedPreferences.Editor e,boolean web)throws Exception{
        Iterator<String> iter=obj.keys();
        while(iter.hasNext()){
            String k=iter.next(),t=type(k,web);
            switch(t){
                case "s":case "stream":case "w":case "done":e.putBoolean(k,obj.getBoolean(k));break;
                case "shelf":case "recent":
                    String v=obj.getString(k);if(v.length()>160)throw new Exception();
                    e.putString(k,v);break;
                case "m":case "changed":e.putLong(k,Math.max(0,Math.min(System.currentTimeMillis(),obj.getLong(k))));break;
                case "":throw new Exception();
                default:
                    long n=obj.getLong(k);
                    int cap=t.equals("at72")?9999999:t.equals("stars")?10:t.equals("list")?6:t.equals("r")?1:t.equals("d")||t.equals("p")?604800000:(t.equals("time")||t.equals("length"))?86400:10000;
                    if(n<(t.equals("r")?-1:0)||n>cap)throw new Exception();
                    e.putInt(k,(int)n);
            }
        }
    }
}
