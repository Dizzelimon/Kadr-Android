package android.content;
public class Context {
 public static final int MODE_PRIVATE=0;
 private final java.util.Map<String,SharedPreferences> store=new java.util.HashMap<>();
 private final android.app.DownloadManager manager=new android.app.DownloadManager();
 public SharedPreferences getSharedPreferences(String key,int n){return store.computeIfAbsent(key,k->new SharedPreferences());}
 public java.io.File getFilesDir(){return new java.io.File(System.getProperty("java.io.tmpdir"),"kadr-test");}
 public java.io.File getCacheDir(){return getFilesDir();}
 public Context getAssets(){return this;}
 public Context getApplicationContext(){return this;}
 public <T> T getSystemService(Class<T> t){return t.cast(manager);}
 public java.io.File getExternalFilesDir(String d){return new java.io.File("/tmp/"+d);}
 public java.io.InputStream open(String path)throws Exception{return new java.io.FileInputStream("app/src/main/assets/"+path);}
}
