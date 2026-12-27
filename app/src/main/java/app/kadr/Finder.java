package app.kadr;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

/** Public search results only. A web page never becomes a playable video by itself. */
final class Finder {
    static final String[] NAMES={"YouTube","RUTUBE","Internet Archive","VK Видео"};
    static final class Hit {
        final String name,author,link;
        final int seconds,provider,rank,confidence;
        final boolean trustedChannel;
        Hit(int p,String title,String by,String url,int time,int score,int trust) {
            this(p,title,by,url,time,score,trust,false);
        }
        Hit(int p,String title,String by,String url,int time,int score,int trust,boolean channel) {
            trustedChannel=channel;
            name=trim(title,150);author=trim(by,56);link=url;seconds=time;provider=p;rank=score;confidence=trust;
        }
        String providerLabel(){return NAMES[provider]+(seconds>0?"  ·  "+seconds/60+" мин":"")+(author.isEmpty()?"":"  ·  "+author);}
        Streams.Choice choice(){Streams.Choice c=Streams.convert(link,providerLabel(),rank);
            return c==null?null:new Streams.Choice(Trust.label(confidence)+" · "+name+" · "+c.label,c.url,c.kind,c.score,confidence);}
    }
    static String trim(String s,int n){s=s.replaceAll("[\\p{Cntrl}\\s]+"," ").trim();return s.substring(0,Math.min(s.length(),n));}
    static final class Result{
        final List<Hit> items;final int count,failed;final long stamp=System.nanoTime();
        Result(List<Hit> hits,int n,int errors){items=new ArrayList<>(hits);count=n;failed=errors;}
    }
    interface Listener{void update(Result r);}
    private static final ExecutorService threads=Executors.newFixedThreadPool(6,r->{Thread t=new Thread(r,"Kadr-search");t.setDaemon(true);return t;});
    private static final Map<String,Result> cache=Collections.synchronizedMap(new LinkedHashMap<String,Result>(40,.75f,true){
        protected boolean removeEldestEntry(Map.Entry<String,Result> e){return size()>40;}
    });
    static void clear(){cache.clear();}
    static String encode(String s)throws Exception{return URLEncoder.encode(s,"UTF-8").replace("+","%20");}
    static String fetch(String url,int max)throws Exception{
        return fetch(url,max,0);
    }
    private static String fetch(String url,int max,int redirects)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(4800);c.setReadTimeout(6500);c.setInstanceFollowRedirects(false);
        c.setRequestProperty("Accept-Language","ru-RU,ru;q=0.9");
        c.setRequestProperty("User-Agent","Kadr/8.0.0 Android");
        try{
            int code=c.getResponseCode();
            if(code>=300&&code<=399&&redirects<2){
                URL u=new URL(c.getURL(),c.getHeaderField("Location"));
                String host=u.getHost();
                if(u.getUserInfo()!=null||!u.getProtocol().equals("https")||u.getPort()!=-1||
                    !(host.equals(c.getURL().getHost())||host.equals("m.youtube.com")||host.equals("www.youtube.com")))throw new IOException("Unsupported redirect");
                return fetch(u.toString(),max,redirects+1);
            }
            if(code!=200)throw new IOException("Search HTTP "+code);
            try(InputStream in=c.getInputStream()){String type=c.getContentType();return new String(Library.readLimited(in,max),type!=null&&type.toLowerCase(Locale.ROOT).contains("windows-1251")?"windows-1251":"UTF-8");}
        }
        finally{c.disconnect();}
    }
    static Result search(String title,int year,int min,int season,int episode,boolean exact,Listener callback)throws Exception{
        return search(title,year,min,season,episode,exact,15,callback);
    }
    static Result search(String title,int year,int min,int season,int episode,boolean exact,int mask,Listener callback)throws Exception{
        String term=trim(title,155);
        String key=term+"|"+year+"|"+min+"|"+season+"|"+episode+"|"+exact+"|"+mask;
        Result cached=cache.get(key);
        if(cached!=null&&System.nanoTime()-cached.stamp<TimeUnit.MINUTES.toNanos(12)){
            if(callback!=null)callback.update(cached);return cached;
        }
        String query=term+(season>0?" "+season+" сезон "+episode+" серия":year>0?" "+year+" фильм":"");
        CompletionService<List<Hit>> queue=new ExecutorCompletionService<>(threads);
        List<Future<List<Hit>>> jobs=new ArrayList<>();
        // Only studio pages and explicit links may supply YouTube IDs.
        for(int i=1;i<NAMES.length;i++){
            if((mask&(1<<i))==0)continue;
            int provider=i;
            jobs.add(queue.submit(()->{
                String target=provider==1?"https://rutube.ru/api/search/video/?query="+encode(query)
                    :provider==3?"https://vkvideo.ru/search/?q="+encode(query)
                    :"https://archive.org/advancedsearch.php?q="+encode("title:(\""+term.replaceAll("[^\\p{L}\\p{N} ]"," ")+"\") AND mediatype:movies AND (collection:feature_films OR collection:moviesandfilms OR collection:animationandcartoons)")
                    +"&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=year&fl%5B%5D=runtime&rows=15&output=json";
                String raw=fetch(target,provider==3?4500000:2200000);
                return parse(provider,raw,term,year,min,season,episode,exact);
            }));
        }
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(12);
        List<Hit> hits=new ArrayList<>();int failed=0;
        try{
            for(int i=0;i<jobs.size();i++){
                Future<List<Hit>> next=queue.poll(Math.max(1,until-System.nanoTime()),TimeUnit.NANOSECONDS);
                if(next==null){failed+=jobs.size()-i;break;}
                try{hits.addAll(next.get());}catch(ExecutionException err){failed++;}
                hits.sort((a,b)->Integer.compare(b.rank,a.rank));
                if(callback!=null&&i+1<jobs.size())callback.update(new Result(hits,i+1,failed));
            }
        }finally{for(Future<?> f:jobs)f.cancel(true);}
        Result result=new Result(hits,jobs.size(),failed);
        if(failed==0||!hits.isEmpty())cache.put(key,result);
        if(callback!=null)callback.update(result);
        return result;
    }
    static String text(JSONObject o){
        if(o==null)return "";
        StringBuilder b=new StringBuilder(o.optString("simpleText",""));
        JSONArray runs=o.optJSONArray("runs");
        if(runs!=null)for(int i=0;i<runs.length();i++)if(runs.optJSONObject(i)!=null)b.append(runs.optJSONObject(i).optString("text",""));
        return b.toString();
    }
    static int seconds(String value){
        if(!value.matches("[0-9]{1,3}:[0-5][0-9](:[0-5][0-9])?"))return 0;
        int n=0;for(String s:value.split(":"))n=n*60+Integer.parseInt(s);return n;
    }
    // Mobile YouTube may serialize the same public result list as a JS string.
    // Only unescape characters. Do not execute scripts.
    static String decode(String input){
        if(!input.contains("\\x22videoWithContextRenderer")&&!input.contains("\\x22videoRenderer"))return input;
        StringBuilder out=new StringBuilder(input.length());
        for(int i=0;i<input.length();i++){
            char c=input.charAt(i);
            if(c=='\\'&&i+1<input.length()){
                char next=input.charAt(i+1);
                if(next=='\\'||next=='\''){out.append(next);i++;continue;}
                if(next=='x'&&i+3<input.length()){
                    int a=Character.digit(input.charAt(i+2),16),b=Character.digit(input.charAt(i+3),16);
                    if(a>=0&&b>=0){out.append((char)(a*16+b));i+=3;continue;}
                }
            }
            out.append(c);
        }
        return out.toString();
    }
    static final Pattern RENDER=Pattern.compile("\"(?:videoRenderer|videoWithContextRenderer)\"\\s*:\\s*\\{");
    static JSONArray youtube(String page)throws Exception{
        JSONArray results=new JSONArray();
        page=decode(page);Matcher m=RENDER.matcher(page);
        while(m.find()&&results.length()<46){
            int start=m.end()-1,end=start,level=0;boolean quoted=false;
            for(;end<Math.min(start+90000,page.length());end++){
                char c=page.charAt(end);
                if(quoted&&c=='\\'){end++;continue;}
                if(c=='"')quoted=!quoted;
                if(!quoted){if(c=='{')level++;if(c=='}'&&--level==0)break;}
            }
            if(level!=0)continue;
            try{
                JSONObject item=new JSONObject(page.substring(start,end+1));String id=item.optString("videoId");
                if(!id.matches("[A-Za-z0-9_-]{11}"))continue;
                String desc=text(item.optJSONObject("descriptionSnippet"));
                JSONArray snippets=item.optJSONArray("detailedMetadataSnippets");
                if(snippets!=null&&snippets.optJSONObject(0)!=null)desc+=" "+text(snippets.optJSONObject(0).optJSONObject("snippetText"));
                results.put(new JSONObject().put("description",desc).put("title",text(item.optJSONObject(item.has("title")?"title":"headline"))).put("feed_name",text(item.optJSONObject(item.has("ownerText")?"ownerText":"shortBylineText")))
                    .put("duration",seconds(text(item.optJSONObject("lengthText")))).put("link","https://www.youtube.com/watch?v="+id));
            }catch(JSONException ignored){}
        }
        if(results.length()==0&&!page.contains("ytInitialData"))throw new IOException("No YouTube results page");
        return results;
    }
    private static final Pattern YEARS=Pattern.compile("\\b(?:19|20)\\d{2}\\b");
    static List<Hit> parse(int p,String raw,String title,int year,int min,int season,int ep,boolean exact)throws Exception{
        JSONArray rows=p==3?VkVideo.parse(raw):p==0?youtube(raw):p==1?new JSONObject(raw).getJSONArray("results"):new JSONObject(raw).getJSONObject("response").getJSONArray("docs");
        Set<String> seen=new HashSet<>();List<Hit> found=new ArrayList<>();
        String key=Library.normalize(title);
        if(key.isEmpty())return found;
        for(int i=0;i<rows.length();i++){
            JSONObject v=rows.optJSONObject(i);if(v==null)continue;
            String link=v.optString("link"),name=v.optString("title",""),by=v.optString("feed_name","");
            if(p==1){
                String id=v.optString("id");if(!id.matches("[0-9a-f]{32}"))continue;
                link="https://rutube.ru/video/"+id+"/";
                JSONObject owner=v.optJSONObject("author");
                if(by.isEmpty()&&owner!=null){by=owner.optString("name","");v.put("feed_name",by);}
            }
            if(p==2){
                String id=v.optString("identifier");if(!id.matches("[A-Za-z0-9_.-]{2,140}")||id.contains(".."))continue;
                link="https://archive.org/embed/"+id;
                v.put("duration",seconds(v.optString("runtime")));
                if(v.optInt("year")>0)v.put("title",name+" ("+v.optInt("year")+")");
            }
            String normal=" "+Library.normalize(v.optString("title"))+" ";
            int duration=v.optInt("duration");
            if(!seen.add(link)||Program.extra(name)||Trust.reject(v,exact?title:"")||Streams.convert(link,"",0)==null)continue;
            if(!normal.contains(" "+key+" ")&&!(!exact&&containsAll(normal,key)))continue;
            int rank=0;
            if(exact){
                if(season==0&&key.length()<9&&!normal.startsWith(" "+key+" ")&&!normal.startsWith(" фильм "+key+" "))continue;
                if(season==0&&normal.trim().startsWith(key+" ")&&normal.trim().substring(key.length()+1).matches("^(?:[1-9]|1[0-9]|часть [0-9]+)(?: .*)?$"))continue;
                rank=Streams.match(v,title,year,min,season,ep);
                if(rank<0){
                    if(season>0||min<=0||duration<1200||Math.abs(duration-min*60)>Math.min(490,min*5)||YEARS.matcher(normal).find())continue;
                    if(!normal.startsWith(" "+key+" ")||normal.substring(key.length()+2).matches("^(?:[0-9]+|часть [0-9]+|сезон) .*"))continue;
                    rank=30;
                }
            } else if(duration<900&&(p!=2||duration!=0))continue;
            if(normal.startsWith(" "+key+" "))rank+=80;
            if(normal.contains(" дубляж ")||normal.contains(" на русском "))rank+=4000;
            if(duration>=3600)rank+=35;
            if(by.toLowerCase(Locale.ROOT).matches(".*(мосфильм|киникомпания|кинокомпания|ленфильм|союзмультфильм|all media).*"))rank+=220;
            int trust=Trust.confidence(v,key,year,min,season,exact);
            if(trust>=50)found.add(new Hit(p,name,by,link,duration,rank+trust*200,trust,
                p==1&&exact&&RutubeGate.searchMatch(v,title,year,min,season,ep)));
        }
        found.sort((a,b)->Integer.compare(b.rank,a.rank));return new ArrayList<>(found.subList(0,Math.min(8,found.size())));
    }
    static boolean containsAll(String normal,String key){
        for(String word:key.split(" "))if(!normal.contains(" "+word+" "))return false;return true;
    }
}
