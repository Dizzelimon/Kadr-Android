package app.kadr;
import org.json.*;
import java.util.*;
import java.util.regex.*;
import java.net.*;
import java.io.*;

/** A provider iframe is not a file. Only explicit public downloads and archive metadata. */
final class Offline {
    static final class File {
        final String title,url,by;final long size;
        File(String title,String url,String by,long size){this.title=title;this.url=url;this.by=by;this.size=size;}
    }
    static final class Target {
        final int index,season,episode;
        final String key,name;
        Target(Library.Film f,int index,int season,int episode){
            this.index=index;this.season=season;this.episode=episode;
            String suffix=season>0?" · S"+season+" E"+episode:f.parts.size()>1?" · "+Streams.label(f,index):"";
            name=f.title+suffix;key="copy:"+f.id+(season>0?":"+season+":"+episode:f.parts.size()>1?":part:"+index:"");
        }
        static Target get(Library.Film f,int i,int ss,int ep){
            if(!f.series)return new Target(f,i,0,0);
            if(ss>0){
                for(int j=0;j<f.parts.size();j++){
                    JSONObject p=f.parts.get(j);
                    if(Streams.season(p)==ss&&Streams.episode(p)==ep)return new Target(f,j,ss,ep);
                }
                return new Target(f,-1,ss,ep);
            }
            if(i>=0&&i<f.parts.size()){
                JSONObject p=f.parts.get(i);return new Target(f,i,Streams.season(p),Streams.episode(p));
            }
            return new Target(f,-1,1,1);
        }
    }
    static List<File> attached(Library.Film film,Target target){
        ArrayList<File> out=new ArrayList<>();
        if(target.index>=0&&target.index<film.parts.size()){
            JSONArray files=film.parts.get(target.index).optJSONArray("files");
            if(files!=null)for(int i=0;i<files.length();i++){
                JSONObject item=files.optJSONObject(i);if(item==null)continue;
                String url=item.optString("url");
                if(valid(url))out.add(new File(item.optString("label","Файл"),url,URI.create(url).getHost(),0));
            }
        }
        return out;
    }
    static boolean attached(Library.Film film){
        for(JSONObject p:film.parts)if(p.has("files"))return true;return false;
    }
    static String watch(Streams.Choice c){
        String s=Feed.canonical(c);
        if(c.kind.equals("vk"))return VkVideo.canonical(s);
        if(c.kind.equals("rt"))return s.replace("/play/embed/","/video/")+(s.isEmpty()?"":"/");
        if(c.kind.equals("ia"))return s.replace("/embed/","/details/");
        return s;
    }
    static String brand(Streams.Choice c){
        switch(c.kind){case "yt":return "YouTube";case "rt":return "RUTUBE";case "vk":return "VK Видео";case "ia":return "Internet Archive";default:return "OK";}
    }
    static boolean valid(String url){
        return publicAddress(url)&&URI.create(url).getPath().toLowerCase(Locale.ROOT).matches(".+\\.(mp4|mkv|webm|m4v|mov|ogv)");
    }
    static String format(String mime){
        if(mime==null)return "";
        switch(mime.split(";",2)[0].trim().toLowerCase(Locale.ROOT)){
            case "video/mp4":return "mp4";case "video/webm":return "webm";case "video/x-matroska":return "mkv";
            case "video/quicktime":return "mov";case "video/ogg":return "ogv";case "video/x-m4v":return "m4v";
            default:return "";
        }
    }
    static boolean publicAddress(String url){
        if(!Playlists.valid(url))return false;
        URI u=URI.create(url);String host=u.getHost().toLowerCase(Locale.ROOT);
        return u.getPort()==-1&&u.getFragment()==null&&host.matches("[a-z0-9-]+(?:[.][a-z0-9-]+)*[.][a-z]{2,15}")&&
            !host.endsWith(".local")&&!host.endsWith(".internal")&&!host.endsWith(".localhost")&&!host.endsWith(".test")&&
            !url.toLowerCase(Locale.ROOT).matches(".*[?&](?:token|key|auth|signature|sig|expires|access_token)=.*");
    }
    static final Pattern MARK=Pattern.compile("(?is)<a\\s+[^>]{1,4096}>");
    static final Pattern PUBLISHED=Pattern.compile("(?iu)(?:скачать(?: фильм| видео)?|download(?: video| film)?)\\s*[·:→—-]?\\s*(https://[^\\s\"'<>]+)");
    static List<String> published(String raw){
        LinkedHashSet<String> found=new LinkedHashSet<>();
        Matcher a=MARK.matcher(raw);
        while(a.find()&&found.size()<10){
            String tag=a.group(),link=VkVideo.attr(tag,"href");
            if(!valid(link))continue;
            String next=raw.substring(a.end(),Math.min(raw.length(),a.end()+160)).split("(?i)</a>",2)[0];
            if(tag.matches("(?is).*\\sdownload(?:\\s|=|>).*")||VkVideo.clean(next).matches("(?iu)^(скачать|download)(?: .*|$)"))found.add(link);
        }
        Matcher structured=Pattern.compile("(?i)\"downloadUrl\"\\s*:\\s*\"(https:[^\"\\s]{1,3000})\"").matcher(raw);
        while(structured.find()&&found.size()<10){
            String url=structured.group(1).replace("\\/","/").replace("\\u0026","&");
            if(valid(url))found.add(url);
        }
        for(String key:new String[]{"description","og:description"}){
            Matcher url=PUBLISHED.matcher(VkVideo.meta(raw,key));
            while(url.find()&&found.size()<10)if(valid(url.group(1)))found.add(url.group(1));
        }
        return new ArrayList<>(found);
    }
    static List<File> provider(Streams.Choice choice)throws Exception{
        ArrayList<File> out=new ArrayList<>();
        String url=watch(choice);
        if(url.isEmpty())return out;
        if(choice.kind.equals("ia"))return archive(url.substring(url.lastIndexOf('/')+1),"");
        String raw=Finder.fetch(url,5200000);
        for(String link:published(raw)){
            URI u=URI.create(link);
            String name=u.getPath().substring(u.getPath().lastIndexOf('/')+1);
            if(!Trust.unwanted(name.replace('_',' ')))out.add(new File(name,link,brand(choice)+" · "+u.getHost(),0));
        }
        return out;
    }
    static List<File> archive(String id,String label)throws Exception{
        ArrayList<File> out=new ArrayList<>();
        if(!id.matches("[A-Za-z0-9_.-]{2,140}")||id.contains(".."))return out;
        for(ArchiveFiles.Item f:ArchiveFiles.list(id,Finder.fetch("https://archive.org/metadata/"+id,4000000))){
            if(!label.isEmpty()&&f.size<15000000)continue;
            out.add(new File((label.isEmpty()?"":label+" · ")+f.name,f.url,"Internet Archive",f.size));
        }
        return out;
    }
    static boolean matches(JSONObject r,String term,int year,Target target){
        if(Trust.reject(r,term))return false;
        String key=Library.normalize(term),title=Library.normalize(r.optString("title"));
        if(key.length()<2||!(" "+title+" ").contains(" "+key+" "))return false;
        if(target.season>0)return Pattern.compile(" (?:s0*"+target.season+" ?e0*"+target.episode+"|0*"+target.season+"x0*"+target.episode+"|0*"+target.season+" сезон 0*"+target.episode+" серия) ").matcher(" "+title+" ").find();
        if(!title.startsWith(key+" ")&&!title.equals(key))return false;
        if(year>0){
            int y=r.optInt("year",0);
            if(y!=year&&!title.contains(" "+year+" ")&&!title.endsWith(" "+year))return false;
        }
        return !title.substring(key.length()).matches(" (?:[1-9]|[1-9][0-9]|часть [0-9]+|part [0-9]+|сезон|сериал|season)(?: .*|$)");
    }
    static List<File> search(Library.Film film,Target t)throws Exception{
        ArrayList<File> out=new ArrayList<>();
        List<String> titles=new ArrayList<>();
        for(String name:new String[]{film.title,film.original}){
            String q=Finder.trim(name.replaceAll("[^\\p{L}\\p{N} ]"," "),100);
            if(q.length()>1&&!titles.contains(q))titles.add(q);
        }
        if(titles.isEmpty()||film.title.startsWith("VK Видео · "))return out;
        String query="title:(\""+String.join("\" OR \"",titles)+"\") AND mediatype:movies AND (collection:feature_films OR collection:moviesandfilms OR collection:animationandcartoons OR collection:classic_tv OR collection:silent_films)";
        if(t.season>0)query+=" AND title:(S"+String.format(Locale.US,"%02dE%02d",t.season,t.episode)+" OR \""+t.season+" сезон "+t.episode+" серия\")";
        String raw=Finder.fetch("https://archive.org/advancedsearch.php?q="+Finder.encode(query)+"&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=year&rows=30&output=json",560000);
        JSONArray rows=new JSONObject(raw).getJSONObject("response").getJSONArray("docs");int tried=0;
        for(int i=0;i<rows.length()&&tried<3&&!Thread.currentThread().isInterrupted();i++){
            JSONObject r=rows.getJSONObject(i);
            if(!titles.stream().anyMatch(n->matches(r,n,film.year,t)))continue;
            tried++;
            try{out.addAll(archive(r.optString("identifier"),Finder.trim(r.optString("title"),95)));}catch(Exception unavailable){}
        }
        return out;
    }
}
