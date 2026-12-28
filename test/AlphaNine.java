package app.kadr;

import android.content.Context;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public final class AlphaNine {
    static void clock(){
        PlaybackHealth.Progress sample=new PlaybackHealth.Progress();
        assert !sample.stalled(100,3000,70,true,true);
        assert !sample.stalled(8700,8700,70,true,true);
        assert sample.stalled(9100,9000,70,true,true);
        assert !sample.stalled(13000,9000,70,false,true);
        assert !sample.stalled(23000,9200,71,true,true);
        assert !sample.stalled(31000,9500,72,true,true);
        assert !sample.stalled(39000,9500,72,true,true);
        assert !sample.stalled(45000,9500,72,true,false);
        assert sample.stalled(51000,9500,72,true,false);
        sample.reset();
        assert !sample.stalled(60000,30000,10,true,false);
        assert !sample.stalled(62000,5000,11,true,true); // Backward seek
        assert !sample.stalled(70000,5200,12,true,true);
        assert PlaybackHealth.deadline(35000,true)==8000;
        assert PlaybackHealth.deadline(35000,false)==35000;
        assert PlaybackHealth.deadline(6000,true)==6000;
        assert PlaybackHealth.DUB_WAIT<=1500;
        assert java.util.Arrays.equals(PlaybackHealth.range("bytes 50-74/75",50,50),new long[]{75,75});
        for(String invalid:new String[]{"bytes 1-4/10","bytes 0-5/5","bytes 0-9/10","bytes 0-2/*","bytes 0-99/999999999999999999999"})
            assert PlaybackHealth.range(invalid,0,5)==null;
        assert !PlaybackHealth.online("asset:video/movie.mp4");
        assert !PlaybackHealth.online("file:///video.mp4");
        assert !PlaybackHealth.online("content://downloads/1");
        assert PlaybackHealth.online("https://example.org/video.mp4");
        PlaybackHealth.BufferWindow parser=new PlaybackHealth.BufferWindow();
        parser.begin(100,false);parser.bytes(300000);
        assert parser.extend(18100,true)==47000;
        assert parser.extend(20000,true)==0;
        parser.bytes(300000);assert parser.extend(35100,false)==15000;
        assert parser.extend(65100,true)==0;
        for(int code:new int[]{502,503,504}){
            assert PlaybackHealth.retryServer(code,1,Collections.emptyMap());
            assert !PlaybackHealth.retryServer(code,2,Collections.emptyMap());
            assert !PlaybackHealth.retryServer(code,1,Collections.singletonMap("retry-AFTER",Collections.singletonList("60")));
        }
        for(int code:new int[]{401,403,404,410,429,500})assert !PlaybackHealth.retryServer(code,1,null);
    }
    static void lists(Library l)throws Exception{
        l.prefs.edit().putBoolean("network",false).apply();
        PlayPlan local=new PlayPlan(l,l.find("caminandes"),10001,null);
        PlayPlan.Pick offline=local.choices.get(local.next(Collections.emptySet()));
        assert offline.url.startsWith("asset:")&&!local.reserve(offline,Collections.emptySet());
        assert local.next(Collections.singleton(offline.url))==-1;
        l.prefs.edit().putBoolean("network",true).apply();
        PlayPlan p=new PlayPlan(l,l.find("caminandes"),10007,null);
        String raw="#EXTM3U\n#EXTINF:1440 tvg-id=\"caminandes\" season=\"1\" episode=\"7\" studio=\"Студия Б\" tvg-language=\"ru\" quality=\"720\",Серия 7\nhttps://video.example.org/1x07.mp4\n";
        String provider="https://video.example.org/playlist.m3u";
        List<ProviderHub.Entry> answer=ProviderHub.read(provider,"",p,u->raw);
        assert answer.size()==1:answer.size();
        ProviderHub.Entry entry=answer.get(0);
        assert entry.studio.equals("Студия Б")&&entry.quality.equals("720p")&&entry.ru;
        ProviderHub.merge(p,answer,true);
        assert p.availability(System.currentTimeMillis()).equals("Есть прямая ссылка");
        for(String bad:new String[]{raw.replace("Серия 7","Стример смотрит"),raw.replace("1x07","2x07"),
            raw.replace("Серия 7","Трейлер"),raw.replace("episode=\"7\"","ep=\"7\" ep=\"8\""),
            raw.replace("https:","http:"),raw.replace("Серия 7","Watch with me"),raw.replace("caminandes","other"),
            raw.replace("https:","#EXTVLCOPT:http-user-agent=fake\nhttps:")})
            assert ProviderHub.read(provider,"",p,u->bad).isEmpty():bad;
        try{SourceCatalog.parse("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=40000");throw new AssertionError();}
        catch(JSONException expected){}
        CountDownLatch first=new CountDownLatch(1);
        List<String> order=new ArrayList<>();
        String urls="https://slow.example.org/list\nhttps://fast.example.org/list";
        List<ProviderHub.Entry> both=ProviderHub.collect(urls,new String[]{"",""},p,u->{
            if(u.contains("slow")){
                if(!first.await(2,TimeUnit.SECONDS))throw new IllegalStateException();
                return raw.replace("video.example","second.example");
            }
            return raw;
        },group->{order.add(group.get(0).url);first.countDown();});
        assert both.size()==2&&order.get(0).contains("video.example"):order;
        ProviderHub.merge(p,both,true);
        PlayPlan.Pick active=p.choices.get(0);
        assert p.reserve(active,Collections.emptySet());
        assert !p.reserve(active,Collections.singleton(p.choices.get(1).url));
        long now=System.currentTimeMillis();l.prefs.edit().putLong("played89:"+p.key,now).apply();
        assert p.availability(now+1).equals("Недавно воспроизводилось");
        assert !p.availability(now+86400000L).equals("Недавно воспроизводилось");
        assert !new PlayPlan(l,p.film,10008,null).availability(now).equals("Недавно воспроизводилось");
    }
    public static void main(String[] args)throws Exception{
        clock();Library l=new Library(new Context());lists(l);
        int matched=0;
        for(Library.Film f:l.films)if(Studio.mosfilm(l,f)!=null)matched++;
        assert matched>0;
        assert Studio.mosfilm(l,l.find("studio-7795c9716b06da1ab"))!=null;
        System.out.println("Alpha 9 PASS, early results, slow fallback, M3U, frozen frames, seek, pause, card status. Additional Mosfilm matches "+matched);
    }
}
