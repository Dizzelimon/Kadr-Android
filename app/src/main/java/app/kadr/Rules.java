package app.kadr;
import java.net.URI;
import java.util.regex.*;
import java.util.Locale;

final class Rules {
    static final Pattern ID = Pattern.compile("[1-9][0-9]{0,8}");
    static final Pattern RAW = Pattern.compile("(?i)^(?:https://)?(?:(?:www|m)\\.)?kinopoisk\\.(?:ru|me)/(film|series)/([1-9][0-9]{0,8})/?(?:[?#][^\\s]*)?$");
    static final Pattern IMDB = Pattern.compile("tt[0-9]{5,10}");
    static boolean flicksLink(String raw){
        return raw!=null&&RAW.matcher(raw.trim()).matches()&&
            raw.trim().split("[?#]",2)[0].toLowerCase(Locale.ROOT).contains("kinopoisk.me/");
    }
    static String id(String entry,boolean series) {
        String raw=entry==null?"":entry.trim();
        if(ID.matcher(raw).matches())return raw;
        Matcher m=RAW.matcher(raw);
        if(!m.matches() || series!=m.group(1).equalsIgnoreCase("series"))return "";
        return m.group(2);
    }
    static String path(String kp,boolean series){
        if(!ID.matcher(kp).matches())throw new IllegalArgumentException();
        return (series?"/series/":"/film/")+kp+"/";
    }
    static String link(String kp,boolean series) { return "https://www.kinopoisk.me"+path(kp,series); }
    static boolean allow(String url,String kp,boolean series) {
        try {
            URI u=new URI(url);
            if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getRawUserInfo()!=null||u.getPort()!=-1)return false;
            String h=u.getHost().toLowerCase(Locale.ROOT);
            if(!h.equals("kinopoisk.me")&&!h.equals("www.kinopoisk.me")&&!h.equals("fbfind.online"))return false;
            String p=path(kp,series);
            if(h.equals("fbfind.online")&&"/watch".equals(u.getRawPath()))
                return ("id="+kp).equals(u.getRawQuery())&&u.getRawFragment()==null;
            return u.getRawQuery()==null && (p.equals(u.getRawPath())||p.substring(0,p.length()-1).equals(u.getRawPath()));
        }catch(Exception e){return false;}
    }
    static boolean validate(String address){
        try{
            URI u=new URI(address);
            if(!Offline.publicAddress(address)||address.length()>2000||!"https".equals(u.getScheme())||u.getHost()==null||u.getRawUserInfo()!=null||u.getPort()!=-1)return false;
            Streams.Choice c=Streams.convert(address,"",0);
            if(c!=null)return !"page".equals(c.kind);
            return u.getPath()!=null&&u.getPath().toLowerCase(Locale.ROOT).matches(".*[.](mp4|webm|mkv|m4v|mov|ogv|m3u8|mpd)");
        }catch(Exception ex){return false;}
    }
    static int studioScore(String label,String favorite) {
        if(favorite==null||favorite.isEmpty()||label==null)return 0;
        return label.toLowerCase(Locale.ROOT).contains(favorite.toLowerCase(Locale.ROOT))?5000:0;
    }
}
