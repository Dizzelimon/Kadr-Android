package app.kadr;

import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** One batch per play request. No executable code and no persistent media URLs. */
final class ProviderHub {
    static final String KEY="providers80";
    static final int LIMIT=4;
    private static final ExecutorService pool=Executors.newFixedThreadPool(4,r->{Thread t=new Thread(r,"kadr-providers");t.setDaemon(true);return t;});
    interface Read { String read(String address)throws Exception; }
    static List<String> addresses(String raw){
        Set<String> all=new LinkedHashSet<>();
        for(String row:raw.split("\\n")){
            String url=row.trim();
            if(url.isEmpty())continue;
            String example=url.replace("{kp}","123").replace("{imdb}","tt1234567").replace("{season}","1").replace("{ep}","1").replace("{type}","film");
            if(url.length()>1400||!example.startsWith("https://")||!Offline.publicAddress(example)||
                !url.substring(0,url.indexOf('/',8)<0?url.length():url.indexOf('/',8)).equals(
                example.substring(0,example.indexOf('/',8)<0?example.length():example.indexOf('/',8))))
                throw new IllegalArgumentException();
            all.add(url);
            if(all.size()>LIMIT)throw new IllegalArgumentException();
        }
        return new ArrayList<>(all);
    }
    static final class Entry {
        final String url,label,studio,quality;final boolean ru,ads;
        final Segments markers;
        Entry(String u,String name,boolean russian,boolean sponsored){this(u,name,russian,sponsored,null);}
        Entry(String u,String name,boolean russian,boolean sponsored,Segments cuts){
            this(u,name,russian,sponsored,cuts,"","");
        }
        Entry(String u,String name,boolean russian,boolean sponsored,Segments cuts,String studio,String quality){
            this.studio=studio;this.quality=quality;markers=cuts;
            url=u;label=name;ru=russian;ads=sponsored;
        }
    }
    static List<Entry> read(String template,String kp,PlayPlan plan,Read client)throws Exception{
        return read(template,kp,"",plan,client);
    }
    static List<Entry> read(String template,String kp,String imdb,PlayPlan plan,Read client)throws Exception{
        List<Entry> found=new ArrayList<>();
        if(template.contains("{imdb}")&&!Rules.IMDB.matcher(imdb).matches())return found;
        if(template.contains("{kp}")&&!Rules.ID.matcher(kp).matches())return found;
        String link=template.replace("{kp}",kp).replace("{imdb}",imdb).replace("{type}",plan.film.series?"series":"film")
                .replace("{season}",String.valueOf(plan.season)).replace("{ep}",String.valueOf(plan.number));
        if(!Offline.publicAddress(link))return found;
        String host=java.net.URI.create(link).getHost();
        JSONArray a=SourceCatalog.parse(client.read(link));
        Set<String> seen=new HashSet<>();
        for(int i=0;i<Math.min(5000,a.length())&&found.size()<12;i++){
            JSONObject row=a.optJSONObject(i);if(row==null)continue;
            if(!row.has("id")&&!row.has("kp")&&!row.has("imdb"))continue;
            if(row.has("imdb")&&(imdb.isEmpty()||!imdb.equals(row.optString("imdb"))))continue;
            if(row.optInt("year")>0&&plan.film.year>0&&row.optInt("year")!=plan.film.year&&!plan.film.series)continue;
            if(row.has("id")&&!plan.film.id.equals(row.optString("id")))continue;
            if(row.has("kp")&&(kp.isEmpty()||!kp.equals(row.optString("kp"))))continue;
            if(row.has("type")&&!(plan.film.series?"series":"film").equals(row.optString("type")))continue;
            if(!row.optString("season","0").equals(String.valueOf(plan.season))||
               !row.optString("ep","0").equals(String.valueOf(plan.number)))continue;
            String u=row.optString("url"),studio=Finder.trim(row.optString("studio",row.optString("label")),50);
            if(!Rules.validate(u)||!SourceCatalog.goodFor(row,plan))continue;
            if(!seen.add(u))continue;
            found.add(new Entry(u,studio.isEmpty()?host:studio+" · "+host,
                    row.optBoolean("ru")||AudioChoice.russian(row.optString("lang")),row.optBoolean("ads"),Segments.read(row.optJSONObject("markers"),"end"),
                    Finder.trim(row.optString("studio",""),50),SourceCatalog.quality(row)));
        }
        return found;
    }
    static void merge(PlayPlan p,List<Entry> entries){merge(p,entries,false);}
    static void merge(PlayPlan p,List<Entry> entries,boolean custom){
        for(Entry item:entries){
            if(p.seen.contains(PlayPlan.identity(item.url)))continue;
            if(custom)p.meta(item.url,item.studio,item.quality,true);
            p.add(item.url,item.label,1600,item.ru,item.ads);
            if(item.markers!=null&&p.film.series&&p.seen.contains(item.url))
                p.markers.put(item.url,item.markers);
            Streams.Choice c=Streams.convert(item.url,item.label,1600);
            if(c!=null)p.offer(c,0);
        }
        p.sort();
    }
    // Called off the UI thread, only immutable fields of the plan may be read here.
    static List<Entry> collect(String raw,String kp,PlayPlan p,Read reader){
        return collect(raw,new String[]{kp,""},p,reader);
    }
    static List<Entry> collect(String raw,String[] ids,PlayPlan p,Read reader){
        return collect(raw,ids,p,reader,null);
    }
    // Deliver individual providers as soon as they answer. Keep slow backups in the same budget.
    static List<Entry> collect(String raw,String[] ids,PlayPlan p,Read reader,java.util.function.Consumer<List<Entry>> publish){
        List<Entry> result=new ArrayList<>();
        CompletionService<List<Entry>> service=new ExecutorCompletionService<>(pool);
        List<Future<List<Entry>>> jobs=new ArrayList<>();
        try{
            for(String url:addresses(raw))jobs.add(service.submit(()->read(url,ids[0],ids[1],p,reader)));
            long end=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(4300);
            for(int i=0;i<jobs.size();i++){
                Future<List<Entry>> f=service.poll(Math.max(0,end-System.nanoTime()),TimeUnit.NANOSECONDS);
                if(f==null)break;
                try{
                    List<Entry> batch=f.get();result.addAll(batch);
                    if(publish!=null&&!batch.isEmpty())publish.accept(batch);
                }catch(ExecutionException unavailable){}
                if(publish==null&&!result.isEmpty())end=Math.min(end,System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(350));
            }
        }catch(InterruptedException e){Thread.currentThread().interrupt();}
        catch(IllegalArgumentException invalid){}
        finally{for(Future<?> job:jobs)job.cancel(true);}
        return result;
    }
    static Set<String> missing(List<String> urls,StreamProbe.Fetch fetch){
        Set<String> failed=new HashSet<>();
        CompletionService<String> service=new ExecutorCompletionService<>(pool);
        List<Future<String>> jobs=new ArrayList<>();
        try{
            for(String u:urls){
                if(jobs.size()>=4)break;
                if(u.startsWith("https://")&&Streams.convert(u,"",0)==null&&Rules.validate(u))
                    jobs.add(service.submit(()->StreamProbe.check(u,fetch)==StreamProbe.Status.MISSING?u:""));
            }
            long end=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(1100);
            for(int i=0;i<jobs.size();i++){
                Future<String> f=service.poll(Math.max(0,end-System.nanoTime()),TimeUnit.NANOSECONDS);
                if(f==null)break;
                try{String u=f.get();if(!u.isEmpty())failed.add(u);}catch(ExecutionException unavailable){}
            }
        }catch(InterruptedException e){Thread.currentThread().interrupt();}
        finally{for(Future<?> job:jobs)job.cancel(true);}
        return failed;
    }
}
