package app.kadr;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.*;

/** Short, bounded checks. Only explicit negatives may eliminate a candidate. */
final class StreamProbe {
    enum Status { MEDIA, MISSING, UNKNOWN }
    interface Fetch { Reply request(String url,int limit) throws IOException; }
    static final class Reply {
        final int code;final String type;final byte[] data;
        Reply(int code,String type,byte[] data){this.code=code;this.type=type==null?"":type;this.data=data;}
    }
    static Reply fetch(String url,int limit)throws IOException{
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(1800);c.setReadTimeout(1800);
        c.setRequestProperty("Accept-Encoding","identity");
        c.setRequestProperty("Range","bytes=0-"+(limit-1));
        try{
            int code=c.getResponseCode();
            if(code!=200&&code!=206)return new Reply(code,"",new byte[0]);
            try(InputStream in=c.getInputStream()){
                byte[] b=new byte[limit];int n=in.read(b);
                return new Reply(code,c.getContentType(),java.util.Arrays.copyOf(b,Math.max(0,n)));
            }
        }finally{c.disconnect();}
    }
    static Status check(String url,Fetch fetch){
        try{
            for(int depth=0;depth<3;depth++){
                if(Thread.currentThread().isInterrupted()||!url.startsWith("https://")||!Offline.publicAddress(url))return Status.UNKNOWN;
                URI u=URI.create(url);
                if(u.getRawUserInfo()!=null||u.getPort()!=-1)return Status.UNKNOWN;
                boolean hls=u.getPath().toLowerCase(Locale.ROOT).endsWith(".m3u8");
                Reply r=fetch.request(url,hls?8192:256);
                if(r.code==403&&"cache.libria.fun".equalsIgnoreCase(u.getHost()))return Status.MISSING;
                if(r.code==404||r.code==410)return Status.MISSING;
                if(r.code!=200&&r.code!=206||r.data.length==0)return Status.UNKNOWN;
                String t=new String(r.data,StandardCharsets.UTF_8).trim();
                String lower=t.toLowerCase(Locale.ROOT);
                if(lower.startsWith("<!doctype html")||lower.startsWith("<html"))return Status.MISSING;
                if(t.startsWith("#EXTM3U")){
                    String next=null;
                    for(String line:t.split("\n")){
                        String v=line.trim();
                        if(!v.isEmpty()&&!v.startsWith("#")){next=v;break;}
                    }
                    if(next==null||!new String(r.data,StandardCharsets.UTF_8).contains(next+"\n")&&!new String(r.data,StandardCharsets.UTF_8).contains(next+"\r"))return Status.UNKNOWN;
                    URI dest=u.resolve(next);
                    if(!u.getHost().equalsIgnoreCase(dest.getHost()))return Status.UNKNOWN;
                    url=dest.toString();continue;
                }
                if(hls)return Status.UNKNOWN;
                if(r.type.startsWith("video/")||r.type.startsWith("audio/")||
                    r.data.length>=8&&r.data[4]=='f'&&r.data[5]=='t'&&r.data[6]=='y'&&r.data[7]=='p')return Status.MEDIA;
                return Status.UNKNOWN;
            }
        }catch(Exception ignored){}
        return Status.UNKNOWN;
    }
}
