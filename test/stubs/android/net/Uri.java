package android.net;
public final class Uri {
 private final java.net.URI uri;
 private Uri(String s){uri=java.net.URI.create(s);}
 public static Uri parse(String s){return new Uri(s);}
 public static Uri fromFile(java.io.File f){return parse(f.toURI().toString());}
 public String getScheme(){return uri.getScheme();}
 public String getPath(){return uri.getPath();}
 public String toString(){return uri.toString();}
}
