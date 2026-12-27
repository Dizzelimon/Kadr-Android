package android.content;
public class SharedPreferences {
 private final java.util.Map<String,Object> map=new java.util.HashMap<>();
 public boolean contains(String k){return map.containsKey(k);}
 public java.util.Map<String,?> getAll(){return new java.util.HashMap<>(map);}
 public int getInt(String k,int fallback){return (int)map.getOrDefault(k,fallback);}
 public String getString(String k,String fallback){return (String)map.getOrDefault(k,fallback);}
 public float getFloat(String k,float fallback){return (float)map.getOrDefault(k,fallback);}
 public boolean getBoolean(String k,boolean fallback){return (boolean)map.getOrDefault(k,fallback);}
 public long getLong(String k,long fallback){return (long)map.getOrDefault(k,fallback);}
 public Editor edit(){return new Editor();}
 public class Editor {
  public Editor putString(String k,String s){map.put(k,s);return this;}
  public Editor putInt(String k,int s){map.put(k,s);return this;}
  public Editor putLong(String k,long s){map.put(k,s);return this;}
  public Editor putFloat(String k,float s){map.put(k,s);return this;}
  public Editor putBoolean(String k,boolean s){map.put(k,s);return this;}
  public Editor remove(String k){map.remove(k);return this;}
  public void apply(){}
  public boolean commit(){return true;}
 }
}
