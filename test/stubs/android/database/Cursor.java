package android.database;
public class Cursor implements AutoCloseable {
 private final java.util.List<long[]> rows;private int index=-1;
 public Cursor(java.util.List<long[]> data){rows=data;}
 public void close(){}
 public boolean moveToFirst(){index=-1;return moveToNext();}
 public boolean moveToNext(){return ++index<rows.size();}
 public int getColumnIndexOrThrow(String column){return Integer.parseInt(column);}
 public long getLong(int i){return rows.get(index)[i];}
 public int getInt(int i){return (int)getLong(i);}
 public String getString(int i){return null;}
}
