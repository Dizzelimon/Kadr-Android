package app.kadr;
import android.app.*;
import android.app.job.*;
import android.content.*;
import android.os.Build;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;
import org.json.*;

/** TVmaze show index and episode schedule. Only opted-in reminders run in the background. */
public final class Updates extends JobService {
    private static final String API="https://api.tvmaze.com/";
    private static final int JOB=5008;
    private volatile Thread running;
    static void schedule(Context c){
        SharedPreferences p=Profiles.prefs(c,"kadr-library");
        JobScheduler scheduler=c.getSystemService(JobScheduler.class);
        if(!p.getBoolean("notify",false)&&!p.getBoolean("refresh",false)&&!p.getBoolean("prefetch",false)&&!p.getBoolean("vk-refresh",false)&&!Profiles.state(c).getBoolean("packs",false)){scheduler.cancel(JOB);return;}
        if(scheduler.getPendingJob(JOB)!=null)return;
        scheduler.schedule(new JobInfo.Builder(JOB,new ComponentName(c,Updates.class))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED).setPeriodic(12*60*60*1000L).build());
    }
    @Override public boolean onStartJob(JobParameters params){
        running=new Thread(()->{
            try{
                Cloud cloud=new Cloud(this);
                if(cloud.configured()&&cloud.state.getBoolean("packs",false))try{CatalogPack.check(this,cloud.api());}catch(Exception ignored){}
                Library lib=new Library(this);
                if(lib.prefs.getBoolean("refresh",false))try{refresh(lib);}catch(Exception ignored){}
                if(lib.prefs.getBoolean("notify",false))calendar(this,lib,true);
                if(lib.prefs.getBoolean("vk-refresh",false)&&!Thread.currentThread().isInterrupted())vk(lib);
                if(lib.prefs.getBoolean("prefetch",false)&&lib.network()&&getSystemService(android.os.BatteryManager.class).isCharging())prefetch(lib);
            }finally{if(Thread.currentThread()==running){running=null;jobFinished(params,false);}}
        },"Kadr-updates");
        running.start();return true;
    }
    @Override public boolean onStopJob(JobParameters params){
        Thread t=running;running=null;if(t!=null)t.interrupt();return true;
    }
    static String vk(Library lib){
        int ok=0;int loaded=0;
        for(int i=0;i<VkVideo.SEEDS.length&&!Thread.currentThread().isInterrupted();i++){
            if(lib.prefs.getBoolean("vk-manual:"+i,false))continue;
            try{
                JSONObject card=VkVideo.load(i);if(lib.prefs.getBoolean("vk-manual:"+i,false))continue;lib.prefs.edit().putString("vk-card:"+i,card.toString()).apply();ok++;
            }catch(Exception ignored){}
        }
        if(!Thread.currentThread().isInterrupted())try{
            JSONArray rows=VkVideo.group();loaded=rows.length();
            if(loaded>0){
                JSONArray old=new JSONArray(lib.prefs.getString("vk-group","[]"));
                Set<String> seen=new HashSet<>();
                for(int i=0;i<rows.length();i++)seen.add(rows.getJSONObject(i).getString("id"));
                for(int i=0;i<old.length()&&rows.length()<300;i++)
                    if(seen.add(old.getJSONObject(i).getString("id")))rows.put(old.get(i));
                lib.prefs.edit().putString("vk-group",rows.toString()).apply();
            }
        }catch(Exception ignored){}
        return "Названий обновлено · "+ok+(loaded>0?"   Из группы · "+loaded:"   Группа не вернула открытые видео");
    }
    private static void prefetch(Library lib){
        int n=0;
        for(Library.Film f:lib.mine()){
            if(Thread.currentThread().isInterrupted()||n>=4)return;
            if(f.personal||f.series||lib.status(f)!=1||!f.episodes.isEmpty()||Streams.embedded(f))continue;
            String key=f.id+".0.0.0";if(lib.previous(key)!=null||System.currentTimeMillis()-lib.prefs.getLong("prefetch:"+key,0)<172800000L)continue;
            n++;lib.prefs.edit().putLong("prefetch:"+key,System.currentTimeMillis()).apply();
            try{
                Finder.Result r=Finder.search(f.title,f.year,f.minutes,0,0,true,lib.mask(),null);
                for(Finder.Hit hit:r.items)if(hit.confidence>=90&&lib.accept(hit,true)){
                    lib.prefs.edit().putString("match:"+key,hit.link).putLong("matchtime:"+key,System.currentTimeMillis()).apply();break;
                }
            }catch(InterruptedException stop){Thread.currentThread().interrupt();return;}catch(Exception ignored){}
        }
    }
    static synchronized int refresh(Library lib)throws Exception{
        int page=lib.prefs.getInt("tv-page",386),max=lib.prefs.getInt("tv-max",96530);
        JSONArray old=new JSONArray(lib.prefs.getString("extra-tv","[]"));
        int was=old.length();
        if(was>=3000)throw new Exception("Загружено 3000 новых карточек");
        for(int i=0;i<3;i++){
            JSONArray data;
            try{data=new JSONArray(Finder.fetch(API+"shows?page="+page,2400000));}
            catch(Exception err){if(i>0||err.getMessage()!=null&&err.getMessage().contains("404"))break;throw err;}
            if(data.length()==0)break;
            int latest=max;
            for(int j=0;j<data.length();j++){
                JSONObject row=data.getJSONObject(j);
                int num=row.getInt("id");if(num<=max)continue;
                latest=Math.max(latest,num);
                String name=row.optString("name",""),date=row.optString("premiered",""),source=row.optString("url","");
                JSONObject images=row.optJSONObject("image");
                if(images==null||!images.optString("medium").startsWith("https://static.tvmaze.com/")||name.isEmpty()||
                    !source.startsWith("https://www.tvmaze.com/shows/"+num+"/")||!date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")||
                    row.optString("genres").contains("Adult")||row.optString("type").matches("News|Talk Show|Panel Show|Award Show"))continue;
                JSONObject rating=row.optJSONObject("rating");
                String overview=row.isNull("summary")?"":row.optString("summary").replaceAll("<[^>]+>"," ");
                old.put(new JSONObject().put("id","tv-"+num).put("title",name).put("image",images.optString("medium"))
                    .put("year",Integer.parseInt(date.substring(0,4))).put("series",true).put("minutes",row.optInt("averageRuntime"))
                    .put("rating",rating==null?0:rating.optDouble("average",0)).put("license","CC BY-SA")
                    .put("description",Finder.trim(overview,400)).put("source",source).put("genres",new JSONArray().put("Новинки")));
                if(old.length()>=3000)break;
            }
            max=latest;
            if(old.length()>=3000||max<page*250+249&&data.length()<190)break;
            page++;
            Thread.sleep(600);
        }
        lib.prefs.edit().putString("extra-tv",old.toString()).putInt("tv-page",page).putInt("tv-max",max).apply();
        return old.length()-was;
    }
    static class Air{
        Library.Film film;String date;int season,number;
        Air(Library.Film f,JSONObject row){
            film=f;date=row.optString("date");season=row.optInt("season");number=row.optInt("number");
        }
        String label(){return "Сезон "+season+"  ·  Серия "+number;}
    }
    static boolean tracked(Library l,Library.Film f){
        int n=l.status(f);
        return f.series&&f.id.matches("tv-[0-9]+")&&n!=5&&(n!=0||l.saved(f)||!l.shelf(f).isEmpty());
    }
    static List<Air> calendar(Context c,Library l,boolean remind){
        SharedPreferences p=Profiles.prefs(c,"airs");
        LocalDate now=LocalDate.now();List<Air> rows=new ArrayList<>();
        int budget=remind?24:12;
        for(Library.Film f:l.mine()){
            if(Thread.currentThread().isInterrupted())return rows;
            if(!tracked(l,f))continue;
            try{
                String key=f.id;long last=p.getLong("stamp:"+key,0);
                if(System.currentTimeMillis()-last>6*3600000L&&budget-->0)try{
                    Thread.sleep(550);
                    JSONArray all=new JSONArray(Finder.fetch(API+"shows/"+key.substring(3)+"/episodes",4500000));
                    JSONArray subset=new JSONArray();
                    for(int i=0;i<all.length();i++){
                        JSONObject ep=all.getJSONObject(i);String date=ep.optString("airdate","");
                        if(ep.optInt("number")<1||ep.optInt("season")<1||date.compareTo(now.minusDays(8).toString())<0)continue;
                        long time=0;
                        try{
                            time=OffsetDateTime.parse(ep.optString("airstamp")).toInstant().toEpochMilli();
                            date=java.time.Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate().toString();
                        }catch(Exception ignored){}
                        subset.put(new JSONObject().put("date",date).put("season",ep.optInt("season")).put("number",ep.optInt("number")).put("ms",time));
                    }
                    p.edit().putString(key,subset.toString()).putLong("stamp:"+key,System.currentTimeMillis()).apply();
                }catch(InterruptedException e){Thread.currentThread().interrupt();return rows;}catch(Exception ignored){}
                JSONArray data=new JSONArray(p.getString(key,"[]"));
                for(int i=0;i<data.length();i++){
                    JSONObject item=data.getJSONObject(i);
                    Air air=new Air(f,item);long millis=item.optLong("ms");
                    if(air.date.compareTo(now.minusDays(7).toString())<0)continue;
                    rows.add(air);
                    String marker=key+"."+air.season+"."+air.number;
                    if(remind&&millis>0&&millis<=System.currentTimeMillis()&&System.currentTimeMillis()-millis<36*3600000L&&!p.getBoolean(marker,false)){
                        if(notifyEpisode(c,air))p.edit().putBoolean(marker,true).apply();
                    }
                }
            }catch(Exception ignored){}
        }
        rows.sort(Comparator.comparing(a->a.date));return rows;
    }
    static boolean notifyEpisode(Context c,Air a){
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0||!nm.areNotificationsEnabled())return false;
        nm.createNotificationChannel(new NotificationChannel("episodes","Новые серии",NotificationManager.IMPORTANCE_DEFAULT));
        int code=(a.film.id+a.label()).hashCode();
        Intent open=new Intent(c,MainActivity.class).putExtra("show",a.film.id);
        PendingIntent intent=PendingIntent.getActivity(c,code,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        nm.notify(code,new Notification.Builder(c,"episodes").setContentTitle(a.film.title).setContentText(a.label()+" · по расписанию TVmaze")
            .setContentIntent(intent).setAutoCancel(true).setSmallIcon(android.R.drawable.ic_media_play).build());
        return true;
    }
}
