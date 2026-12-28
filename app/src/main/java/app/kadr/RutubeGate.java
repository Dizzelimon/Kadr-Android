package app.kadr;

import org.json.*;
import java.util.regex.*;

/** The only evidence for automatic RUTUBE search is metadata received directly from RUTUBE.
 * An arbitrary feed's "official" flag, uploader display name or score never grants trust. */
final class RutubeGate {
    enum Verdict { AUTO, MANUAL, DROP }

    static boolean publisher(JSONObject v){
        JSONObject owner=v.optJSONObject("author"),category=v.optJSONObject("category");
        if(owner==null||category==null)return false;
        String group=category.optString("name");
        if(!"Фильмы".equals(group)&&!"Сериалы".equals(group)&&!"Мультфильмы".equals(group))return false;
        String id=owner.optString("id","");
        switch(id){
            case "82562692": // СТВ
            case "25963146": // Мосфильм
            case "141565":   // Star Media
                return Boolean.TRUE.equals(v.opt("is_official"))||Boolean.TRUE.equals(v.opt("is_licensed"));
            case "32181632": // Фильмач
            case "56746813": // Киночилл
                return Boolean.TRUE.equals(v.opt("is_licensed"));
            default:return false;
        }
    }

    private static boolean restricted(JSONObject v){
        return v.optBoolean("is_blocked")||v.optBoolean("is_removed")||
            Boolean.FALSE.equals(v.opt("is_allowed_embedding"));
    }
    private static boolean differentEpisode(JSONObject v,int season,int ep){
        return (v.optInt("season")>0&&v.optInt("season")!=season)||
            (v.optInt("episode")>0&&v.optInt("episode")!=ep);
    }
    private static boolean durationFits(long duration,int minutes,boolean series){
        if(minutes<6)return duration>=(series?300:1800);
        // A series often has a single estimated runtime across all seasons.
        long tolerance=series?Math.max(360,minutes*18):Math.max(240,minutes*7);
        return Math.abs(duration-minutes*60L)<=tolerance;
    }
    static boolean searchMatch(JSONObject v,String title,int year,int minutes,int season,int ep){
        if(Trust.reject(v,title)||Program.extra(v.optString("title"))||season>0&&Program.mismatch(v.optString("title"),season,ep))return false;
        String t=" "+Library.normalize(v.optString("title"))+" ";
        if(season<=0&&year>0&&YEAR.matcher(t).find()&&!title(t,""+year))return false;
        return publisher(v)&&!restricted(v)&&!differentEpisode(v,season,ep)&&
            durationFits(v.optLong("duration"),minutes,season>0)&&Streams.match(v,title,year,minutes,season,ep)>=0;
    }
    private static boolean title(String title,String key){
        return key!=null&&!key.isEmpty()&&(" "+title+" ").contains(" "+key+" ");
    }
    private static final Pattern YEAR=Pattern.compile(" (?:19|20)[0-9]{2} ");
    private static final Pattern SERIES=Pattern.compile(" (?:0*([0-9]{1,3}) сезон|сезон 0*([0-9]{1,3})) ");
    private static final Pattern EP=Pattern.compile(" (?:0*([0-9]{1,4}) (?:серия|часть)|(?:серия|часть) 0*([0-9]{1,4})) ");
    private static int number(Pattern pattern,String text){
        Matcher m=pattern.matcher(" "+text+" ");
        if(!m.find())return 0;
        return Integer.parseInt(m.group(1)==null?m.group(2):m.group(1));
    }
    static Verdict decide(PlayPlan p,String id,JSONObject v){
        if(!id.equals(v.optString("id")))return Verdict.MANUAL;
        String name=v.optString("title","");
        if(Trust.reject(v,p.film.title)||Program.reject(name,p)||restricted(v))return Verdict.DROP;
        long duration=v.optLong("duration");
        if(duration<=0||name.isEmpty())return Verdict.MANUAL;
        if(Program.tooShort(p,duration))return Verdict.DROP;
        String text=Library.normalize(name);
        if(!title(text,p.film.normalizedTitle)&&!title(text,p.film.normalizedOriginal))return Verdict.MANUAL;
        if(p.film.series){
            int season=number(SERIES,text),ep=number(EP,text);
            int tag=PlayPlan.episodeTag("https://media.example/"+text.replace(' ','-'));
            if((season>0&&season!=p.season)||(ep>0&&ep!=p.number)||
                    (tag>0&&tag!=PlayPlan.pair(p.season,p.number)))return Verdict.DROP;
            if(differentEpisode(v,p.season,p.number))return Verdict.DROP;
            if(tag==0&&(ep!=p.number||season==0&&p.season!=1))return Verdict.MANUAL;
        }else if(p.film.year>0&&YEAR.matcher(" "+text+" ").find()&&!title(text,""+p.film.year)){
            return Verdict.DROP;
        }
        int minutes=p.row.minutes>0?p.row.minutes:p.film.minutes;
        if(p.film.splitMovie&&p.row.minutes<=0)minutes=0;
        if(!durationFits(duration,minutes,p.film.series))return Verdict.MANUAL;
        return publisher(v)?Verdict.AUTO:Verdict.MANUAL;
    }
}
