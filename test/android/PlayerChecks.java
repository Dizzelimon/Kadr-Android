package app.kadr;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.os.*;
import android.util.Log;
import android.view.*;
import android.widget.*;
import androidx.media3.common.Format;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.audio.*;
import org.json.JSONObject;
import java.io.*;
import java.lang.reflect.Field;
import java.nio.*;
import java.util.Set;

/** Run on an isolated emulator with the preview APK. No network or manual source selection. */
public final class PlayerChecks extends Instrumentation {
    final Bundle report=new Bundle();
    Context ctx;
    static final String MISSING="asset:video/missing-from-first-source.mp4";
    static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    static Object get(Object o,String key){
        try{Field f=o.getClass().getDeclaredField(key);f.setAccessible(true);return f.get(o);}
        catch(Exception e){throw new AssertionError(e);}
    }
    static void note(String s){Log.i("KadrCheck",s);}
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        ctx=getTargetContext();
        SharedPreferences state=Profiles.state(ctx);
        String original=Profiles.suffix(ctx);
        int result=Activity.RESULT_CANCELED;
        try{
            note("Reading bundled catalog");
            state.edit().putString("profile","-playchecks").commit();
            Profiles.prefs(ctx,"kadr-library").edit().clear().putBoolean("network",false)
                .putInt("p:tears-of-steel:tears-of-steel",22500).putBoolean("auto-next",false).commit();
            Library l=new Library(ctx);
            note("Loaded "+l.films.size());
            play(l.find("tears-of-steel"),"Продолжить",26500);
            Library.Film series=l.find("caminandes");
            Library.Episode old=series.episodes.get(0);
            series.episodes.set(0,new Library.Episode(new JSONObject().put("id",old.id).put("name",old.name)
                .put("url",MISSING).put("backup",old.url).put("season",1).put("ep",1)));
            try{
                play(series,"Смотреть",5800);
                series.episodes.set(0,new Library.Episode(new JSONObject().put("id",old.id).put("name",old.name)
                    .put("url",MISSING).put("backup","asset:video/missing-too.mp4")));
                retry(series);
            }finally{series.episodes.set(0,old);}
            result=Activity.RESULT_OK;
        }catch(Throwable t){note(Log.getStackTraceString(t));report.putString("failure",t.toString());}
        finally{
            PlayerActivity.testRenderers=null;
            state.edit().putString("profile",original).commit();
            finish(result,report);
        }
    }
    static class Meter implements TeeAudioProcessor.AudioBufferSink {
        volatile int peak,rate;
        volatile long samples;
        public void flush(int sampleRateHz,int channels,int encoding){rate=sampleRateHz;}
        public void handleBuffer(ByteBuffer input){
            ByteBuffer b=input.duplicate().order(ByteOrder.nativeOrder());
            int max=peak;int count=b.remaining()/2;
            while(b.remaining()>=2)max=Math.max(max,Math.abs((int)b.getShort()));
            peak=max;samples+=count;
        }
    }
    static View control(View v,String label){
        if(label.contentEquals(v.getContentDescription()==null?"":v.getContentDescription()))return v;
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++){View hit=control(g.getChildAt(i),label);if(hit!=null)return hit;}
        }
        return null;
    }
    void snap(String name){
        try(FileOutputStream out=new FileOutputStream(new File(ctx.getExternalFilesDir(null),name+".png"))){
            Bitmap b=getUiAutomation().takeScreenshot();b.compress(Bitmap.CompressFormat.PNG,100,out);b.recycle();
        }catch(Throwable e){note("screenshot "+e);}
    }
    void play(Library.Film film,String label,int goal)throws Exception {
        note("Card "+film.id);
        Meter meter=new Meter();
        PlayerActivity.testRenderers=new DefaultRenderersFactory(ctx){
            @Override protected AudioSink buildAudioSink(Context c,boolean floating,boolean playbackParams){
                return new DefaultAudioSink.Builder(c).setAudioProcessors(new AudioProcessor[]{new TeeAudioProcessor(meter)}).build();
            }
        };
        Activity card=startActivitySync(new Intent(ctx,MainActivity.class).putExtra("show",film.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        View[] btn={null};
        for(int i=0;i<110&&btn[0]==null;i++){
            Thread.sleep(400);
            runOnMainSync(()->btn[0]=control(card.getWindow().getDecorView(),label));
        }
        check(btn[0]!=null,"missing CTA "+label);
        snap("card-"+film.id);
        ActivityMonitor monitor=addMonitor(PlayerActivity.class.getName(),null,false);
        runOnMainSync(()->btn[0].performClick());
        PlayerActivity a=(PlayerActivity)waitForMonitorWithTimeout(monitor,60000);
        removeMonitor(monitor);
        check(a!=null,"card failed to launch player");
        note("Launched "+film.id);
        class State implements Runnable {
            String audio="",url="";
            int frames,pair,errors;
            long ms;
            boolean retry,firstFailed;
            public void run(){
                ExoPlayer p=(ExoPlayer)get(a,"player");
                PlayPlan.Pick active=(PlayPlan.Pick)get(a,"active");url=active==null?"":active.url;
                Set<?> failed=(Set<?>)get(a,"failed");firstFailed=failed.contains(MISSING);errors=failed.size();
                pair=(Integer)get(a,"pair");
                retry=((View)get(a,"retry")).isShown();
                if(p!=null){
                    Format f=p.getAudioFormat();audio=f==null?"":f.language;
                    ms=p.getCurrentPosition();
                    if(p.getVideoDecoderCounters()!=null)frames=p.getVideoDecoderCounters().renderedOutputBufferCount;
                }
            }
            public String toString(){
                return film.id+" pair="+pair+" url="+url+" failed="+errors+" audio="+audio+" ms="+ms+
                    " frames="+frames+" PCM_samples="+meter.samples+" peak="+meter.peak+" rate="+meter.rate;
            }
        }
        State s=new State();
        for(int i=0;i<135;i++){
            Thread.sleep(500);runOnMainSync(s);
            if(i%10==0)note(s.toString());
            check(!s.retry,"retry shown during failover");
            if(s.ms>=goal&&s.frames>=3&&meter.samples>=96000&&meter.peak>200)break;
        }
        note(s.toString());report.putString(film.id,s.toString());
        check(AudioChoice.russian(s.audio)&&s.ms>=goal&&s.frames>=3&&meter.samples>=96000&&meter.peak>200,"bad playback "+s);
        if(film.series)check(s.pair==10001&&s.firstFailed&&s.errors==1&&s.url.equals("asset:video/llama-drama.mp4"),"wrong episode "+s);
        else check(s.errors==0&&s.url.equals("asset:video/tears-of-steel.mp4"),"unexpected movie");
        runOnMainSync(()->{View v=(View)get(a,"play");v.performClick();});
        Thread.sleep(500);
        snap("player-"+film.id);
        runOnMainSync(()->{a.finish();card.finish();});
        waitForIdleSync();
    }
    void retry(Library.Film film)throws Exception{
        note("Testing exhaustion");
        PlayerActivity a=(PlayerActivity)startActivitySync(new Intent(ctx,PlayerActivity.class).putExtra("film",film.id)
            .putExtra("pair",10001).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        boolean[] shown={false};
        for(int i=0;i<70&&!shown[0];i++){
            Thread.sleep(500);
            runOnMainSync(()->shown[0]=((Set<?>)get(a,"failed")).size()==2&&((TextView)get(a,"retry")).isShown()
                &&"Видео недоступно".contentEquals(((TextView)get(a,"status")).getText()));
        }
        check(shown[0],"missing retry UI");
        snap("retry");report.putString("retry","OK after two failures");note("Done");
        runOnMainSync(a::finish);
    }
}
