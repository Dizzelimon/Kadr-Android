package app.kadr;

import android.app.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import android.util.LruCache;
import java.util.concurrent.*;
import java.io.*;
import java.net.*;
import java.util.Arrays;
import static app.kadr.Ui.*;

final class Covers {
    private final Activity context;
    private final LruCache<String,Bitmap> memory=new LruCache<String,Bitmap>(16*1024*1024){
        protected int sizeOf(String key,Bitmap image){return image.getAllocationByteCount();}
    };
    private final ExecutorService local=Executors.newFixedThreadPool(2),network=Executors.newFixedThreadPool(4),large=Executors.newSingleThreadExecutor();
    private final File disk;
    Covers(Activity c){
        context=c;disk=new File(c.getCacheDir(),"covers");
        local.execute(()->{
            disk.mkdirs();
            File[] files=disk.listFiles();if(files==null)return;
            Arrays.sort(files,(a,b)->Long.compare(b.lastModified(),a.lastModified()));
            long bytes=0;
            for(File f:files){bytes+=f.length();if(bytes>90L*1024*1024)f.delete();}
        });
    }
    private int d(int n){return dp(context,n);}
    FrameLayout view(Library.Film film,int radius,boolean detail){
        FrameLayout frame=new FrameLayout(context);
        int[] colors={0xff263a53,0xff472f49,0xff224347,0xff533c2e,0xff323759,0xff403039};
        int color=colors[Math.floorMod(film.title.hashCode(),colors.length)];
        GradientDrawable tint=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{color,0xff13151d,0xff090a0f});
        tint.setCornerRadius(d(radius));frame.setBackground(tint);frame.setClipToOutline(true);
        TextView letters=text(context,detail?"КАДР":film.title,detail?19:17,detail?0xff9ee9d5:PAPER,"sans-serif-black");
        if(detail)letters.setLetterSpacing(.15f);
        letters.setMaxLines(5);letters.setGravity(Gravity.CENTER);letters.setPadding(d(8),d(20),d(8),d(22));
        frame.addView(letters,new FrameLayout.LayoutParams(-1,-1));
        ImageView image=new ImageView(context);image.setScaleType(detail?ImageView.ScaleType.CENTER_CROP:ImageView.ScaleType.FIT_CENTER);
        frame.addView(image,new FrameLayout.LayoutParams(-1,-1));
        image.setContentDescription("Постер · "+film.title);
        if(detail){
            frame.setOnClickListener(v->{if(image.getDrawable()!=null)zoom(film,image);});
        }else frame.setOnLongClickListener(v->{zoom(film,image);return true;});
        Bitmap hit=memory.get(film.id);
        if(hit!=null){letters.setVisibility(View.GONE);image.setImageBitmap(hit);}
        else image.post(()->{
            if(context.isDestroyed()||context.isFinishing()||local.isShutdown()||!image.isAttachedToWindow())return;
            local.execute(()->{
                if(!image.isAttachedToWindow())return;
                Bitmap bmp=loadLocal(film,495);
                if(bmp!=null)publish(film,bmp,image,letters);
                else if(!network.isShutdown()&&!film.image().isEmpty())try{
                    network.execute(()->{
                        if(!image.isAttachedToWindow())return;
                        Bitmap b=remote(film,false);
                        if(b!=null)publish(film,b,image,letters);
                    });
                }catch(RejectedExecutionException ignored){}
            });
        });
        return frame;
    }
    private void publish(Library.Film film,Bitmap bmp,ImageView image,View letters){
        memory.put(film.id,bmp);
        context.runOnUiThread(()->{if(image.isAttachedToWindow()){letters.setVisibility(View.GONE);image.setImageBitmap(bmp);}});
    }
    private Bitmap loadLocal(Library.Film film,int max){
        Bitmap hit=memory.get(film.id);if(hit!=null&&max<=650)return hit;
        if(!film.poster.isEmpty())try(InputStream input=context.getAssets().open("posters/"+film.poster+".webp")){
            return decode(Library.readLimited(input,4000000),max);
        }catch(Exception ignored){}
        return null;
    }
    private Bitmap decode(byte[] bytes,int max){
        BitmapFactory.Options options=new BitmapFactory.Options();
        options.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);
        if(options.outWidth<=0||options.outHeight<=0)return null;
        options.inJustDecodeBounds=false;options.inSampleSize=1;
        while(Math.max(options.outWidth,options.outHeight)/options.inSampleSize>max*1.4)options.inSampleSize*=2;
        return BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);
    }
    private Bitmap remote(Library.Film film,boolean full){
        if(film.personal||!film.image().startsWith("https://"))return null;
        String url=full?film.image().replace("/medium_portrait/","/original_untouched/").replace("/film_iphone/iphone360_","/film_big/"):film.image();
        int limit=full?8000000:4000000,max=full?1920:495;
        File file=new File(disk,java.util.UUID.nameUUIDFromBytes(url.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString());
        if(file.isFile()){
            try(InputStream in=new FileInputStream(file)){
                Bitmap b=decode(Library.readLimited(in,limit),max);
                if(b!=null){file.setLastModified(System.currentTimeMillis());return b;}
            }catch(Exception ignored){}
        }
        HttpURLConnection conn=null;
        try{
            conn=(HttpURLConnection)new URL(url).openConnection();conn.setConnectTimeout(6000);conn.setReadTimeout(10000);
            try(InputStream in=conn.getInputStream()){
                byte[] bytes=Library.readLimited(in,limit);
                Bitmap b=decode(bytes,max);if(b==null)return null;
                try{
                    File temp=File.createTempFile("img",".part",disk);
                    try(FileOutputStream out=new FileOutputStream(temp)){out.write(bytes);}
                    if(!temp.renameTo(file))temp.delete();
                }catch(Exception ignored){}
                return b;
            }
        }catch(Exception e){return null;}
        finally{if(conn!=null)conn.disconnect();}
    }
    private void zoom(Library.Film film,ImageView small){
        Dialog dlg=new Dialog(context,android.R.style.Theme_Material_NoActionBar_Fullscreen);
        FrameLayout content=new FrameLayout(context);content.setBackgroundColor(Color.BLACK);
        ImageView pic=new ImageView(context);pic.setScaleType(ImageView.ScaleType.FIT_CENTER);
        pic.setImageDrawable(small.getDrawable());
        content.addView(pic,new FrameLayout.LayoutParams(-1,-1));
        TextView close=button(context,"Закрыть",PAPER,0xdd22252d,v->dlg.dismiss());
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-2,d(48),Gravity.TOP|Gravity.END);p.setMargins(0,d(22),d(16),0);content.addView(close,p);
        TextView note=text(context,film.title,16,PAPER,"sans-serif-medium");note.setGravity(Gravity.CENTER);
        note.setBackgroundColor(0x99000000);note.setPadding(d(12),d(8),d(12),d(12));
        content.addView(note,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
        class Gesture extends GestureDetector.SimpleOnGestureListener {
            void scale(float size){
                float s=Math.max(1f,Math.min(5f,size));pic.setScaleX(s);pic.setScaleY(s);move(0,0);
            }
            void move(float x,float y){
                float a=(pic.getScaleX()-1)*pic.getWidth()/2,b=(pic.getScaleY()-1)*pic.getHeight()/2;
                pic.setTranslationX(Math.max(-a,Math.min(a,pic.getTranslationX()-x)));
                pic.setTranslationY(Math.max(-b,Math.min(b,pic.getTranslationY()-y)));
            }
            public boolean onDown(MotionEvent e){return true;}
            public boolean onDoubleTap(MotionEvent e){scale(pic.getScaleX()>1.1f?1:2.4f);return true;}
            public boolean onSingleTapConfirmed(MotionEvent e){
                int visible=close.getVisibility()==View.VISIBLE?View.INVISIBLE:View.VISIBLE;
                close.setVisibility(visible);note.setVisibility(visible);return true;
            }
            public boolean onScroll(MotionEvent a,MotionEvent b,float dx,float dy){if(b.getPointerCount()==1)move(dx,dy);return true;}
        }
        Gesture gestures=new Gesture();GestureDetector tap=new GestureDetector(context,gestures);
        ScaleGestureDetector pinch=new ScaleGestureDetector(context,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
            public boolean onScale(ScaleGestureDetector s){gestures.scale(pic.getScaleX()*s.getScaleFactor());return true;}
        });
        content.setOnTouchListener((v,e)->{pinch.onTouchEvent(e);tap.onTouchEvent(e);return true;});
        dlg.setContentView(content);dlg.show();dlg.getWindow().setLayout(-1,-1);
        large.execute(()->{
            Bitmap localImage=loadLocal(film,1920);
            if(localImage!=null)context.runOnUiThread(()->{if(dlg.isShowing())pic.setImageBitmap(localImage);});
            Bitmap big=remote(film,true);
            context.runOnUiThread(()->{
                if(!dlg.isShowing())return;
                if(big!=null && (localImage==null || big.getWidth()>localImage.getWidth()))pic.setImageBitmap(big);
                if(pic.getDrawable()==null)note.setText("Постер пока недоступен");
            });
        });
    }
    void close(){network.shutdownNow();large.shutdownNow();local.shutdownNow();memory.evictAll();}
}
