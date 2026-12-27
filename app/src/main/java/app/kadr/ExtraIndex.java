package app.kadr;
import java.util.*;
import java.io.*;
import java.util.zip.*;
import android.content.*;
import org.json.*;

/** Lazy personal IMDb index. Only load the requested title prefix, never all records. */
final class ExtraIndex {
    static final String[] FROM={"Action","Adventure","Comedy","Drama","Horror","Animation","Biography","Romance","Thriller","Mystery","Crime","Sci-Fi","Fantasy","Documentary","Family","Music","War","History","Sport","Musical","Western"};
    static final String[] TO={"Боевик","Приключения","Комедия","Драма","Ужасы","Мультфильм","Биография","Мелодрама","Триллер","Детектив","Криминал","Фантастика","Фэнтези","Документальный","Семейный","Музыка","Военный","История","Спорт","Мюзикл","Вестерн"};
    static final Map<String,String> recent=Collections.synchronizedMap(new LinkedHashMap<String,String>(256,.75f,true){
        protected boolean removeEldestEntry(Map.Entry<String,String> e){return size()>800;}
    });
    static volatile Map<String,String> aliases=Collections.emptyMap();
    static String alias(String id){String val=aliases.get(id);return val==null?"":val;}
    static Map<Integer,String> localizations(Context context){
        HashMap<String,String> names=new HashMap<>();
        try(BufferedReader b=new BufferedReader(new InputStreamReader(context.getAssets().open("extra/aliases.tsv"),"UTF-8"))){
            String line;
            while((line=b.readLine())!=null){
                int k=line.indexOf('\t');
                if(k>0)names.put(line.substring(0,k)," "+Library.normalize(line.substring(k+1)));
            }
        }catch(Exception ignored){}
        aliases=names;
        HashMap<Integer,String> ru=new HashMap<>();
        try(DataInputStream input=new DataInputStream(new BufferedInputStream(context.getAssets().open("extra/series.ru")))){
            int count=input.readInt();
            for(int i=0;i<count;i++)ru.put(input.readInt(),input.readUTF());
        }catch(Exception ignored){}
        return ru;
    }
    static void localize(JSONArray rows,Map<Integer,String> ru)throws Exception{
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);String id=row.optString("id");
            if(!id.matches("tv-[0-9]{1,8}"))continue;
            String name=ru.get(Integer.parseInt(id.substring(3)));
            if(aliases.containsKey(id))row.put("aliases",row.optString("aliases")+alias(id));
            if(id.equals("tv-6516"))row.put("official","https://www.kinopoisk.ru/series/838050/");
            if(name!=null){String old=row.optString("title");
                if(row.optString("original").isEmpty())row.put("original",old);
                row.put("title",name).put("aliases",row.optString("aliases")+" "+old);
            }
        }
    }
    static int shard(String norm)throws Exception{
        CRC32 crc=new CRC32();crc.update(norm.substring(0,2).getBytes("UTF-8"));return (int)(crc.getValue()%1024);
    }
    static Library.Film parse(String row)throws Exception{
        String[] v=row.split("\t",-1);
        JSONArray g=new JSONArray();
        for(String genre:v[7].split(","))for(int k=0;k<FROM.length;k++)if(FROM[k].equals(genre))g.put(TO[k]);
        double r=Double.parseDouble(v[5]);
        return new Library.Film(new JSONObject().put("id","imdb-"+v[0]).put("title",v[1]).put("original",v[2])
            .put("year",Integer.parseInt(v[3])).put("minutes",Integer.parseInt(v[4])).put("rating",r).put("classic",r>=8)
            .put("genres",g).put("series","1".equals(v[6])).put("source","https://www.imdb.com/title/"+v[0]+"/").put("producer","IMDb"),false);
    }
    static void restore(List<Library.Film> dest,SharedPreferences p){
        for(Map.Entry<String,?> entry:p.getAll().entrySet())if(entry.getKey().startsWith("extra:imdb-"))
            try{dest.add(parse((String)entry.getValue()));}catch(Exception ignored){}
    }
    static void remember(Library lib,Library.Film f){
        if(!f.id.startsWith("imdb-")||lib.find(f.id)!=null)return;
        String row=recent.get(f.id);
        if(row==null)row=""+f.id.substring(5)+"\t"+f.title+"\t"+f.original+"\t"+f.year+"\t"+f.minutes+"\t"+f.publicRating+"\t"+(f.series?1:0)+"\t";
        lib.prefs.edit().putString("extra:"+f.id,row).apply();lib.films.add(f);
    }
    static String identity(String title,int year,boolean series){return title+"|"+year+"|"+series;}
    static void extend(Context context,String query,List<List<Library.Film>> ranks,int type,String genre,boolean classic){
        String raw=Library.normalize(query),key=raw.replaceFirst(" (?:19|20)\\d\\d$","");
        if(key.length()<2)return;
        Set<String> seen=new HashSet<>();
        for(List<Library.Film> list:ranks)for(Library.Film f:list){
            seen.add(identity(f.normalizedTitle,f.year,f.series));
            if(!f.normalizedOriginal.isEmpty())seen.add(identity(f.normalizedOriginal,f.year,f.series));
        }
        try(BufferedReader in=new BufferedReader(new InputStreamReader(new GZIPInputStream(context.getAssets().open("extra/"+shard(key)+".gz"),32768),"UTF-8"),32768)){
            String row;int n=0;
            while((row=in.readLine())!=null){
                if(Thread.currentThread().isInterrupted())return;
                String[] v=row.split("\t",-1);
                if(!raw.equals(key)&&!raw.endsWith(" "+v[3]))continue;
                boolean series=v[6].equals("1");
                if(type==1&&series||type==2&&!series)continue;
                String a=v[8],b=v[9];
                if(!a.startsWith(key)&&!b.startsWith(key))continue;
                boolean exact=key.equals(a)||key.equals(b);
                if(n>=90&&!exact)continue;
                Library.Film f=parse(row);
                if(classic&&!f.classic||!genre.isEmpty()&&!f.genres.contains(genre))continue;
                String id=identity(a,f.year,series),alt=identity(b,f.year,series);
                if(seen.contains(id)||!b.isEmpty()&&seen.contains(alt))continue;
                seen.add(id);if(!b.isEmpty())seen.add(alt);
                recent.put(f.id,row);ranks.get(exact?0:1).add(f);
                if(++n>=160)break;
            }
        }catch(Exception ignored){} // no shard for some prefixes
    }
}
