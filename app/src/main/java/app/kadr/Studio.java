package app.kadr;

import java.util.*;
import java.util.regex.*;
import java.util.concurrent.*;
import java.net.*;
import java.io.*;
import org.json.*;

/** Refresh only explicitly published player tabs. Never load scripts from the studio page. */
final class Studio {
    // Duplicate catalogue cards are not publishers. Their URLs still need normal validation.
    private static volatile Map<String,List<Library.Film>> index;
    private static Map<String,List<Library.Film>> studios(Library lib){
        Map<String,List<Library.Film>> result=index;
        if(result==null){
            result=new HashMap<>();
            for(Library.Film f:lib.films)if(!f.series&&!f.personal&&(f.id.startsWith("studio-")||official(f))&&
                    f.year>0&&f.parts.size()==1)
                result.computeIfAbsent((official(f)?"mf ":"")+f.year+" "+f.normalizedTitle,k->new ArrayList<>()).add(f);
            index=result;
        }
        return result;
    }
    private static boolean official(Library.Film f){
        return f.id.startsWith("mf-")&&f.source.matches("https://www[.]mosfilm[.]ru/cinema/films/[a-zA-Z0-9_-]+/?");
    }
    static Library.Film mosfilm(Library lib,Library.Film f){
        if(!(f.id.startsWith("kp-")||f.id.startsWith("studio-"))||f.personal||f.series||f.year<1895||f.minutes<=0||f.normalizedTitle.isEmpty())return null;
        List<Library.Film> candidates=studios(lib).get("mf "+f.year+" "+f.normalizedTitle);
        if(candidates==null||candidates.size()!=1)return null;
        Library.Film hit=candidates.get(0);
        return hit.minutes>0&&Math.abs(hit.minutes-f.minutes)<=Math.max(3,f.minutes/14)?hit:null;
    }
    static Library.Film alternative(Library lib,Library.Film f){
        if(!f.id.startsWith("kp-")||f.personal||f.series||f.year<1895||f.minutes<=0||f.normalizedTitle.isEmpty())return null;
        List<Library.Film> matches=studios(lib).get(f.year+" "+f.normalizedTitle);
        if(matches==null||matches.size()!=1)return null;
        Library.Film other=matches.get(0);
        return other.minutes>0&&Math.abs(f.minutes-other.minutes)<=Math.max(5,f.minutes/10)?other:null;
    }

