package android.app;
import android.net.Uri;
import android.database.Cursor;
import android.content.Context;
import java.util.*;
public class DownloadManager {
 public static final int STATUS_PAUSED=4,STATUS_FAILED=16,STATUS_SUCCESSFUL=8;
 public static final String COLUMN_ID="0",COLUMN_STATUS="1",COLUMN_BYTES_DOWNLOADED_SO_FAR="2",COLUMN_TOTAL_SIZE_BYTES="3",COLUMN_LOCAL_URI="4",COLUMN_MEDIA_TYPE="5";
 public Map<Long,long[]> jobs=new HashMap<>(); public Map<Long,Request> requests=new HashMap<>();
 private long seq;
 public static class Request {
  public static final int NETWORK_WIFI=2,NETWORK_MOBILE=1,VISIBILITY_VISIBLE_NOTIFY_COMPLETED=1;
  public int transport;public String file;
  public Request(Uri uri){}
  public Request setTitle(String title){return this;}
  public Request setDescription(String text){return this;}
  public Request setAllowedOverRoaming(boolean b){return this;}
  public Request setAllowedNetworkTypes(int n){transport=n;return this;}
  public Request setNotificationVisibility(int n){return this;}
  public Request setDestinationInExternalFilesDir(Context c,String d,String name){file=name;return this;}
 }
 public static class Query {
  long id=-1;
  public Query setFilterById(long n){id=n;return this;}
 }
 public long enqueue(Request r){long n=++seq;requests.put(n,r);jobs.put(n,new long[]{n,1,0,-1});return n;}
 public int remove(long id){jobs.remove(id);requests.remove(id);return 1;}
 public Cursor query(Query q){
  List<long[]> list=new ArrayList<>();
  for(long[] state:jobs.values())if(q.id<0||q.id==state[0])list.add(state);
  return new Cursor(list);
 }
 public Uri getUriForDownloadedFile(long n){return jobs.get(n)[1]==STATUS_SUCCESSFUL?Uri.parse("content://downloads/"+n):null;}
}
