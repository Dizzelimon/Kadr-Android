package app.kadr;

import java.net.*;
import java.util.*;
import java.util.regex.*;
import java.io.*;

/** Published episode lists and official embeds. No site search, script execution or guessed video IDs. */
final class Channels {
    static final String FIRST="https://www.1tv.ru";
    static final String SM="https://smotrim.ru", NT="https://www.ntv.ru";
    static final String SM_PLAYER="https://embed.smotrim.ru/iframe/video/id/";
    static String label(Library.Film f){
        if(!f.series||f.personal||!f.id.startsWith("channel-"))return "";
        return label(f.source);
    }
    static String label(String base){
        if(base==null)return "";
        if(base.matches("https://www[.]1tv[.]ru/movies/[a-z0-9-]{1,130}"))return "Первый канал";
        if(base.matches("https://smotrim[.]ru/brand/[1-9][0-9]{0,9}"))return "Смотрим";
        if(base.matches("https://www[.]ntv[.]ru/serial/[a-zA-Z0-9_-]{1,100}"))return "НТВ";
        return "";
    }
    static String read(String address)throws Exception{
        URL u=new URL(address);
        if(!"https".equals(u.getProtocol())||u.getUserInfo()!=null||u.getPort()!=-1||
                !("www.1tv.ru".equals(u.getHost())||"smotrim.ru".equals(u.getHost())||"www.ntv.ru".equals(u.getHost())))throw new IOException();
        HttpURLConnection conn=(HttpURLConnection)u.openConnection();
        conn.setConnectTimeout(5000);conn.setReadTimeout(12500);conn.setInstanceFollowRedirects(false);
        conn.setRequestProperty("Accept-Language","ru-RU,ru;q=0.9");
        if("www.1tv.ru".equals(u.getHost())){
            conn.setRequestProperty("User-Agent","Kadr/8 Android");
            conn.setRequestProperty("Accept","text/html,*/*");
        }
        try{
            if(conn.getResponseCode()!=200)throw new IOException();
            try(InputStream in=conn.getInputStream()){
                return new String(Library.readLimited(in,2200000),"UTF-8");
            }
        }finally{conn.disconnect();}
    }
    static final class Listing{
        final SortedMap<Integer,String> episodes=new TreeMap<>();
        final Set<Integer> seasons=new TreeSet<>();
        final Set<Integer> duplicate=new HashSet<>();
        void put(int ep,String path){
            if(duplicate.contains(ep))return;
            String prior=episodes.put(ep,path);
            if(prior!=null&&!prior.equals(path)){duplicate.add(ep);episodes.remove(ep);}
        }
    }
    private static String meta(String html,String key){
        Matcher m=Pattern.compile("<meta property=\"og:"+key+"\" content=\"([^\"<>]{1,480})\"").matcher(html);
        return m.find()?m.group(1):"";
    }
    private static boolean same(String html,String path){
        if(html==null)return false;
        String link=meta(html,"url");return link.equals(path)||link.equals(path+"/");
    }
    private static final Pattern SM_EP=Pattern.compile("<a href=\"(/video/[1-9][0-9]{1,10})\" class=\"card-episode__label\"[^>]{0,180}><span[^>]{0,180}>([1-9][0-9]{0,3}) серия</span></a>");
    private static final Pattern NT_NUM=Pattern.compile("wide-card-video__name\">([1-9][0-9]{0,3})(?:-я)? серия(?:&nbsp;|<)");
    static Listing list(String base,int season,ProviderHub.Read reader)throws Exception{
        Listing out=new Listing();
        if(label(base).isEmpty()||season<1||season>999)return out;
        if(base.startsWith(FIRST+"/")){
            if(season!=1)return out;
            String html=reader.read(base);
            if(!same(html,base))return out;
            // A channel collection gets its own card. Only one free full episode per link.
            Matcher links=Pattern.compile("href=\"("+Pattern.quote(base.substring(FIRST.length()))+
                    "/[a-z0-9-]{1,140}?-([1-9][0-9]{0,3})-seriya)\"").matcher(html);
            while(links.find()){
                String path=links.group(1),n=links.group(2);
                if(path.contains("-i-")&&path.matches(".*-\\d+-i-\\d+-seriya")||
                    path.indexOf("-seriya")!=path.lastIndexOf("-seriya")||
                    path.contains("-sezon")||path.contains("-treyler")||path.contains("-anons"))continue;
                int end=html.indexOf("</a>",links.end());
                if(end<0||end-links.end()>2500)continue;
                String tile=html.substring(links.end(),end);
                if(!tile.contains(". "+n+" серия\"")||tile.contains(" сезон. "))continue;
                int stop=html.indexOf("<a ",end);
                String badge=html.substring(end,Math.min(stop<0?html.length():stop,end+430));
                if(badge.contains(">Смотрите онлайн бесплатно<")||badge.contains(">Смотреть онлайн бесплатно<"))
                    out.put(Integer.parseInt(n),FIRST+path);
            }
        }else if(base.startsWith(SM+"/")){
            String url=base+"/season-"+season;
            String html=reader.read(url);
            if(!same(html,url))return out;
            Matcher seasons=Pattern.compile("href=\""+Pattern.quote(base.substring(SM.length()))+"/season-([1-9][0-9]{0,2})\"").matcher(html);
            while(seasons.find())out.seasons.add(Integer.parseInt(seasons.group(1)));
            Matcher m=SM_EP.matcher(html);
            while(m.find())out.put(Integer.parseInt(m.group(2)),SM+m.group(1));
        }else{
            String html=reader.read(base);
            if(!same(html,base))return out;
            String slug=Pattern.quote(base.substring(NT.length()));
            Matcher links=Pattern.compile("peredacha-nav__sub-link(?: active)?\" href=\""+slug+
                "/issues/([0-9]{1,12})\">(?:<[^>]{0,110}>){1,5}([1-9][0-9]{0,2})<").matcher(html);
            String frame=null;
            while(links.find()){
                int n=Integer.parseInt(links.group(2));out.seasons.add(n);
                if(n!=season)continue;
                if(frame!=null&&!frame.equals(links.group(1)))return out;
                frame=links.group(1);
            }
            if(out.seasons.isEmpty()&&season==1){
                Matcher single=Pattern.compile("tabs-ui__item--issues(?: active)?\" href=\""+slug+
                    "/issues/([0-9]{1,12})\">(?:<[^>]{0,100}>){1,5}Серии<").matcher(html);
                if(single.find())frame=single.group(1);
            }
            if(frame==null)return out;
            String section=base+"/issues/"+frame;
            if(!html.contains("href=\""+base.substring(NT.length())+"/m"+frame+"/o")){
                html=reader.read(section);
                if(!same(html,section))return out;
            }
            Matcher m=Pattern.compile("wide-card-video\" href=\"("+slug+"/m"+frame+"/o[0-9]{1,14})\"").matcher(html);
            while(m.find()){
                int end=html.indexOf("</a>",m.end());
                if(end<0||end-m.end()>7000)continue;
                Matcher ep=NT_NUM.matcher(html).region(m.end(),end);
                if(ep.find())out.put(Integer.parseInt(ep.group(1)),NT+m.group(1));
            }
        }
        if(!out.episodes.isEmpty())out.seasons.add(season);
        return out;
    }
    private static final Pattern DURATION=Pattern.compile("\"duration\":\"(PT[0-9HMS]{2,14})\"");
    private static final Pattern NT_EMBED=Pattern.compile("\"embedUrl\":\"(https://www[.]ntv[.]ru/embed/[1-9][0-9]{1,12}/)\"");
    static String resolve(String base,int s,int e,ProviderHub.Read reader)throws Exception{
        if(e<1||e>9999)return "";
        String page=list(base,s,reader).episodes.get(e);
        if(page==null||Thread.currentThread().isInterrupted())return "";
        String html=reader.read(page);
        if(!same(html,page)||!"video.episode".equals(meta(html,"type"))||Program.extra(meta(html,"title")))return "";
        if(base.startsWith(FIRST+"/")){
            String name=meta(html,"title");
            if(s!=1||!name.endsWith(". "+e+" серия")||name.contains(" сезон. ")||Trust.unwanted(name)||
                !html.contains("<meta property=\"ya:ovs:is_official\" content=\"yes\""))return "";
            Matcher seconds=Pattern.compile("<meta property=\"video:duration\" content=\"([0-9]{3,5})\"").matcher(html);
            if(!seconds.find()||Integer.parseInt(seconds.group(1))<600)return "";
            return page;
        }
        Matcher runtime=DURATION.matcher(html);
        if(!runtime.find()||java.time.Duration.parse(runtime.group(1)).getSeconds()<240)return "";
        if(base.startsWith(SM+"/")){
            String embed=SM_PLAYER+page.substring(page.lastIndexOf('/')+1);
            if(html.contains("Сезон "+s+" · Серия "+e+"<")&&html.contains("href=\""+base.substring(SM.length())+"/season-"+s+"\"")
               &&embed.equals(meta(html,"video"))&&html.contains("\"embedUrl\":\""+embed+"\""))return embed;
        }else{
            String title=meta(html,"title").replace("&nbsp;"," ");
            if(!title.matches(".+ / (?:Серии|"+s+" сезон) / "+e+"(?:-я)? серия / Сериалы НТВ"))return "";
            Matcher embed=NT_EMBED.matcher(html);
            if(embed.find()){
                String link=embed.group(1);
                if(html.contains("https://www.ntv.ru/exp/video/"+link.substring((NT+"/embed/").length(),link.length()-1)+"\""))return link;
            }
        }
        return "";
    }
}