    static boolean parts(JSONObject f){
        JSONArray a=f.optJSONArray("parts");
        if(!f.optString("id").startsWith("mf-")||a==null||a.length()<2)return false;
        for(int i=0;i<a.length();i++){
            JSONObject row=a.optJSONObject(i);
            if(row==null||PlayPlan.partCode(row)!=10001+i)return false;
        }
        return true;
    }
    static boolean eligible(PlayPlan p){
        return official(p.film)
            &&(!p.film.series||p.season==1);
    }
    private static final Pattern WINDOW=Pattern.compile(" id=\"modal-([^\"]{1,90})\"");
    private static final Pattern NAME=Pattern.compile("class=\"modal-video-player__title[^\"]*\">([^<]{1,250})<");
    private static final Pattern GROUP=Pattern.compile("<div class=\"modal-video-player__tabs\"([^>]{0,300})>");
    private static final Pattern TAB=Pattern.compile("<div [^>]{0,250}data-tab-src=\"([^\"]{1,500})\"[^>]{0,250}>");
    private static final Pattern VK=Pattern.compile("https://vk[.]com/video_ext[.]php[?]oid=(-?[0-9]+)&id=([0-9]+)");
    static List<String> links(String html,PlayPlan plan,int mask){
        List<String> out=new ArrayList<>();
        if(!eligible(plan))return out;
        Matcher block=WINDOW.matcher(html);
        String target=plan.film.series?"movie-season-1":"movie-1";
        while(block.find()){
            if(!target.equals(block.group(1)))continue;
            int start=block.end();
            String body=html.substring(start,block.find()?block.start():Math.min(html.length(),start+250000));
            Matcher name=NAME.matcher(body);
            if(!name.find()||!Library.normalize(name.group(1).replace("&quot;","\"").replace("&amp;","&")).equals(plan.film.normalizedTitle))return out;
            Matcher group=GROUP.matcher(body);
            while(group.find()){
                String meta=group.group(1).trim();
                if(!plan.film.series&&meta.equals("data-value=\"episode1\""))meta="";
                if(!meta.equals(plan.film.series?"data-value=\"episode"+plan.number+"\"":""))continue;
                int end=body.indexOf("</div></div>",group.end());
                if(end<0)return out;
                Matcher tabs=TAB.matcher(body.substring(group.end(),end+6));
                while(tabs.find()){
                    if(tabs.group().contains("data-filter-name"))continue;
                    String url=tabs.group(1).replace("&amp;","&");
                    Matcher vk=VK.matcher(url);
                    if(vk.matches())url="https://vk.com/video"+vk.group(1)+"_"+vk.group(2);
                    Streams.Choice choice=Streams.convert(url,"",0);
                    if(!Program.embeddable(choice))continue;
                    int bit=choice.kind.equals("rt")?2:choice.kind.equals("vk")?8:1;
                    if((mask&bit)!=0&&!out.contains(url))out.add(url);
                }
                return out;
            }
            return out;
        }
        return out;
    }
    static boolean unusable(PlayPlan p,String id,String raw)throws Exception{
        JSONObject obj=new JSONObject(raw);
        if("2042001".equals(obj.optString("code"))&&"Видео скрыто".equals(obj.optString("message")))return true;
        if(!id.equals(obj.optString("id")))return false;
        return Trust.reject(obj,p.film.title)||obj.optBoolean("is_hidden")||obj.optBoolean("is_paid")||obj.optBoolean("is_deleted")||
            obj.optBoolean("is_audio")||Program.reject(obj.optString("title"),p)||Program.tooShort(p,obj.optLong("duration",0));
    }
    static String read(String url)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);c.setConnectTimeout(3500);c.setReadTimeout(6000);
        c.setRequestProperty("User-Agent","Kadr/8 Android");
        try{
            int code=c.getResponseCode();
            if(code!=200&&code!=403)return "";
            try(InputStream in=code==200?c.getInputStream():c.getErrorStream()){
                return in==null?"":new String(Library.readLimited(in,1000000),"UTF-8");
            }
        }finally{c.disconnect();}
    }
    private static final ExecutorService pool=Executors.newFixedThreadPool(5,r->{
        Thread t=new Thread(r,"kadr-studio");t.setDaemon(true);return t;
    });
    final List<String> fresh=new ArrayList<>();
    final Set<String> failed=new HashSet<>(),approved=new HashSet<>();
    static Studio check(PlayPlan p,List<String> urls,int mask,boolean update,ProviderHub.Read reader){
        Studio result=new Studio();
        CompletionService<Runnable> tasks=new ExecutorCompletionService<>(pool);
        List<Future<Runnable>> jobs=new ArrayList<>();
        boolean refresh=update&&eligible(p)&&(mask&11)!=0;
        if(refresh)jobs.add(tasks.submit(()->{
            List<String> links=links(reader.read(p.film.source),p,mask);
            return ()->result.fresh.addAll(links);
        }));
        if((mask&2)!=0)for(String url:urls){
            Matcher rt=Streams.RT.matcher(url);
            if(!rt.matches()||rt.group(2)!=null)continue;
            String id=rt.group(1);
            jobs.add(tasks.submit(()->{
                String raw=reader.read("https://rutube.ru/api/video/"+id+"/");
                RutubeGate.Verdict verdict=unusable(p,id,raw)?RutubeGate.Verdict.DROP:
                    RutubeGate.decide(p,id,new JSONObject(raw));
                String link=PlayPlan.identity(url);
                return ()->{
                    if(verdict==RutubeGate.Verdict.DROP)result.failed.add(link);
                    if(verdict==RutubeGate.Verdict.AUTO)result.approved.add(link);
                };
            }));
            if(jobs.size()>=4)break;
        }
        // A slow or unreachable metadata endpoint never validates an upload.
        boolean hasNative=urls.stream().anyMatch(url->url.startsWith("https://")&&Streams.convert(url,"",0)==null);
        long end=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(hasNative?850:6800);
        try{
            for(int i=0;i<jobs.size();i++){
                Future<Runnable> f=tasks.poll(Math.max(0,end-System.nanoTime()),TimeUnit.NANOSECONDS);
                if(f==null)break;
                try{f.get().run();}catch(ExecutionException unavailable){}
                if(!result.fresh.isEmpty()||!result.approved.isEmpty())
                    end=Math.min(end,System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(550));
            }
        }catch(InterruptedException ex){Thread.currentThread().interrupt();}
        finally{for(Future<?> job:jobs)job.cancel(true);}
        return result;
    }
    void merge(PlayPlan p){
        for(String url:failed)p.discard(url);
        for(String url:approved)p.approveRt(url);
        int score=1450;
        for(String url:fresh){
            Streams.Choice c=Streams.convert(url,"Мосфильм",0);
            String link=Feed.canonical(c);
            if(failed.contains(link)||p.excluded.contains(link))continue;
            p.trustStudio(url);
            p.offer(c,0);
            for(int i=0;i<p.choices.size();i++){
                PlayPlan.Pick pick=p.choices.get(i);
                if(pick.url.equals(link)&&pick.score<score&&!p.withAds.contains(c.url))
                    p.choices.set(i,new PlayPlan.Pick(link,"Мосфильм · "+Offline.brand(c),score,c));
            }
            score--;
        }
        p.sort();
    }
}
