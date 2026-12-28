package app.kadr;

import android.content.SharedPreferences;
import java.util.*;

/** Registry of known players. Keep existing opt-outs when upgrading an existing profile. */
enum ServiceRegistry {
    YOUTUBE("yt","YouTube","provider0",0,"Карточки киностудий и личные ссылки. Публичный поиск не используется."),
    RUTUBE("rt","RUTUBE","provider1",1,"Автозапуск после сверки канала, выпуска и длительности."),
    ARCHIVE("ia","Internet Archive","provider2",2,"Прямые видеофайлы из архива."),
    VK("vk","VK Видео","provider3",3,"Непроверенные публикации доступны только вручную."),
    VOST("vost","AnimeVost","vost86",-1,"Русская озвучка. Для поиска отправляется название или номер релиза."),
    LIBRIA("libria","AniLibria","libria83",-1,"Озвучки аниме по номеру релиза или названию."),
    ANIX("kodik","Anixart","anix86",-1,"Студии и серии по названию или номеру релиза. Встроенный плеер Kodik."),
    COMMONS("commons","Викисклад","archive84",-1,"Полные версии фильмов из каталога."),
    CUSTOM("lists","Мои провайдеры","lists88",-1,"Подключённые списки JSON и M3U, собственные провайдеры HTTPS.");

    final String key,label,enabledKey,hint;
    final int index;
    static final int AUTO=0, MANUAL=1, OFF=2;
    ServiceRegistry(String key,String label,String enabledKey,int index,String hint){
        this.key=key;this.label=label;this.enabledKey=enabledKey;this.index=index;this.hint=hint;
    }
    boolean enabled(SharedPreferences p){return p.getBoolean(enabledKey,true);}
    int mode(SharedPreferences p){return !enabled(p)?OFF:p.getBoolean("manual88."+key,false)?MANUAL:AUTO;}
    void mode(SharedPreferences p,int mode){
        p.edit().putBoolean(enabledKey,mode!=OFF).putBoolean("manual88."+key,mode==MANUAL).apply();
    }
    /** Only issue requests for services applicable to this specific release. */
    boolean covers(PlayPlan p){
        if(!enabled(p.prefs)||p.film.personal)return false;
        switch(this){
            case VOST:case ANIX:return Anime.eligible(p);
            case LIBRIA:return Libria.eligible(p);
            case COMMONS:return !p.film.series;
            default:return true;
        }
    }
    static int mask(SharedPreferences p){
        int n=0;
        for(ServiceRegistry service:values())if(service.index>=0&&service.enabled(p))n|=1<<service.index;
        return n;
    }
    static ServiceRegistry find(String url,Streams.Choice c){
        if(c!=null){
            switch(c.kind){
                case "rt":return RUTUBE;
                case "yt":return YOUTUBE;
                case "vk":return VK;
                case "ia":return ARCHIVE;
                case "kodik":return ANIX;
            }
        }
        if(Anime.vost(url))return VOST;
        if(Anime.libria(url))return LIBRIA;
        if(Anime.kodik(url))return ANIX;
        if(url.startsWith(FilmArchive.CDN))return COMMONS;
        if(url.startsWith("https://archive.org/download/"))return ARCHIVE;
        return null;
    }
    static String healthKey(PlayPlan.Pick pick){
        if(pick==null||pick.score>=7500)return "";
        ServiceRegistry service=find(pick.url,pick.embed);
        return service==null?"":service.key;
    }
    // This identity lives for one launch only. Private URLs are never stored as service names.
    static String family(String url){
        if(Anime.kodik(url))return ANIX.key;
        if(Anime.vost(url))return VOST.key;
        if(Anime.libria(url))return LIBRIA.key;
        try{
            java.net.URI u=java.net.URI.create(url);
            String host=u.getHost();
            return host==null?"":host.toLowerCase(Locale.ROOT);
        }catch(IllegalArgumentException ex){return "";}
    }
    static boolean serviceFailure(Throwable failure){
        // A missing file, rights restriction, unsupported codec or invalid upload
        // does not imply a provider outage. Require positive network evidence.
        for(int i=0;i<10&&failure!=null;i++,failure=failure.getCause()){
            if(failure instanceof java.net.SocketTimeoutException||
               failure instanceof java.net.ConnectException||failure instanceof java.net.UnknownHostException)return true;
        }
        return false;
    }
}
