package app.kadr;

import android.content.*;
import org.json.*;
import java.util.*;

/** Each Firebase UID has separate device preferences. Signing out restores the guest library. */
final class Profiles {
    static SharedPreferences state(Context c){return c.getSharedPreferences("kadr-cloud",0);}
    static String suffix(Context c){return state(c).getString("profile","");}
    static SharedPreferences prefs(Context c,String name){return c.getSharedPreferences(name+suffix(c),0);}
    static SharedPreferences web(Context c){return prefs(c,"streams");}
    static JSONObject snapshot(SharedPreferences library,SharedPreferences web)throws Exception{
        JSONObject doc=new JSONObject().put("kadr",5).put("seconds",library.getLong("watchSeconds",0));
        for(String section:new String[]{"library","streams"}){
            boolean player=section.equals("streams");
            JSONObject value=Backup.export(player?web:library,player);
            for(String key:new ArrayList<>(keys(value))){
                String id=key.substring(key.indexOf(':')+1);
                if(id.matches("^(series-)?(media|page)-.*"))value.remove(key);
            }
            doc.put(section,value);
        }
        return doc;
    }
    static Set<String> keys(JSONObject... docs){
        Set<String> all=new TreeSet<>();
        for(JSONObject doc:docs)if(doc!=null){Iterator<String> it=doc.keys();while(it.hasNext())all.add(it.next());}
        return all;
    }
    private static boolean same(Object a,Object b){
        return a instanceof Number&&b instanceof Number?((Number)a).longValue()==((Number)b).longValue():Objects.equals(a,b);
    }
    // Three-way merge. On first connection the existing cloud value wins conflicts.
    // Later local changes win ties. A missing field after a completed stream is a deletion.
    static JSONObject merge(JSONObject base,JSONObject local,JSONObject remote)throws Exception{
        JSONObject result=new JSONObject().put("kadr",5);
        for(String section:new String[]{"library","streams"}){
            JSONObject before=base.optJSONObject(section),here=local.getJSONObject(section),there=remote.optJSONObject(section),out=new JSONObject();
            if(there==null)there=new JSONObject();
            for(String key:keys(before,here,there)){
                Object l=here.opt(key),r=there.opt(key),b=before==null?null:before.opt(key);
                boolean useLocal=before==null?r==null:!same(l,b);
                Object value=useLocal?l:r;
                if(value!=null)out.put(key,value);
            }
            result.put(section,out);
        }
        long prev=base.optLong("seconds",0),now=local.optLong("seconds",0),other=remote.optLong("seconds",0);
        return result.put("seconds",Math.min(4000000000L,base.has("seconds")?Math.max(other,prev)+Math.max(0,now-prev):Math.max(now,other)));
    }
    static void apply(JSONObject previous,JSONObject next,SharedPreferences p,SharedPreferences w)throws Exception {
        SharedPreferences.Editor a=p.edit(),b=w.edit();
        for(String section:new String[]{"library","streams"}){
            boolean player=section.equals("streams");
            SharedPreferences.Editor edit=player?b:a;
            JSONObject old=previous.getJSONObject(section),data=next.getJSONObject(section);
            Backup.read(data,edit,player);
            for(String key:keys(old))if(!data.has(key)&&!Backup.type(key,player).isEmpty())edit.remove(key);
        }
        a.putLong("watchSeconds",next.optLong("seconds",0)).apply();b.apply();
    }
    static String canonical(JSONObject doc)throws Exception{
        JSONObject encoded=new JSONObject().put("kadr",5).put("seconds",doc.optLong("seconds",0));
        for(String section:new String[]{"library","streams"}){
            JSONObject values=doc.getJSONObject(section),sorted=new JSONObject();
            for(String key:keys(values))sorted.put(key,values.get(key));
            encoded.put(section,sorted);
        }
        return encoded.toString();
    }
}
