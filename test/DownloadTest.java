package app.kadr;
import android.content.Context;
import android.app.DownloadManager;
import org.json.*;
import java.util.*;
public class DownloadTest {
 public static void main(String[]args)throws Exception{
  Context context=new Context();
  Library library=new Library(context);
  Downloads d=new Downloads(context);
  DownloadManager manager=context.getSystemService(DownloadManager.class);
  int files=0,series=0;Set<String> unique=new HashSet<>();
  for(Library.Film f:library.playable()){
   if(f.series&&f.episodes.stream().anyMatch(d::canDownload))series++;
   for(Library.Episode e:f.episodes)if(d.canDownload(e)){files++;unique.add(e.url);}
  }
  assert series==4&&files>=335&&unique.size()>=327;
  Library.Film f=library.find("caminandes");
  assert d.entries(f).size()==1;
  for(Library.Episode e:f.episodes)if(d.canDownload(e))assert d.start(f,e);
  Downloads restored=new Downloads(context);
  assert restored.wifi()&&restored.entries(f).size()==3;
  Library.Episode one=f.episodes.get(1),two=f.episodes.get(2);
  assert !d.start(f,one)&&manager.jobs.size()==2;
  long id=d.state(f,one).id;
  assert manager.requests.get(id).transport==2&&manager.requests.get(id).file.endsWith(".webm");
  assert d.localUri(f,one)==null;
  manager.jobs.put(id,new long[]{id,2,50,100});
  assert d.cached(d.snapshot(),f,one).percent()==50;
  manager.jobs.put(id,new long[]{id,8,100,100});
  assert d.localUri(f,one).toString().equals("content://downloads/"+id);
  long second=d.state(f,two).id;
  manager.jobs.get(second)[1]=16;
  assert d.state(f,two).failed();d.wifi(false);assert restored.start(f,two);
  assert !manager.jobs.containsKey(second)&&manager.jobs.size()==2&&manager.requests.get(d.state(f,two).id).transport==3;
  assert !d.canDownload(new Library.Episode(new JSONObject().put("url","https://example.org/stream.m3u8")));
  for(Library.Episode e:f.episodes)if(d.canDownload(e))d.remove(f,e);
  assert manager.jobs.isEmpty()&&restored.entries(f).size()==1;
  Playlists.Batch batch=Playlists.parse("[{\"title\":\"Drama\",\"episodes\":[{\"url\":\"https://example.org/1.mp4\",\"season\":1},{\"url\":\"https://example.org/2.mp4\",\"season\":2}]}]".getBytes("UTF-8"));
  Library.Film show=new Library.Film(batch.rows.getJSONObject(0),true);
  assert show.episodes.get(1).season==2;
  System.out.println("Mock Android queue passed · "+series+" series · "+files+" direct entries · "+unique.size()+" unique links · retry, remove, offline playback URI, Wi-Fi and season import OK");
 }
}
