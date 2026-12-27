package app.kadr;
import android.content.*;
import java.io.*;
import java.util.*;
import java.net.URLEncoder;
import org.json.*;

final class Ids {
    // The full lookup includes the optional IMDb index. Keep at most four buckets.
    private static final Map<Integer,Map<String,String>> cache=new LinkedHashMap<Integer,Map<String,String>>(8,.75f,true){
        protected boolean removeEldestEntry(Map.Entry<Integer,Map<String,String>> e){return size()>4;}
    };
    static synchronized String lookup(Context a,String id){
        int bucket=id.hashCode()&127;
        Map<String,String> m=cache.get(bucket);
        if(m==null){
            m=new HashMap<>();
            try(BufferedReader br=new BufferedReader(new InputStreamReader(a.getAssets().open("ids7/"+bucket+".tsv"),"UTF-8"))){
                String s;while((s=br.readLine())!=null){
                    int k=s.indexOf('\t');
                    if(k>0)m.put(s.substring(0,k),s.substring(k+1));
                }
                cache.put(bucket,m);
            }catch(Exception ignored){}
        }
        return m.get(id);
    }
    static String[] get(Context a,String id){
        String v=lookup(a,id);
        String[] parts=v==null?new String[]{"",""}:v.split("\\t",-1);
        String kp=id.startsWith("kp-")?id.substring(3):parts[0];
        SharedPreferences p=Profiles.prefs(a,"kadr-library");
        kp=p.getString("kp:"+id,kp);
        String tt=p.getString("tt:"+id,id.startsWith("imdb-")?id.substring(5):parts.length>1?parts[1]:"");
        return new String[]{Rules.ID.matcher(kp).matches()?kp:"",Rules.IMDB.matcher(tt).matches()?tt:""};
    }
    // Query only by typed IDs. Never search the web with a raw user-provided title.
    static String[] discover(String id,String tt) throws Exception {
        if(!id.matches("tv-[1-9][0-9]{0,8}")&&!Rules.IMDB.matcher(tt).matches()) return new String[]{"",tt};
        String tv=id.substring(3);
        if(tt.isEmpty())try{
            JSONObject ext=new JSONObject(Finder.fetch("https://api.tvmaze.com/shows/"+tv,250000)).optJSONObject("externals");
            String imdb=ext==null?"":ext.optString("imdb","");
            if(Rules.IMDB.matcher(imdb).matches())tt=imdb;
        }catch(Exception ignored){}
        String cond=tt.isEmpty()?"?x wdt:P8600 \""+tv+"\" .":"?x wdt:P345 \""+tt+"\" .";
        String q="SELECT DISTINCT ?k WHERE { "+cond+" ?x wdt:P2603 ?k . } LIMIT 2";
        String addr="https://query.wikidata.org/sparql?format=json&query="+URLEncoder.encode(q,"UTF-8");
        JSONArray r=new JSONObject(Finder.fetch(addr,65536)).getJSONObject("results").getJSONArray("bindings");
        String v=r.length()==1?r.getJSONObject(0).getJSONObject("k").getString("value"):"";
        return new String[]{Rules.ID.matcher(v).matches()?v:"",tt};
    }
}
