package app.kadr;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import java.io.InputStream;
import java.net.*;
import org.json.JSONObject;

/** Local comparison with thumbnails the viewer marked as reactions. No images are uploaded. */
final class Thumbnail {
    static final class Check{
        boolean reject;
        long hash;
    }
    static Check inspect(Library lib,Library.Film film,Streams.Choice choice){
        Check result=new Check();
        if(!lib.network()||lib.economy()||film.personal)return result;
        String cover="";
        try{
            if(choice.kind.equals("yt"))cover="https://i.ytimg.com/vi/"+choice.url+"/mqdefault.jpg";
            if(choice.kind.equals("rt")){
                String id=choice.url.substring(choice.url.lastIndexOf('/')+1).split("[?]",2)[0];
                if(!id.matches("[0-9a-f]{32}"))return result;
                JSONObject info=new JSONObject(Finder.fetch("https://rutube.ru/api/video/"+id+"/",500000));
                if(info.optJSONObject("author")!=null)info.put("feed_name",info.getJSONObject("author").optString("name"));
                result.reject=Trust.reject(info,film.title);
                cover=info.optString("thumbnail_url","");
            }
            if(!cover.matches("https://(?:i[.]ytimg[.]com|[A-Za-z0-9.-]+[.]rutube[.]ru)/[^\\s]+"))return result;
            HttpURLConnection h=(HttpURLConnection)new URL(cover).openConnection();
            h.setConnectTimeout(2500);h.setReadTimeout(2500);h.setInstanceFollowRedirects(false);
            try(InputStream in=h.getInputStream()){
                byte[] data=Library.readLimited(in,650000);
                BitmapFactory.Options options=new BitmapFactory.Options();options.inJustDecodeBounds=true;
                BitmapFactory.decodeByteArray(data,0,data.length,options);
                int w=options.outWidth,hg=options.outHeight;
                if(w<160||hg<80||w>5120||hg>5120)return result;
                options.inJustDecodeBounds=false;options.inSampleSize=Math.max(1,w/160);
                Bitmap src=BitmapFactory.decodeByteArray(data,0,data.length,options);
                if(src==null)return result;
                Bitmap tiny=Bitmap.createScaledBitmap(src,9,8,true);
                long hash=0;int contrast=0;
                for(int y=0;y<8;y++)for(int x=0;x<8;x++){
                    int diff=light(tiny.getPixel(x,y))-light(tiny.getPixel(x+1,y));
                    contrast+=Math.abs(diff);hash=(hash<<1)|(diff>0?1:0);
                }
                tiny.recycle();src.recycle();
                if(contrast>670&&Long.bitCount(hash)>12&&Long.bitCount(hash)<52){
                    result.hash=hash;
                    for(String key:lib.prefs.getAll().keySet())if(key.startsWith("bad:image:")&&Long.bitCount(hash^Long.parseLong(key.substring(10)))<=3)result.reject=true;
                }
            }finally{h.disconnect();}
        }catch(Exception ignored){}
        return result;
    }
    private static int light(int pixel){return (Color.red(pixel)*3+Color.green(pixel)*6+Color.blue(pixel))/10;}
}
