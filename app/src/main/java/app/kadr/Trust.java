package app.kadr;
import java.util.regex.*;
import org.json.*;

/** Conservative metadata matching. These are points for ranking, not a probability. */
final class Trust {
    private static final Pattern BAD=Pattern.compile(
        "(?:^| )(?:реакц|реакш|реакці|реакцi|р[еe][аa][кk][цc]|реа кц|ре акц|реакт на|реагує|reakci|reakts|reaksh|reakt|reactions?|reaccion|рекап|рекапчик|кинообзор|кинопересказ|пересмотр с|смотрят |смотрел впервые|глянул впервые|посмотрел впервые|заценим |оценил |со стрима|на стриме|под пиво|прямои эфир|первое знакомство с |my first watch|live react|watch party|watch together|we watch|i watch|first watch|blind reaction|re action|r e a c t|video response|reacts to|watchalong|first viewing of|movie discussion|movie breakdown|reaction highlights|movie commentary|film analysis|ending explained|in [0-9]+ minutes|full review)|"+
        "р е а к ц и|реактить|чел смотрит|знакомство с фильмом|запись стрима|смотрим кино|мой первыи просмотр|смотрит фильм|реакци|реагиру|реакт(?: |ы|им|ор)|реакш|стример|реакц|фан монтаж|реакцияблогера|перв(?:ыи|ого) (?:раз |просмотр)|смотр(?:ю|им|ит|ят) (?:впервые|вместе|с вами|кино|фильм|сериал|с подписчиками)|впервые (?:смотр|увид)|совместныи просмотр|заценил|комментир|фильм за [0-9]+|пересказ|пересказыва|кратк.{1,3} (?:сюжет|содержани)|разбор|разбираем|обзор|мнение о|разъяснен|объяснен|концовк|киногрех|киноляп|теори[ия]|рецензи|пасхалк|впечатлени|видеоэссе| смотрим | смотрю | смотрит |подкаст|интервью|треилер|тизер|нарезк|отрывок|фрагмент|лучш.{0,3} момент|как снимал|фильм о фильме|саундтрек|прохожден|летспле|аудиокниг|аудиофильм|все серии|все части|без перевод|на англииском|субтитр|стрим |песен|песни из|за кадром|фанатскии монтаж|дневник съемок|кратко|обсуждаем|споилер|реакшн|реакцыя|реакцияна|реакты| смотримвместе|смотрювпервые|кинорекап|react(?:ion|s |ing|or| )|first ?time ?watch|blind watch|reacting|first viewing|reaction mashup|watch ?along|watching for the first|watch with me|commentary|commentaries|movie review|recap|explained|explains|breakdown|behind the scenes|trailer|teaser|best scenes|deleted scenes|video essay|highlights|uploading clips|summary|podcast|gameplay|cinemasins|spoiler|fan edit| ost | clips? | review | shorts? | reacts? ");
    private static final Pattern DESC=Pattern.compile("смотрите мою реакц|реакц.{1,12}на сери|реакц.{1,12}на фильм|мои реакции|watch party|watch together|react to|first time watch|first viewing|watching for the first time|моя реакц|смотрю этот фильм впервые|совместныи просмотр с|нарезка со стрима|запись со стрима|смотри со мнои|моя первая реакция|first time seeing|full length reaction|наша реакц|полная реакц|полную реакц|реакция на |реагирую на|реакции на|смотрим вместе|смотрю впервые|первый раз смотрю|делаю обзоры|пересказ фильма|обзор фильма|реакцию на|movie reaction|full reaction|my reaction|watch along|реакции без|first time watching|reaction to|watchalong|reaction video|reacting to|our reaction|support my reaction|film review|movie review|movie recap");
    private static final Pattern STUDIO=Pattern.compile("мосфильм|ленфильм|союзмультфильм|киностудия|кинокомпания|all media|классика кино|одесская киностудия|mosfilm|стар медиа|star media");
    // Check isolated obfuscated words without folding look-alike letters in the film title itself.
    private static final Pattern REACTION=Pattern.compile(
        "(?:^| )(?:[рp] *[еe] *[аa] *[кk] *[цc] *[иiі]|[рp] *[еe] *[аa] *[кk] *ш|r *e *a *c *t *(?:s|i *o *n)|"+
        "реакц[иіi]|реакшн|смотрим с|смотрим на стриме|разбираю фильм|фильм с комментариями|стрим по фильму|"+
        "кино с блогером|смотрим сериал с|первое впечатление от|первичныи просмотр|смотрим на твиче|реакшен|реакшон|реакшэн|реакция стримера|разбор серии|видео реак|совместныи стрим|вместе со стримером|реактер|летс вотч|посмотрели впервые|смотрю с чатом|смотрим с чатом|комментарии стримера|запись трансляции|мои фулл просмотр|watching for the very first time|re watch with me|кино с моими комментариями|версия с реакц|разбор концовки|реагирует на|стример смотрит|смотрит со зрителями|смотрим со зрителями|просмотр с чатом|смотрим и обсуждаем|кинореакц|реакция блогера|первыи просмотр со|первое знакомство с фильмом|full movie commentary|trailer breakdown|movie explained|ending explained|reaction mashup|watch with me|movie reactor|reacts? to|watch through|react channel|film reaction|reacting to|live commentary|reaction cam)");
    static boolean unwanted(String value){
        String text=" "+Library.normalize(value)+" ";
        return BAD.matcher(text).find()||REACTION.matcher(text).find();
    }
    static boolean reject(JSONObject v,String title){
        String name=" "+Library.normalize(v.optString("title",""))+" ";
        String key=Library.normalize(title);
        if(!key.isEmpty()&&!key.matches("реакция|реакции|обзор|реакт|реакция на|треилер|reaction|review|recap"))name=name.replace(" "+key+" "," ");
        String by=v.optString("feed_name","");
        String desc=Library.normalize(Finder.trim(v.optString("description",""),2500));
        JSONObject owner=v.optJSONObject("author");
        String author=owner!=null?owner.optString("name",""):v.optString("author","");
        return BAD.matcher(name).find()||REACTION.matcher(name).find()||unwanted(by)||unwanted(author)||unwanted(v.optString("channel",""))||
            DESC.matcher(desc).find()||REACTION.matcher(desc).find()||v.optBoolean("is_deleted")||v.optBoolean("is_hidden")||
            v.optBoolean("is_reaction")||v.optBoolean("is_trailer")||v.optBoolean("is_preview")||
            v.optBoolean("is_paid")||v.optBoolean("is_locked")||v.optBoolean("is_livestream")||v.optBoolean("is_audio")||v.optBoolean("is_short");
    }
    static int confidence(JSONObject v,String key,int year,int minutes,int season,boolean exact){
        String name=" "+Library.normalize(v.optString("title"))+" ";
        int duration=v.optInt("duration");
        boolean known=STUDIO.matcher(Library.normalize(v.optString("feed_name"))).find()||v.optBoolean("is_official");
        boolean yearOk=year>0&&name.contains(" "+year+" ");
        boolean close=minutes>0&&duration>0&&Math.abs(duration-minutes*60)<=Math.max(150,minutes*6);
        int n=50;
        if(name.startsWith(" "+key+" ")||name.startsWith(" фильм "+key+" "))n+=6;
        if(name.contains(" полныи фильм ")||name.contains(" фильм целиком ")||name.contains(" full movie "))n+=6;
        if(name.contains(" русском ")||name.contains(" дубляж ")||name.contains(" озвучка "))n+=4;
        if(known)n+=10;
        if(exact)n+=yearOk||season>0?19:0;
        if(close)n+=18;
        else if(duration>0&&minutes>0)n-=season>0?3:8;
        else if(duration>=3600)n+=4;
        if(!exact||!close||(!yearOk&&season==0&&!known))n=Math.min(n,89);
        return Math.min(100,n);
    }
    static String label(int n){return n+(n>=90?" · точное совпадение":n>=70?" · запасной":" · проверь вручную");}
}
