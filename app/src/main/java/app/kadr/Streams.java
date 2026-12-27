package app.kadr;
import java.util.*;
import java.util.regex.*;
import java.net.*;
import java.io.*;
import org.json.*;

final class Streams {
    static final class Choice {
        final String label, url, kind;
        final int score,confidence;
        Choice(String label,String url,String kind,int score){
            this(label,url,kind,score,100);
        }
        Choice(String label,String url,String kind,int score,int confidence){
            this.label=label;this.url=url;this.kind=kind;this.score=score;this.confidence=confidence;
        }
    }
    static final Pattern RT=Pattern.compile("https://rutube\\.ru/(?:video|play/embed)/([0-9a-f]{32})/?(?:\\?p=([A-Za-z0-9_-]+))?");
    static final Pattern YT=Pattern.compile("https://(?:(?:www\\.|m\\.)?youtube\\.com/(?:watch\\?v=|embed/|shorts/)|youtu\\.be/)([a-zA-Z0-9_-]{11})(?:[?&].*)?");
    static final Pattern VK=Pattern.compile("https://(?:(?:m|www)\\.)?(?:vk\\.ru|vk\\.com|vkvideo\\.ru)/video(-?\\d{1,16})_(\\d{1,16})/?(?:[?#].*)?");
    static final Pattern OK=Pattern.compile("https://ok\\.ru/video/(\\d+)(?:\\?.*)?");
    static final Pattern TV=Pattern.compile("https://(?:www\\.ntv\\.ru/serial/|ctc\\.ru/projects/serials/|www\\.1tv\\.ru/movies/|smotrim\\.ru/brand/|www\\.mosfilm\\.ru/cinema/films/)[a-zA-Z0-9_/-]+");
    static Choice convert(String url,String label,int score){
        if(url.matches("https://archive[.]org/embed/[A-Za-z0-9_.-]{2,140}")&&!url.contains(".."))return new Choice(label.isEmpty()?"Internet Archive":label,url,"ia",score);
        Matcher m=RT.matcher(url);
        if(m.matches())return new Choice(label.isEmpty()?"RUTUBE":label,"https://rutube.ru/play/embed/"+m.group(1)+"?autoStart=true"+(m.group(2)==null?"":"&p="+m.group(2)),"rt",score+3);
        m=YT.matcher(url);
        if(m.matches())return new Choice(label.isEmpty()?"YouTube":label,m.group(1),"yt",score+2);
        m=VK.matcher(url);
        if(m.matches())return new Choice(label.isEmpty()?"VK Видео":label,"https://vk.com/video_ext.php?oid="+m.group(1)+"&id="+m.group(2)+"&hd=2&autoplay=1","vk",score+1);
        m=OK.matcher(url);
        if(m.matches())return new Choice(label.isEmpty()?"OK":label,"https://ok.ru/videoembed/"+m.group(1)+"?autoplay=1","ok",score);
        if(TV.matcher(url).matches())return new Choice(label.isEmpty()?"Страница":label,url,"page",-1);
        return null;
    }
    static void add(List<Choice> choices,Choice next){
        if(next==null)return;
        for(Choice c:choices)if(c.url.equals(next.url))return;
        choices.add(next);
    }
    static List<Choice> get(Library.Film film,int index){
        List<Choice> result=new ArrayList<>();
        if(index>=0&&index<film.parts.size()){
            JSONObject p=film.parts.get(index);
            JSONArray versions=p.optJSONArray("videos");
            if(versions!=null)for(int k=0;k<versions.length();k++){
                JSONObject item=versions.optJSONObject(k);
                if(item==null||Trust.unwanted(item.optString("label")))continue;
                add(result,convert(item.optString("url"),item.optString("label"),item.optInt("score")));
            }
            for(String name:new String[]{"RUTUBE","YouTube","VK Видео","OK","НТВ","СТС","Смотрим","Первый канал"})
                if(p.has(name))add(result,convert(p.optString(name),name,0));
        }
        if(film.personal||film.genres.contains("VK Видео"))add(result,convert(film.official,"",0));
        result.removeIf(c->c.kind.equals("page"));
        result.sort((a,b)->Integer.compare(b.score,a.score));
        return result;
    }
    static boolean embedded(Library.Film film){
        if(film.parts.isEmpty())return (film.personal||film.genres.contains("VK Видео")) && convert(film.official,"",0)!=null && !convert(film.official,"",0).kind.equals("page");
        return (film.curated||!film.id.startsWith("channel-"))&&film.parts.stream().anyMatch(part->Feed.usable(part));
    }
    static String label(Library.Film f,int index){
        return index>=0&&index<f.parts.size()?f.parts.get(index).optString("name","Серия "+(index+1)):"";
    }
    static int episode(JSONObject o){return o.optInt("ep",0);}
    static int season(JSONObject o){return o.optInt("season",0);}
    static boolean excluded(JSONObject v){return Trust.reject(v,"");}
    static int match(JSONObject v,String title,int year,int minutes,int season,int episode) {
        String raw=v.optString("title","");
        if(Trust.reject(v,title))return -1;
        String text=" "+Library.normalize(raw)+" ",key=Library.normalize(title);
        if(key.isEmpty()||!text.contains(" "+key+" "))return -1;
        int duration=v.optInt("duration");
        if(season>0){
            String se="(?:0*"+season+" сезон|сезон 0*"+season+")";
            String ep="(?:0*"+episode+" серия|серия 0*"+episode+")";
            if(!Pattern.compile(" (?:"+se+" "+ep+"|s0*"+season+" ?e0*"+episode+"|0*"+season+"x0*"+episode+") ").matcher(text).find())return -1;
            if(duration<(minutes>0?Math.max(50,minutes*35):300)||duration>(minutes>0?Math.max(300,minutes*82):6000))return -1;
        }else{
            if(year<=0||!text.contains(" "+year+" ")||duration<(minutes>0?Math.min(minutes*45,3600):3600))return -1;
            if(minutes>0&&Math.abs(duration-minutes*60)>Math.max(300,minutes*6))return -1;
        }
        int score=0;
        if(text.contains(" дубляж ")||text.contains(" на русском ")||text.contains(" русская озвучка "))score+=10000;
        if(text.contains(" 2160p ")||text.contains(" 4k "))score+=2160;
        else if(text.contains(" 1080p ")||text.contains(" full hd "))score+=1080;
        else if(text.contains(" 720p ")||v.optBoolean("has_high_quality"))score+=720;
        return score+(v.optBoolean("is_official")?100:0)+Math.min(90,(int)Math.log1p(Math.max(0,v.optLong("hits")))*5);
    }
    static void sort(List<Choice> items,String preferred){
        items.sort((a,b)->Integer.compare(b.score+(b.kind.equals(preferred)?50000:0),a.score+(a.kind.equals(preferred)?50000:0)));
    }
}
