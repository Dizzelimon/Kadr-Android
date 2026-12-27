package app.kadr;
import java.util.*;
import java.nio.file.*;
import android.content.Context;

public final class StudioTest {
    static String file(String f)throws Exception{return new String(Files.readAllBytes(Paths.get(f)),"UTF-8");}
    static String tab(String url){return "<div class='tab' data-tab-src='"+url+"'></div>";}
    static String group(String key,String url){return "<div class='modal-video-player__tabs'"+key+">"+tab(url)+"</div>";}
    public static void main(String[] args)throws Exception{
        Library l=new Library(new Context());
        PlayPlan p=new PlayPlan(l,l.find("mf-a7d767ed15"),0,null);
        String old="de108b940b59e5e9d361077328ca9201",fresh="495d066ddad79728924c601b6dadad9d";
        String base="https://rutube.ru/play/embed/",watch=base+fresh,link=base+old;
        String html=("<div id='modal-trailer-1'>"+group("",link)+"</div><div id='modal-movie-1'><div class='modal-video-player__title h-5'>"+p.film.title+"</div>"+group("",watch)+"</div>").replace((char)39,(char)34);
        assert Studio.links(html,p,15).equals(Collections.singletonList(watch));
        assert Studio.links(html,p,1).isEmpty();
        assert Studio.links(html.replace(p.film.title,"Другое кино"),p,15).isEmpty();
        Studio result=Studio.check(p,Collections.singletonList(link),15,true,u->u.contains(old)?"{'id':'"+old+"','is_hidden':true}":html);
        result.merge(p);
        assert result.failed.contains(link)&&p.choices.get(0).url.equals(watch);
        assert Studio.unusable(p,old,"{'id':'"+old+"','duration':80,'title':'Трейлер'}");
        assert !Studio.unusable(p,old,"{'id':'"+fresh+"','is_deleted':true}");
        Studio unknown=Studio.check(p,Collections.singletonList(link),2,false,u->"<html>Access Blocked</html>");
        assert unknown.failed.isEmpty();
        PlayPlan part=new PlayPlan(l,l.find("mf-b7cc12d5b3"),10002,null);
        assert part.part==1&&part.number==2&&part.film.series;
        String multi=("<div id='modal-movie-season-1'><div class='modal-video-player__title h-5'>"+part.film.title+"</div>"+group(" data-value='episode1'",link)+group(" data-value='episode2'",watch)+"</div>").replace((char)39,(char)34);
        assert Studio.links(multi,part,15).equals(Collections.singletonList(watch));
        assert Studio.links(multi.replace("episode2","episode3"),part,15).isEmpty();
        if(System.getenv("STUDIO_SAMPLES")!=null){
            String dir=System.getenv("STUDIO_SAMPLES")+"/";
            if(Files.exists(Paths.get(dir+old+".json")))assert Studio.unusable(p,old,file(dir+old+".json"));
            else System.out.println("SKIP: old RUTUBE metadata unavailable");
            if(Files.exists(Paths.get(dir+"fresh.json")))assert !Studio.unusable(p,fresh,file(dir+"fresh.json"));
            else System.out.println("SKIP: refreshed RUTUBE metadata unavailable");
            assert Studio.links(file(dir+"mos.html"),p,15).contains(watch+"/");
            for(String line:Files.readAllLines(Paths.get(dir+"moslist"))){
                String id=line.split(" ")[0];Library.Film f=l.find(id);
                for(int n=1;n<=Math.max(1,f.parts.size());n++){
                    PlayPlan plan=new PlayPlan(l,f,f.series?10000+n:0,null);
                    List<String> urls=Studio.links(file(dir+id+".html"),plan,15);
                    System.out.println(f.title+" "+n+" choices "+urls.size());
                    assert !urls.isEmpty():id;
                    if(id.equals("mf-b7cc12d5b3")&&n==2)assert urls.toString().contains("45fd0c7752add6e3cad61521a8869dac")&&!urls.toString().contains("9b8a20607f7a35bde58aaf51fd9d8348");
                }
            }
        }
        System.out.println("Studio: exact title, film only, matching part, hidden, stale and trailer checks passed");
    }
}
