package app.kadr;

import java.util.regex.*;
import java.util.Locale;
import org.json.JSONObject;

/** Validate a candidate twice: catalog metadata, then the actual player timeline. */
final class Program {
    private static final Pattern EXTRA=Pattern.compile(
        "(?:^| )(?:треилер\\p{L}*|трелер\\p{L}*|тизер\\p{L}*|анонс\\p{L}*|фичуретк\\p{L}*|первые \\d+ минут|"+
        "промо(?: ролик)?|эпизод из фильма|фрагмент\\p{L}*|отрыв\\p{L}* из|нарезк\\p{L}*|сцен[аы] из|"+
        "trailer\\d*|trailers|teaser\\d*|preview|sneak peek|featurette|movie clip|shorts|promo|sample|recap)(?: |$)");
    static boolean extra(String text){
        return text!=null&&EXTRA.matcher(Library.normalize(text)).find();
    }
    private static final Pattern COMMENTARY=Pattern.compile(
        "(?:^| )(?:reactions?|reacts|commentary|breakdown|explained|пересказ|нарезка|watchalong|watch along|reviews?|реакция|реакции|обзор)(?: |$)");
    static boolean promoUrl(String url){
        try{
            String path=java.net.URI.create(url).getPath();
            if(path==null)return false;
            String value=Library.normalize(path);
            return EXTRA.matcher(value).find()||COMMENTARY.matcher(value).find();
        }catch(Exception bad){return true;}
    }
    private static final Pattern PAIRS=Pattern.compile(
        "(?:^| )(?:s(\\d{1,3}) *e(\\d{1,4})|(\\d{1,3})x(\\d{1,4})|"+
        "(\\d{1,3}) сезон (\\d{1,4}) (?:серия|эпизод)|"+
        "(?:сезон|season) (\\d{1,3}) (?:серия|эпизод|episode) (\\d{1,4}))(?= |$)");
    private static final Pattern EPISODE=Pattern.compile(
        "(?:^| )(?:(?:серия|эпизод|episode|ep) *(\\d{1,4})|(\\d{1,4}) (?:серия|эпизод))(?= |$)");
    private static final Pattern SEASON=Pattern.compile(
        "(?:^| )(?:(?:сезон|season) *(\\d{1,3})|(\\d{1,3}) сезон)(?= |$)");
    private static final Pattern MULTI=Pattern.compile(
        "(?iu)(?:s\\d{1,3}[ ._-]*e|серии[ ._]*|episodes?[ ._]*|эпизоды[ ._]*)\\d{1,4}\\s*[-–—+]\\s*e?\\d{1,4}(?!\\d)");
    private static boolean disagrees(Pattern pattern,String text,int wanted){
        Matcher m=pattern.matcher(text);
        while(m.find())if(Integer.parseInt(m.group(m.group(1)==null?2:1))!=wanted)return true;
        return false;
    }
    static boolean mismatch(String text,int season,int episode){
        if(text==null||text.isEmpty())return false;
        if(MULTI.matcher(text).find())return true;
        String t=Library.normalize(text);
        Matcher m=PAIRS.matcher(t);
        boolean matched=false;
        while(m.find()){
            matched=true;
            int i=1;while(m.group(i)==null)i+=2;
            int s=Integer.parseInt(m.group(i)),e=Integer.parseInt(m.group(i+1));
            if(i==3&&s>=240&&e>=120)continue;
            if(s!=season||e!=episode)return true;
        }
        if(matched)t=m.replaceAll(" ");
        return disagrees(EPISODE,t,episode)||disagrees(SEASON,t,season);
    }
    static boolean wrongPath(String url,PlayPlan plan){
        if(!plan.film.series)return false;
        try{return mismatch(java.net.URI.create(url).getPath(),plan.season,plan.number);}
        catch(Exception malformed){return true;}
    }
    static boolean badLabel(String label,Library.Film film){
        if(label==null||label.isEmpty())return false;
        String t=" "+Library.normalize(label)+" ";
        for(String s:new String[]{film.normalizedTitle,film.normalizedOriginal}){
            if(s!=null&&!s.isEmpty())t=t.replace(" "+s+" "," ");
        }
        return extra(t)||Trust.unwanted(t);
    }
    static boolean reject(String title,PlayPlan plan){
        if(title==null||title.isEmpty())return false;
        if(badLabel(title,plan.film))return true;
        return plan.film.series&&mismatch(title,plan.season,plan.number);
    }
    static boolean tooShort(PlayPlan p,long seconds){
        if(seconds<=0||p.film.personal)return false;
        int minutes=p.row.minutes>0?p.row.minutes:p.film.minutes;
        if(p.row.minutes==0&&p.film.series&&p.part>=0&&p.film.parts.size()>1&&
            !p.film.parts.get(p.part).has("ep"))minutes/=p.film.parts.size();
        if(minutes<6){
            if(minutes>0||p.idx>=0||p.film.id.startsWith("channel-"))return false;
            return seconds<(p.film.series?150:240);
        }
        // Allow differing episode lengths, credits, broadcast edits and double episodes.
        return seconds<minutes*(p.film.series?26L:39L);
    }
    static boolean suitable(PlayPlan p,Finder.Hit h){
        if(h.provider==0||h.provider==1&&!h.trustedChannel||Trust.unwanted(h.author)||h.seconds<=0||h.confidence<65||reject(h.name,p)||tooShort(p,h.seconds))return false;
        if(h.confidence>=90)return true;
        if(p.season>0)return true; // Finder already checked both numbers and the duration.
        int min=p.film.minutes;
        if(min>0&&Math.abs(h.seconds-min*60)>Math.max(300,min*6))return false;
        return (p.film.year>0&&(" "+Library.normalize(h.name)+" ").contains(" "+p.film.year+" "))||
            (min>=30&&Math.abs(h.seconds-min*60)<=min*4&&h.confidence>=73);
    }
    static boolean embeddable(Streams.Choice c){
        return c!=null&&("rt".equals(c.kind)||"vk".equals(c.kind)||"yt".equals(c.kind))&&!Feed.canonical(c).isEmpty();
    }
}
