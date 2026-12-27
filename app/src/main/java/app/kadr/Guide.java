package app.kadr;

import java.util.*;
import java.io.*;
import android.content.Context;
import org.json.*;

final class Guide {
    static void put(Map<Integer,TreeSet<Integer>> m,int s,int e){
        if(s>0&&e>0&&s<=999&&e<=9999)m.computeIfAbsent(s,key->new TreeSet<>()).add(e);
    }
    static void append(Map<Integer,TreeSet<Integer>> seasons,JSONArray arr){
        if(arr==null)return;
        for(int j=0;j<arr.length();j++){
            JSONArray p=arr.optJSONArray(j);if(p!=null)put(seasons,p.optInt(0),p.optInt(1));
        }
    }
    private static volatile JSONObject offline;
    private static synchronized JSONObject bundled(Context c){
        if(offline==null)try(InputStream in=c.getAssets().open("guide7.json")){
            offline=new JSONObject(new String(Library.readLimited(in,250000),"UTF-8"));
        }catch(Exception ignored){offline=new JSONObject();}
        return offline;
    }
    static int count(Context c,Library.Film f){
        String saved=Profiles.prefs(c,"kadr-library").getString("guide7:"+f.id,"");
        if(saved.isEmpty()&&!bundled(c).has(f.id)&&!Libria.mapped(f.id)&&!Anime.mapped(f.id))return f.parts.size();
        int n=0;for(TreeSet<Integer> v:local(c,f,saved).values())n+=v.size();
        return n;
    }
    static TreeMap<Integer,TreeSet<Integer>> local(Context c,Library.Film f,String saved){
        TreeMap<Integer,TreeSet<Integer>> seasons=new TreeMap<>();
        for(JSONObject p:f.parts)put(seasons,p.optInt("season"),p.optInt("ep"));
        Libria.guide(f.id,seasons);
        Anime.guide(f.id,seasons);
        append(seasons,bundled(c).optJSONArray(f.id));
        if(!saved.isEmpty())try{append(seasons,new JSONArray(saved));}catch(Exception ignored){}
        for(String k:Profiles.prefs(c,"kadr-library").getAll().keySet()){
            if(k.startsWith("manual7:"+f.id+":")||k.startsWith("feed7:"+f.id+":")){
                String[] fields=k.split(":");
                if(fields.length==4)try{put(seasons,Integer.parseInt(fields[2]),Integer.parseInt(fields[3]));}catch(NumberFormatException ignored){}
            }
        }
        return seasons;
    }
    static int next(SortedMap<Integer,TreeSet<Integer>> m,int s,int e){
        if(!m.containsKey(s))return 0;
        Integer ep=m.get(s).higher(e);
        if(ep!=null)return s*10000+ep;
        for(int next:m.tailMap(s).keySet())if(next>s)return next*10000+m.get(next).first();
        return 0;
    }
}
