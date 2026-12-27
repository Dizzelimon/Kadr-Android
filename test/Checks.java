package app.kadr;
import java.nio.charset.StandardCharsets;
import org.json.*;

public final class Checks {
    static void check(boolean ok) {if(!ok)throw new AssertionError();}
    static Playlists.Batch read(String s)throws Exception{return Playlists.parse(s.getBytes(StandardCharsets.UTF_8));}
    public static void main(String[]args)throws Exception{
        String[] tracks={null,"eng","rus","und"};
        check(AudioChoice.best(tracks,-1)==2);
        check(AudioChoice.best(tracks,1)==1);
        check(AudioChoice.best(tracks,0)==2);
        check(AudioChoice.best(tracks,99)==2);
        check(AudioChoice.best(new String[]{"eng","und",null},-1)==-1);
        check(AudioChoice.russian("RU-ru")&&AudioChoice.russian("rus_RU")&&!AudioChoice.russian("run"));
        check(AudioChoice.name("eng").equals("Английский"));
        Playlists.Batch m=read("\uFEFF#EXTM3U\r\n#EXTINF:-1 group-title=\"Семья\",Мультфильм\r\nhttps://media.example/movie.mp4\r\nhttps://media.example/movie.mp4\nhttp://bad\nfile:///etc/test\nhttps://youtu.be/test");
        check(m.skipped==3 && m.rows.length()==2);
        check(m.rows.getJSONObject(0).getString("title").equals("Мультфильм"));
        check(m.rows.getJSONObject(1).has("official"));
        check(read("Кино\thttps://example.com/films.m3u8").rows.getJSONObject(0).has("episodes"));
        check(!Playlists.valid("https://user:pass@example.org"));
        check(!Playlists.website("https://notyoutube.com/test.mp4"));
        for(String u:new String[]{"https://ok.ru/video/1","https://rutube.ru/video/1","https://m.youtube.com/watch?v=x","https://yandex.ru/video/","https://vkvideo.ru/a"})
            check(Playlists.website(u));
        Playlists.Batch b=read("{\"items\":[{\"title\":\"Сериал\",\"ru\":true,\"episodes\":[{\"name\":\"Начало\",\"url\":\"https://a.ru/1.mp4\"},{\"name\":\"Конец\",\"url\":\"https://a.ru/2.mp4\"},{\"url\":\"content://bad\"}]}]}");
        check(b.rows.length()==1 && b.clips==2 && b.skipped==1 && b.rows.getJSONObject(0).getBoolean("ru"));
        for(String bad:new String[]{"#EXTM3U\n#EXT-X-VERSION:3\nhttps://example.org/fragment.ts","invalid","[]","file:///x","javascript:alert()"}){
            try{read(bad);throw new AssertionError();}catch(Exception expected){}
        }
        System.out.println("Audio selection, playlist and URL checks passed");
    }
}
