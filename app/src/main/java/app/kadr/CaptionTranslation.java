package app.kadr;

import java.io.*;
import java.net.*;
import java.util.*;
import org.json.*;

/** Opt-in LibreTranslate adapter. No endpoint, user tokens or subtitle text in backups. */
final class CaptionTranslation {
    interface Service { String translate(String request) throws Exception; }
    interface Progress { void update(int finished); }
    static boolean endpoint(String url){
        try{
            URI u=new URI(url);
            return Offline.publicAddress(url)&&u.getRawQuery()==null&&u.getPath().endsWith("/translate")&&url.length()<=512;
        }catch(Exception invalid){return false;}
    }
    static String send(String url,String request)throws Exception{
        if(!endpoint(url))throw new IOException();
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        try{
            byte[] buf=request.getBytes("UTF-8");
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(7000);c.setReadTimeout(45000);
            c.setRequestMethod("POST");c.setDoOutput(true);c.setUseCaches(false);
            c.setRequestProperty("Content-Type","application/json; charset=utf-8");
            c.setFixedLengthStreamingMode(buf.length);
            try(OutputStream out=c.getOutputStream()){out.write(buf);}
            if(c.getResponseCode()!=200)throw new IOException();
            try(InputStream in=c.getInputStream()){return new String(Library.readLimited(in,170000),"UTF-8");}
        }finally{c.disconnect();}
    }
    static List<String> russian(List<String> input,Service service,Progress progress)throws Exception{
        if(input.isEmpty()||input.size()>8000)throw new IOException();
        List<String> result=new ArrayList<>();
        while(result.size()<input.size()){
            if(Thread.currentThread().isInterrupted())throw new InterruptedException();
            int start=result.size(),size=0;
            JSONArray texts=new JSONArray();
            for(int i=start;i<input.size()&&i<start+24;i++){
                String v=input.get(i);
                if(v.length()>3200)throw new IOException();
                if(size+v.length()>3200)break;
                texts.put(v);size+=v.length();
            }
            JSONObject request=new JSONObject().put("source","auto").put("target","ru").put("format","text").put("q",texts);
            JSONObject response=new JSONObject(service.translate(request.toString()));
            JSONArray arr=response.optJSONArray("translatedText");
            if(arr==null&&texts.length()==1&&response.opt("translatedText") instanceof String)
                arr=new JSONArray().put(response.getString("translatedText"));
            if(arr==null||arr.length()!=texts.length())throw new IOException();
            for(int j=0;j<arr.length();j++){
                if(!(arr.get(j) instanceof String))throw new IOException();
                String v=arr.getString(j).trim();
                if(v.isEmpty()||v.length()>5000)throw new IOException();
                result.add(v);
            }
            progress.update(result.size());
        }
        return result;
    }
}
