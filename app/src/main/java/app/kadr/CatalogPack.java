package app.kadr;

import android.content.*;
import org.json.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.security.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** Only versioned catalog metadata, no scripts, native code, HTML, or executable updates. */
final class CatalogPack {
    static final int BUILT_IN=700;
    static int version(Context c){
        return Math.max(BUILT_IN,Profiles.state(c).getInt("packVersion",BUILT_IN));
    }
    static File active(Context c){
        SharedPreferences p=Profiles.state(c);int v=version(c);
        if(v<=BUILT_IN||!p.getString("project","").equals(p.getString("packProject","-")))return null;
        File file=new File(c.getFilesDir(),"catalog-"+v);
        return file.isDirectory()?file:null;
    }
    static InputStream stream(Context c,File folder,String path)throws Exception{
        if(folder!=null)return new FileInputStream(new File(folder,path));
        return c.getAssets().open(path);
    }
    static void clear(File f){
        File[] files=f.listFiles();
        if(files!=null)for(File child:files)clear(child);
        f.delete();
    }
    static void unpack(InputStream in,File out,JSONObject meta)throws Exception{
        JSONArray size=meta.getJSONArray("counts");
        int cards=size.getInt(0),films=size.getInt(1),shows=size.getInt(2);
        if(cards<1||cards>30000||films<1||films>100000||shows<1||shows>120000||cards+films+shows!=meta.getInt("cards"))throw new IOException();
        Set<String> required=new HashSet<>(Arrays.asList("catalog.json","films.bin","shows.bin"));
        for(int i=0;i<(shows+255)/256;i++)required.add("plots/"+i+".bin");
        if(!new File(out,"plots").mkdirs())throw new IOException();
        try(ZipInputStream z=new ZipInputStream(new BufferedInputStream(in))){
            ZipEntry item;int bytes=0;byte[] b=new byte[16384];
            while((item=z.getNextEntry())!=null){
                String name=item.getName();
                if(!required.remove(name)||item.isDirectory())throw new IOException("Unlisted path");
                try(FileOutputStream to=new FileOutputStream(new File(out,name))){
                    int n;
                    while((n=z.read(b))!=-1){
                        bytes+=n;if(bytes>100*1024*1024)throw new IOException("Oversized");
                        to.write(b,0,n);
                    }
                }
            }
        }
        if(!required.isEmpty())throw new IOException("Incomplete pack");
        Set<String> ids=new HashSet<>();
        try(InputStream f=new FileInputStream(new File(out,"catalog.json"))){
            JSONArray rows=new JSONArray(new String(Library.readLimited(f,16*1024*1024),"UTF-8"));
            if(rows.length()!=cards)throw new IOException();
            for(int i=0;i<cards;i++){
                Library.Film film=new Library.Film(rows.getJSONObject(i),false);
                if(film.title.isEmpty()||film.id.isEmpty()||!ids.add(film.id))throw new IOException();
            }
        }
        for(int k=1;k<=2;k++){
            try(DataInputStream d=new DataInputStream(new BufferedInputStream(new FileInputStream(new File(out,k==1?"films.bin":"shows.bin"))))){
                int count=d.readInt();if(count!=size.getInt(k))throw new IOException();
                for(int i=0;i<count;i++){
                    Library.Film f=new Library.Film(d,k==1?-1:i,java.util.Collections.emptyMap());
                    if(f.title.isEmpty()||!ids.add(f.id))throw new IOException();
                }
                if(d.read()!=-1)throw new IOException();
            }
        }
        for(int start=0;start<shows;start+=256){
            try(DataInputStream d=new DataInputStream(new BufferedInputStream(new FileInputStream(new File(out,"plots/"+start/256+".bin"))))){
                for(int j=start;j<Math.min(shows,start+256);j++)d.readUTF();
                if(d.read()!=-1)throw new IOException();
            }
        }
    }
    static synchronized boolean check(Context c,CloudApi api)throws Exception{
        String origin="https://"+api.project+".web.app/";
        JSONObject meta=CloudApi.http(origin+"manifest.json","",null,false);
        int v=meta.getInt("version");
        if(v<=version(c))return false;
        if(meta.getInt("format")!=1||!meta.getString("file").equals("catalog-"+v+".zip"))throw new IOException();
        int size=meta.getInt("size");if(size<=0||size>64*1024*1024)throw new IOException();
        File tmp=new File(c.getCacheDir(),"kadr-pack.zip"),out=new File(c.getFilesDir(),"pack-staging");
        clear(out);
        HttpURLConnection h=(HttpURLConnection)new URL(origin+meta.getString("file")).openConnection();
        h.setConnectTimeout(9000);h.setReadTimeout(30000);h.setInstanceFollowRedirects(false);
        try{
            MessageDigest m=MessageDigest.getInstance("SHA-256");
            if(h.getResponseCode()!=200)throw new IOException();
            try(InputStream in=h.getInputStream();FileOutputStream dst=new FileOutputStream(tmp)){
                byte[] buf=new byte[32768];int n,total=0;
                while((n=in.read(buf))!=-1){
                    if((total+=n)>size)throw new IOException();
                    m.update(buf,0,n);dst.write(buf,0,n);
                }
                if(total!=size)throw new IOException();
            }
            StringBuilder hash=new StringBuilder();for(byte b:m.digest())hash.append(String.format(Locale.ROOT,"%02x",b&255));
            if(!hash.toString().equals(meta.getString("sha256")))throw new IOException("Bad digest");
            try(InputStream in=new FileInputStream(tmp)){unpack(in,out,meta);}
            File target=new File(c.getFilesDir(),"catalog-"+v);
            if(target.exists())clear(target);
            Files.move(out.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE);
            Profiles.state(c).edit().putInt("packVersion",v).putString("packProject",api.project).commit();
            return true;
        }finally{h.disconnect();tmp.delete();clear(out);}
    }
}
