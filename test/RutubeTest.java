package app.kadr;

import android.content.Context;
import java.nio.file.*;
import java.util.*;
import org.json.*;

public final class RutubeTest {
    static final String id="ee5e91ee90377d6029163fce6d3574ea";
    static final String canonical="https://rutube.ru/play/embed/"+id;
    static String file(String filename)throws Exception{
        return new String(Files.readAllBytes(Paths.get(System.getenv("RT_SAMPLES"),filename+".json")),"UTF-8");
    }
    static void samples(Library library)throws Exception{
        if(System.getenv("RT_SAMPLES")==null)return;
        int confirmed=0,review=0,drop=0;
        for(String key:new String[]{"kp-32898","kp-41519","kp-84830","tv-169","tv-618","tv-431","tv-2993","mf-cb55172f88","studio-c532e21c590d9ef6f"}){
            Library.Film f=library.find(key);
            PlayPlan p=new PlayPlan(library,f,f.series?10001:0,null);
            int start=confirmed;
            for(PlayPlan.Pick pick:p.choices){
                if(pick.embed==null||!pick.embed.kind.equals("rt"))continue;
                String code=pick.url.substring(pick.url.lastIndexOf('/')+1);
                JSONObject video=new JSONObject(file(code));
                RutubeGate.Verdict v=RutubeGate.decide(p,code,video);
                if(v==RutubeGate.Verdict.AUTO){confirmed++;p.approveRt(pick.url);}
                else if(v==RutubeGate.Verdict.MANUAL)review++;
                else drop++;
                System.out.println(key+" "+code.substring(0,6)+" "+v);
            }
            if(key.equals("kp-32898")||key.equals("tv-169"))assert p.next(Collections.emptySet())<0:key;
            else assert confirmed>start:key;
        }
        int total=0,manual=0,automatic=0,suspect=0;
        int k=0;
        for(String key:new String[]{"kp-84830","tv-169","tv-2993","tv-4201","kp-389","world-9"}){
            String raw=file("q-"+k++);
            Library.Film f=library.find(key);
            assert f!=null:key;
            PlayPlan p=new PlayPlan(library,f,f.series?10001:0,null);
            JSONArray results=new JSONObject(raw).getJSONArray("results");
            total+=results.length();
            for(int i=0;i<results.length();i++){
                JSONObject item=results.optJSONObject(i);
                if(item!=null&&Trust.reject(item,p.film.title))suspect++;
            }
            for(Finder.Hit h:Finder.parse(1,raw,f.title,f.year,f.minutes,p.season,p.number,true)){
                if(Program.suitable(p,h)&&library.accept(h,true)){
                    automatic++;System.out.println("Auto "+h.name+" by "+h.author);
                    assert !Trust.unwanted(h.name)&&!Trust.unwanted(h.author)&&h.trustedChannel;
                }else manual++;
            }
        }
        assert automatic>=1;
        System.out.println("RUTUBE snapshots. Auto "+confirmed+" review "+review+" drop "+drop+
            ", search results "+total+" flagged "+suspect+" eligible "+automatic+" ineligible finalists "+manual);
    }
    public static void main(String[] args)throws Exception{
        Library l=new Library(new Context());
        samples(l);
        PlayPlan p=new PlayPlan(l,l.find("kp-84830"),0,null);
        Set<String> failed=Collections.emptySet();
        assert p.next(failed)<0;
        JSONObject clean=new JSONObject().put("id",id).put("title","Жмурки (фильм, 2005)").put("duration",6319)
            .put("author",new JSONObject().put("id",82562692).put("name","СТВ"))
            .put("category",new JSONObject().put("name","Фильмы")).put("is_official",true);
        assert RutubeGate.decide(p,id,clean)==RutubeGate.Verdict.AUTO;
        JSONObject copy=new JSONObject(clean.toString());
        copy.getJSONObject("author").put("id",112233);
        assert RutubeGate.decide(p,id,copy)==RutubeGate.Verdict.MANUAL;
        assert RutubeGate.searchMatch(clean,"Жмурки",2005,106,0,0);
        assert !RutubeGate.searchMatch(copy,"Жмурки",2005,106,0,0);
        for(String flag:new String[]{"is_blocked","is_removed","is_allowed_embedding"}){
            JSONObject bad=new JSONObject(clean.toString()).put(flag,!"is_allowed_embedding".equals(flag));
            assert RutubeGate.decide(p,id,bad)==RutubeGate.Verdict.DROP;
            assert !RutubeGate.searchMatch(bad,"Жмурки",2005,106,0,0);
        }
        assert RutubeGate.decide(p,id,new JSONObject(clean.toString()).put("is_official","true"))==RutubeGate.Verdict.MANUAL;
        JSONObject reaction=new JSONObject(clean.toString());
        reaction.getJSONObject("author").put("name","Реакция на сериал");
        assert RutubeGate.decide(p,id,reaction)==RutubeGate.Verdict.DROP;
        assert !RutubeGate.searchMatch(reaction,"Жмурки",2005,106,0,0);
        assert RutubeGate.decide(p,id,new JSONObject(clean.toString()).put("duration",9100))!=RutubeGate.Verdict.AUTO;
        assert RutubeGate.decide(p,id,new JSONObject(clean.toString()).put("title","Жмурки 2021"))==RutubeGate.Verdict.DROP;
        for(String marker:new String[]{"р е а к ц и я", "РEАКЦИЯ", "r e a c t i o n","стрим по фильму","Watch Party","реакция на фильм"}){
            for(String field:new String[]{"description","channel","feed_name","title"}){
                JSONObject bad=new JSONObject(clean.toString()).put(field,"Жмурки (2005) "+marker);
                assert RutubeGate.decide(p,id,bad)==RutubeGate.Verdict.DROP:field+" "+marker;
            }
        }
        JSONObject wrong=new JSONObject(clean.toString()).put("id","another");
        assert RutubeGate.decide(p,id,wrong)!=RutubeGate.Verdict.AUTO;
        Studio.check(p,Collections.singletonList(canonical),2,false,u->{throw new java.io.IOException();}).merge(p);
        assert p.next(failed)<0;
        Studio.check(p,Collections.singletonList(canonical),2,false,u->clean.toString()).merge(p);
        assert p.next(failed)>=0;
        PlayPlan.Pick accepted=p.choices.get(p.next(failed));
        p.successful(accepted);
        p.hide(accepted,61400,6400000);
        assert p.choices.isEmpty()&&l.blocked(accepted.embed)&&!p.remembered(accepted.url);
        assert l.position(p.film,p.row)==61400;
        PlayPlan again=new PlayPlan(l,p.film,0,null);
        new Studio().merge(again);
        again.offer(Streams.convert("https://rutube.ru/video/"+id+"/","СТВ",10000),0);
        assert again.choices.isEmpty();
        l.restoreSources();
        assert !l.blocked(accepted.embed);
        assert new PlayPlan(l,p.film,0,canonical).next(failed)>=0;
        PlayPlan series=new PlayPlan(l,l.find("tv-2993"),10001,null);
        JSONObject ep=new JSONObject(clean.toString()).put("title","Очень странные дела 1 сезон 2 серия").put("duration",3600);
        assert RutubeGate.decide(series,id,ep)==RutubeGate.Verdict.DROP;
        ep.put("title","Очень странные дела 1 сезон 1 серия").put("episode",3);
        assert RutubeGate.decide(series,id,ep)==RutubeGate.Verdict.DROP;
        assert !RutubeGate.searchMatch(ep,"Очень странные дела",2016,65,1,1);
        ep.put("episode",1).put("duration",2853);
        assert RutubeGate.searchMatch(ep,"Очень странные дела",2016,65,1,1);
        ep.put("title","ОЧЕНЬ СТРАННЫЕ ДЕЛА 1 сезон 1 серия реакция").put("duration",2284);
        assert RutubeGate.decide(series,id,ep)==RutubeGate.Verdict.DROP;
        p=new PlayPlan(l,p.film,0,null);
        JSONObject fake=new JSONObject(clean.toString()).put("description","Моя реакция на фильм");
        Studio.check(p,Collections.singletonList(canonical),2,false,u->fake.toString()).merge(p);
        assert p.choices.isEmpty()&&p.excluded.contains(canonical);
        System.out.println("Alpha 5 OK. RUTUBE evidence, metadata mismatch, reaction, timeout, hidden source, resume, reset, manual link, exact episode");
    }
}
