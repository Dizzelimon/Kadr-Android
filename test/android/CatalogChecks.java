package app.kadr;

import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.audio.*;
import android.app.*;
import android.content.*;
import android.os.*;
import android.graphics.Bitmap;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.webkit.*;
import android.util.Log;
import java.io.*;
import java.util.*;
import static app.kadr.PlayerChecks.*;

/** Test-only iframe events are confined to the first, labelled controlled run. */
public final class CatalogChecks extends Instrumentation {
    Context ctx;
    Library lib;
    String expectedVost="";
    Bundle options,out=new Bundle();
    static void info(String s){Log.i("FullCheck",s);}
    public void onCreate(Bundle b){super.onCreate(b);options=b==null?new Bundle():b;start();}
    public void onStart(){
        ctx=getTargetContext();
        SharedPreferences state=Profiles.state(ctx);
        String old=Profiles.suffix(ctx);
        int result=Activity.RESULT_OK;
        try{
            state.edit().putString("profile","-catalog721").commit();
            Profiles.prefs(ctx,"kadr-library").edit().clear().putBoolean("network",false).putBoolean("auto-next",false).commit();
            if("1".equals(options.getString("modes"))){
                try{modes();}catch(Throwable t){result=Activity.RESULT_CANCELED;out.putString("modes",t.toString());info(Log.getStackTraceString(t));}
            }
            if("1".equals(options.getString("lab")))
                Profiles.prefs(ctx,"kadr-library").edit().putString("personal",samples()).commit();
            info("Loading APK catalog");
            lib=new Library(ctx);
            info("Loaded "+lib.films.size());
            if(!"live".equals(options.getString("mode"))){
                for(int pass=0;pass<("1".equals(options.getString("both"))?2:1);pass++){
                    if(pass>0){options.putString("reaction","0");options.putString("skip","1");}
                    try{one(lib.find("tv-169"),true);}
                    catch(Throwable t){result=Activity.RESULT_CANCELED;out.putString("controlledFailure"+pass,t.toString());info(Log.getStackTraceString(t));}
                    finally{EmbedSession.views=WebView::new;}
                }
            }
            if(!"controlled".equals(options.getString("mode"))){
                if("1".equals(options.getString("trace")))EmbedSession.views=TraceView::new;
                for(String id:options.getString("titles","kp-84830,studio-e5ed12f96638c3209,tv-169,kp-32898").split(",")){
                    try{one(lib.find(id),false);}
                    catch(Throwable t){result=Activity.RESULT_CANCELED;out.putString(id,t.toString());info(Log.getStackTraceString(t));}
                }
            }
        }catch(Throwable failure){
            result=Activity.RESULT_CANCELED;out.putString("failure",failure.toString());info(Log.getStackTraceString(failure));
        }finally{
            state.edit().putString("profile",old).commit();
            finish(result,out);
        }
    }
    static View byText(View root,String label){
        if(root instanceof android.widget.TextView&&label.contentEquals(((android.widget.TextView)root).getText()))return root;
        if(root instanceof ViewGroup){
            ViewGroup group=(ViewGroup)root;
            for(int i=0;i<group.getChildCount();i++){
                View found=byText(group.getChildAt(i),label);
                if(found!=null)return found;
            }
        }
        return null;
    }
    void modes()throws Exception{
        info("Checking provider controls");
        SharedPreferences prefs=Profiles.prefs(ctx,"kadr-library");
        Activity screen=startActivitySync(new Intent(ctx,SettingsActivity.class).putExtra("tab",3).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        boolean[] ok={false};
        try{
            runOnMainSync(()->{
                View root=screen.getWindow().getDecorView(),link=byText(root,"Режимы площадок");
                while(link!=null&&!link.isClickable())link=link.getParent() instanceof View?(View)link.getParent():null;
                if(link==null||!link.performClick()||byText(root,"AnimeVost")==null)return;
                for(ServiceRegistry service:ServiceRegistry.values())if(byText(root,service.label)==null)return;
                View block=(View)byText(root,"AnimeVost").getParent();
                String[] names={"Авто","Вручную","Выкл"};
                for(int n:new int[]{1,2,0}){
                    View choice=byText(block,names[n]);
                    if(choice==null||!choice.performClick()||!choice.isSelected()||ServiceRegistry.VOST.mode(prefs)!=n)return;
                }
                ok[0]=true;
            });
            check(ok[0],"settings mode changes");
            out.putString("modes","9 services. AnimeVost manual / off / auto");
            info("9 services. AnimeVost manual / off / auto");
        }finally{runOnMainSync(screen::finish);}
    }
    static final String LAB="https://127.0.0.1:18443/";
    static String samples()throws Exception{
        org.json.JSONArray list=new org.json.JSONArray();
        for(boolean show:new boolean[]{false,true}){
            String key=show?"lab-episode":"lab-film";
            org.json.JSONObject ep=new org.json.JSONObject().put("id",key+"-1").put("name",show?"Серия 1":"Фильм")
                .put("url",LAB+(show?"missing.mp4":"sintel.mp4"));
            if(show)ep.put("season",1).put("ep",1).put("backup",LAB+"llama-drama.mp4");
            list.put(new org.json.JSONObject().put("id",key).put("title",show?"Caminandes":"Sintel")
                .put("series",show).put("ru",true).put("episodes",new org.json.JSONArray().put(ep)));
        }
        return list.toString();
    }
    void one(Library.Film film,boolean controlled)throws Exception{
        boolean skip=controlled&&"1".equals(options.getString("skip"));
        boolean reaction=controlled&&"1".equals(options.getString("reaction"));
        String tag=(skip?"picker":reaction?"reaction":controlled?"controlled":"live")+"-"+film.id;
        SharedPreferences prefs=Profiles.prefs(ctx,"kadr-library");
        prefs.edit().clear().putBoolean("network",!controlled&&"1".equals(options.getString("search"))).putBoolean("eco","1".equals(options.getString("eco"))).putBoolean("auto-next",false).commit();
        if(film.id.startsWith("lab-")&&"1".equals(options.getString("lab")))
            prefs.edit().putString("personal",samples()).commit();
        if(!controlled&&options.containsKey("voice"))
            prefs.edit().putString("dub86:"+film.id,options.getString("voice")).commit();
        if(!controlled&&"caminandes".equals(film.id)&&"1".equals(options.getString("mobile")))
            prefs.edit().putBoolean("network",false).putBoolean("auto-next",true).putBoolean("pipHome87",true).commit();
        boolean alpha7=!controlled&&"1".equals(options.getString("alpha7"));
        if(alpha7&&film.id.equals("tv-40")){
            prefs.edit().putString("dub86:"+film.id,Anime.VOST).putBoolean("skipOpen87",true).commit();
        }
        boolean studioGap=!controlled&&("1".equals(options.getString("studioGap"))||alpha7&&film.id.equals("tv-59698"));
        if(studioGap){
            check(film.id.equals("tv-59698")&&"1".equals(options.getString("search"))&&
                "1".equals(options.getString("native"))&&"1".equals(options.getString("eco")),"expected live SPY x FAMILY test");
            // Isolate two independent services. Only the test profile changes.
            prefs.edit().putString("dub86:"+film.id,"AniMedia").putBoolean("libria83",false)
                .putInt("at72:"+film.id,10007).commit();
            Anime.clear();
            PlayPlan six=new PlayPlan(lib,film,10006,null),seven=new PlayPlan(lib,film,10007,null);
            Anime.ListPage page=Anime.catalog(seven,Anime::read);
            Anime.Dub voice=page.find("AniMedia");
            check(voice!=null&&Anime.kodik(Anime.resolve(six,page,voice,Anime::read)),"no reference sixth episode");
            check(Anime.resolve(seven,page,voice,Anime::read)==null,"AniMedia now has episode seven");
            List<ProviderHub.Entry> choices=Anime.vost(seven,480,Anime::read);
            check(choices.size()==1,"missing AnimeVost episode seven");
            expectedVost=choices.get(0).url;
            info("AniMedia has S1E6 but lacks S1E7. AnimeVost lists S1E7. Pressing Watch.");
        }
        boolean gap=!controlled&&"1".equals(options.getString("gap"));
        if(gap){
            check(film.id.equals("tv-1905")&&"1".equals(options.getString("search"))&&"1".equals(options.getString("native")),"expected live Bleach test");
            prefs.edit().putString("dub86:"+film.id,Anime.VOST).putInt("at72:"+film.id,10177).commit();
            // Cache the live response used by the app. A network failure is not evidence of a missing episode.
            Anime.clear();
            org.json.JSONArray rows=new org.json.JSONArray(Anime.read(Anime.AV+"playlist","id=116"));
            boolean combined=false;
            for(int i=0;i<rows.length();i++){
                String title=rows.getJSONObject(i).optString("name","").trim();
                check(!title.equalsIgnoreCase("177 серия"),"the provider now has a separate episode");
                if(title.equalsIgnoreCase("176-177 серии"))combined=true;
            }
            check(combined,"combined upload absent");
            info("Preferred AnimeVost lists 176 and 177 together. Requesting S1E177 from the card.");
        }
        if(controlled){
            // Isolate player protocol tests from the network and from the upload classification tests.
            prefs.edit().putString("manual7:"+film.id+":1:1","https://rutube.ru/video/8826689d8ac37b03eefaa5cedcf7904a/")
                .putString("pinned:copy:"+film.id+":1:1","https://rutube.ru/video/4ec7339da93e138663cd16f9bb431e62/").commit();
        }
        Meter meter=new Meter();
        PlayerActivity.testRenderers=new DefaultRenderersFactory(ctx){
            @Override protected AudioSink buildAudioSink(Context c,boolean floating,boolean playbackParams){
                return new DefaultAudioSink.Builder(c).setAudioProcessors(new AudioProcessor[]{new TeeAudioProcessor(meter)}).build();
            }
        };
        info(tag+" opening");
        Activity card=startActivitySync(new Intent(ctx,MainActivity.class).putExtra("show",film.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        PlayerActivity a=null;
        try{
            View[] button={null};
            for(int i=0;i<80&&button[0]==null;i++){
                Thread.sleep(400);runOnMainSync(()->button[0]=control(card.getWindow().getDecorView(),"Смотреть"));
            }
            check(button[0]!=null,"missing watch button");
            if(controlled){
                // A cold WebView renderer on a software-only emulator can exceed the
                // failover deadline before the test iframe has even sent its title.
                // Initialise the iframe renderer with an empty local response.
                java.util.concurrent.CountDownLatch warm=new java.util.concurrent.CountDownLatch(2);
                ArrayDeque<Fixture> views=new ArrayDeque<>();
                runOnMainSync(()->{
                    for(int i=0;i<2;i++){
                        Fixture f=new Fixture(card,reaction,skip);
                        views.add(f);f.warm(warm);
                    }
                });
                check(warm.await(100,java.util.concurrent.TimeUnit.SECONDS),"cold WebView");
                EmbedSession.views=c->views.removeFirst();
                info(tag+" WebViews ready");
            }
            ActivityMonitor m=addMonitor(PlayerActivity.class.getName(),null,false);
            runOnMainSync(()->button[0].performClick());
            a=(PlayerActivity)waitForMonitorWithTimeout(m,45000);removeMonitor(m);check(a!=null,"missing player");
            observe(a,tag,controlled,studioGap?10007:gap?10177:film.series?10001:0,meter);
        }finally{
            PlayerActivity.testRenderers=null;
            final PlayerActivity active=a;
            runOnMainSync(()->{if(active!=null)active.finish();card.finish();});
            waitForIdleSync();
        }
    }
    void observe(PlayerActivity a,String tag,boolean controlled,int expected,Meter meter)throws Exception{
        class Observation implements Runnable{
            String stage="";long firstFrame;int errCode;
            int ms,failed,len,count,pair,frames;String url="",audio="";
            boolean error,ready;Set<String> sources=new LinkedHashSet<>();
            public void run(){
                PlayPlan plan=(PlayPlan)get(a,"plan");count=plan.choices.size();
                PlayPlan.Pick pick=(PlayPlan.Pick)get(a,"active");
                if(pick!=null){url=pick.url;sources.add(url);}
                failed=((Set<?>)get(a,"failed")).size();
                ms=(Integer)get(a,"position");pair=(Integer)get(a,"pair");len=(Integer)get(a,"duration");
                androidx.media3.exoplayer.ExoPlayer ex=(androidx.media3.exoplayer.ExoPlayer)get(a,"player");
                if(ex!=null){
                    if(ex.getAudioFormat()!=null)audio=ex.getAudioFormat().language;
                    if(ex.getVideoDecoderCounters()!=null)frames=ex.getVideoDecoderCounters().renderedOutputBufferCount;
                    ms=(int)ex.getCurrentPosition();
                }
                stage=(String)get(a,"playbackStage");errCode=(Integer)get(a,"playbackCode");
                firstFrame=(Long)get(a,"firstFrameMs");
                error=(Boolean)get(a,"error");ready=(Boolean)get(a,"prepared");
            }
            public String toString(){return tag+" choices="+count+" attempts="+sources.size()+" failed="+failed+" pair="+pair+" len="+len+" at="+ms+" ready="+ready+" error="+error+" frames="+frames+" audio="+audio+" pcm="+meter.samples+" peak="+meter.peak+" phase="+stage+" code="+errCode+" firstFrameMs="+firstFrame;}
        }
        Observation s=new Observation();
        boolean alpha7="1".equals(options.getString("alpha7"));
        boolean opening=alpha7&&tag.equals("live-tv-40");
        int n=0,framesAtCut=-1;
        long pcmAtCut=-1;
        boolean skip=controlled&&"1".equals(options.getString("skip"));
        boolean selected=false;
        for(int i=0;i<(opening?260:160);i++){
            Thread.sleep(580);runOnMainSync(s);
            if(opening&&s.ready&&s.ms>=84000&&framesAtCut<0){
                framesAtCut=s.frames;pcmAtCut=meter.samples;
                info("Reached cut "+s);
            }
            if(i%12==0||n!=s.sources.size()){info(s+" "+android.net.Uri.parse(s.url).getHost());n=s.sources.size();}
            check(s.pair==expected,"episode changed");
            if(skip&&!selected&&s.ready&&s.ms>1800){
                check(s.url.endsWith("8826689d8ac37b03eefaa5cedcf7904a"),"unexpected first source");
                getUiAutomation();
                runOnMainSync(()->((View)get(a,"source")).performClick());
                info("Source picker opened");
                clickItem("Не то видео · пропустить");
                selected=true;
                info("Selected wrong video in source picker");
                continue;
            }
            if(skip&&!s.error&&(!selected||s.failed==0))continue;
            if(!controlled&&i==17&&!"1".equals(options.getString("native")))snap(tag);
            boolean movedPastCut=!opening||framesAtCut>=0&&s.frames>framesAtCut&&meter.samples>pcmAtCut;
            if(s.error||s.ready&&s.ms>(opening?86000:2300)&&movedPastCut&&(!"1".equals(options.getString("native"))||s.frames>0&&meter.peak>0))break;
        }
        info(s.toString());out.putString(tag,s.toString());
        if(controlled){
            check(s.ready&&!s.error&&s.failed==1&&s.ms>=2300&&s.len==3486000&&s.url.endsWith("4ec7339da93e138663cd16f9bb431e62"),s.toString());
            if(skip||"1".equals(options.getString("reaction")))
                check(s.count==1,"first link timed out instead of being removed");
            if(skip){
                PlayPlan plan=(PlayPlan)get(a,"plan");
                check(selected&&((Library)get(plan,"library")).blocked(Streams.convert("https://rutube.ru/video/8826689d8ac37b03eefaa5cedcf7904a/","",0)),"source not hidden");
                out.putString("picker","OK, rejected first link and kept S1E1");
            }
            runOnMainSync(()->((View)get(a,"play")).performClick());Thread.sleep(1200);
            runOnMainSync(s);int paused=s.ms;Thread.sleep(1250);runOnMainSync(s);
            check(Math.abs(s.ms-paused)<500,"pause did not stop timer");
            runOnMainSync(()->control(a.getWindow().getDecorView(),"Вперёд на 10 секунд").performClick());
            Thread.sleep(1200);runOnMainSync(s);check(s.ms>paused+8000,"seek failed");
            info("controlled switch, pause, seek passed");
        }else{
            if(!alpha7&&s.ready&&s.ms>2300&&!"1".equals(options.getString("swap")))snap(tag+"-playing");
            check(s.ready&&s.ms>2300&&!s.error,"no verified online playback");
            if("1".equals(options.getString("native"))){
                if(tag.startsWith("live-lab-")){
                    boolean episode=tag.endsWith("episode");
                    check(s.frames>0&&meter.peak>0&&s.firstFrame>=0&&AudioChoice.russian(s.audio),"missing first frame or Russian track");
                    check(s.url.equals(LAB+(episode?"llama-drama.mp4":"sintel.mp4")),"unexpected media");
                    check(s.failed==(episode?1:0)&&s.pair==(episode?10001:0),"wrong failover");
                    out.putString(tag+"-verified",episode?"S01E01 404 -> native RU":"movie native RU");return;
                }
                boolean gap="1".equals(options.getString("gap"));
                if("live-caminandes".equals(tag)&&"1".equals(options.getString("mobile"))){
                    check(s.frames>0&&meter.peak>0&&s.url.equals("asset:video/llama-drama.mp4"),"missing local clip");
                    mobile(a);return;
                }
                if(alpha7&&tag.startsWith("live-kp-")){
                    check(s.frames>0&&meter.peak>0&&s.url.equals(FilmArchive.file(lib.find(tag.substring(5)))),"wrong film or no audio");
                    out.putString(tag+"-provider",android.net.Uri.parse(s.url).getHost());
                    return;
                }
                if(opening){
                    PlayPlan p=(PlayPlan)get(a,"plan");
                    Segments markers=p.markers.get(s.url);
                    check(Anime.vost(s.url)&&markers!=null&&markers.opening!=null&&s.ms>=markers.opening.end&&s.ms<markers.opening.end+25000,"opening not skipped");
                    check(s.ms>86000&&s.failed==0&&framesAtCut>=0&&s.frames>framesAtCut&&meter.samples>pcmAtCut,"stalled after cut");
                    out.putString("skip","opening end "+markers.opening.end+", extra frames "+(s.frames-framesAtCut)+", extra PCM "+(meter.samples-pcmAtCut));
                    info("opening skipped to "+markers.opening.end);
                    if("1".equals(options.getString("menu"))){
                        runOnMainSync(()->((View)get(a,"audioButton")).performClick());
                        int[] count={0,0};
                        for(int i=0;i<32;i++){
                            Thread.sleep(580);
                            runOnMainSync(()->{
                                Object owner=get(a,"dubs");
                                if(owner==null)return;
                                ArrayAdapterInfo.read(owner,count);
                            });
                            if(count[0]>0)break;
                        }
                        runOnMainSync(()->{
                            Object owner=get(a,"dubs");
                            if(owner!=null&&get(owner,"menu") instanceof AlertDialog)((AlertDialog)get(owner,"menu")).dismiss();
                        });
                        String found="Verified Anixart menu rows="+count[0]+" native quality labels="+count[1];
                        info(found);out.putString("menu",found);
                        check(count[0]>0&&count[1]>0,found);
                    }
                }
                boolean studioGap="1".equals(options.getString("studioGap"))||alpha7&&tag.equals("live-tv-59698");
                boolean vost=opening||studioGap||!gap&&Anime.VOST.equals(options.getString("voice"));
                check(s.frames>0&&meter.peak>0&&(vost?Anime.vost(s.url):Anime.libria(s.url)),"native playback failed for "+options.getString("voice",Anime.LIB));
                if(studioGap){
                    check(s.pair==10007&&s.url.equals(expectedVost)&&s.sources.size()==1&&s.failed==0,"wrong fallback for AniMedia");
                    out.putString("studioGap","AniMedia missing S1E7, AnimeVost S1E7 decoded");
                }
                if(gap){
                    check(s.pair==10177&&s.url.contains("/ts/8452/177/")&&s.sources.size()==1,"automatic episode fallback failed");
                    out.putString("gap","AnimeVost combined upload skipped, AniLibria S1E177 decoded");
                }
                out.putString(tag+"-provider",android.net.Uri.parse(s.url).getHost());
                if("1".equals(options.getString("swap"))&&expected==10001){
                    getUiAutomation();
                    runOnMainSync(()->((View)get(a,"audioButton")).performClick());
                    Thread.sleep(1600);snap("voice-studios");
                    AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();
                    if(root!=null)info("Visible Anixart items "+root.findAccessibilityNodeInfosByText("Anixart").size());
                    clickItem(vost?Anime.LIB:Anime.VOST);
                    for(int i=0;i<165;i++){
                        Thread.sleep(550);runOnMainSync(s);
                        if(i%14==0)info("swapping "+s+" "+android.net.Uri.parse(s.url).getHost());
                        if(s.error||s.ready&&s.ms>2600&&s.frames>0&&(vost?Anime.libria(s.url):Anime.vost(s.url)))break;
                    }
                    check(!s.error&&s.ready&&s.ms>2600&&s.frames>0&&s.pair==expected&&(vost?Anime.libria(s.url):Anime.vost(s.url)),"dub selection failed "+s);
                    check(Profiles.prefs(ctx,"kadr-library").getString("dub86:tv-4201","").equals(vost?Anime.LIB:Anime.VOST),"studio not saved");
                    out.putString("swap",android.net.Uri.parse(s.url).getHost()+" "+s);
                    info("studio changed, episode preserved "+s);
                }
            }
        }
    }
    static final class ArrayAdapterInfo {
        static void read(Object owner,int[] counts){
            android.widget.ArrayAdapter<?> rows=(android.widget.ArrayAdapter<?>)get(owner,"rows");
            if(rows==null)return;
            counts[0]=counts[1]=0;
            for(int i=0;i<rows.getCount();i++){
                String name=String.valueOf(rows.getItem(i));
                if(name.contains(" · Anixart · "))counts[0]++;
                if(name.startsWith("AnimeVost · SD"))counts[1]++;
            }
        }
    }
    static void event(View touch,long down,long time,int kind,float x,float y){
        MotionEvent e=MotionEvent.obtain(down,time,kind,x*touch.getWidth(),y*touch.getHeight(),0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try{touch.dispatchTouchEvent(e);}finally{e.recycle();}
    }
    void mobile(PlayerActivity a)throws Exception{
        android.media.AudioManager audio=ctx.getSystemService(android.media.AudioManager.class);
        int stream=android.media.AudioManager.STREAM_MUSIC;
        int original=audio.getStreamVolume(stream);
        long[] jump={0};boolean[] swipe={false,false};
        try{
            runOnMainSync(()->{
                View touch=(View)get(a,"touch");
                ExoPlayer player=(ExoPlayer)get(a,"player");
                float initial=a.getWindow().getAttributes().screenBrightness;
                long now=SystemClock.uptimeMillis()-980;
                for(int i=0;i<2;i++){
                    float x=i==0?.23f:.83f;
                    long down=now+300*i;
                    event(touch,down,down,0,x,.32f);
                    event(touch,down,down+72,2,x,.65f);
                    event(touch,down,down+98,1,x,.65f);
                }
                swipe[0]=initial!=a.getWindow().getAttributes().screenBrightness;
                swipe[1]=audio.getStreamVolume(stream)!=original;
                long start=player.getCurrentPosition();
                for(int i=0;i<2;i++){
                    long down=now+720+i*125;
                    event(touch,down,down,0,.81f,.5f);event(touch,down,down+46,1,.81f,.5f);
                }
                jump[0]=player.getCurrentPosition()-start;
            });
        }finally{audio.setStreamVolume(stream,original,0);}
        String result="brightness="+swipe[0]+" volume="+swipe[1]+" double tap delta="+jump[0];
        info(result);out.putString("swipe",result);
        runOnMainSync(()->{
            ExoPlayer p=(ExoPlayer)get(a,"player");
            p.seekTo(Math.max(0,p.getDuration()-1100));p.play();
        });
        int[] pair={0};boolean[] running={false};
        for(int i=0;i<105;i++){
            Thread.sleep(640);
            runOnMainSync(()->{
                pair[0]=(int)get(a,"pair");ExoPlayer p=(ExoPlayer)get(a,"player");
                running[0]=p!=null&&p.isPlaying()&&p.getCurrentPosition()>200;
            });
            if(pair[0]==10002&&running[0])break;
        }
        info("auto-next "+pair[0]+" playing="+running[0]);
        out.putString("next",pair[0]+" playing="+running[0]);
        boolean pip=ctx.getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE);
        if(pip){
            runOnMainSync(a::onUserLeaveHint);
            boolean[] inside={false};
            for(int i=0;i<20&&!inside[0];i++){
                Thread.sleep(550);runOnMainSync(()->inside[0]=a.isInPictureInPictureMode());
            }
            info("PiP entered="+inside[0]);
            out.putString("pictureInPicture",""+inside[0]);
        }else out.putString("pictureInPicture","feature absent");
        check(swipe[0]&&swipe[1]&&jump[0]>=9500&&jump[0]<=11000&&pair[0]==10002&&running[0],"gesture or next failed");
    }
    void clickItem(String text)throws Exception{
        for(int i=0;i<48;i++){
            Thread.sleep(500);
            if(i==6)snap("source-picker");
            AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();
            if(root==null)continue;
            if(i%10==0)info("Picker window "+root.getPackageName()+" "+root.getClassName());
            for(AccessibilityNodeInfo row:root.findAccessibilityNodeInfosByText(text)){
                if(!row.isVisibleToUser()||row.getText()==null)continue;
                String label=row.getText().toString();
                if(!text.equalsIgnoreCase(label)&&!((Anime.LIB.equals(text)||Anime.VOST.equals(text))&&label.startsWith(text+" · ")))continue;
                android.graphics.Rect rect=new android.graphics.Rect();
                row.getBoundsInScreen(rect);
                if(rect.isEmpty())continue;
                long down=SystemClock.uptimeMillis();
                for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
                    MotionEvent event=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,rect.centerX(),rect.centerY(),0);
                    event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
                    try{sendPointerSync(event);}finally{event.recycle();}
                    Thread.sleep(100);
                }
                return;
            }
        }
        throw new AssertionError("Could not tap "+text);
    }
    void snap(String name){
        try(FileOutputStream file=new FileOutputStream(new File(ctx.getExternalFilesDir(null),name+".png"))){
            Bitmap b=getUiAutomation().takeScreenshot();b.compress(Bitmap.CompressFormat.PNG,100,file);b.recycle();
        }catch(Throwable e){info("screenshot "+e);}
    }

    // Optional emulator diagnostics. Do not log addresses, credentials or message contents.
    static final class TraceView extends WebView{
        TraceView(Context c){
            super(c);
            setWebChromeClient(new WebChromeClient(){
                @Override public boolean onConsoleMessage(ConsoleMessage m){
                    String category=m.message().contains("SyntaxError")?"syntax":m.message().contains("ERR_")?"network":"other";
                    info("console "+m.messageLevel()+" "+category+" line "+m.lineNumber());
                    return true;
                }
            });
        }
        @Override public void setWebViewClient(WebViewClient client){
            super.setWebViewClient(new WebViewClient(){
                int n;
                @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){
                    if(n++<12)info("request to "+r.getUrl().getHost());
                    return client.shouldInterceptRequest(v,r);
                }
                @Override public void onLoadResource(WebView w,String url){client.onLoadResource(w,url);}
                @Override public void onPageFinished(WebView v,String url){info("page finished");client.onPageFinished(v,url);}
                @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){
                    info("WebView error "+e.getErrorCode());client.onReceivedError(v,r,e);
                }
                @Override public void onReceivedHttpError(WebView v,WebResourceRequest r,WebResourceResponse res){
                    info("HTTP "+res.getStatusCode());client.onReceivedHttpError(v,r,res);
                }
                @Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){return client.shouldOverrideUrlLoading(w,r);}
                @Override public boolean onRenderProcessGone(WebView w,RenderProcessGoneDetail d){return client.onRenderProcessGone(w,d);}
            });
        }
    }

    /** Controlled protocol fixture. Does not play a movie. Communicates via cross-origin postMessage. */
    static final class Fixture extends WebView{
        final boolean reaction,skip;
        Fixture(Context c,boolean reaction,boolean skip){super(c);this.reaction=reaction;this.skip=skip;}
        void warm(java.util.concurrent.CountDownLatch warm){
            getSettings().setJavaScriptEnabled(true);
            super.setWebViewClient(new WebViewClient(){
                boolean ready;
                @Override public void onPageFinished(WebView view,String url){
                    if(!ready){ready=true;warm.countDown();}
                }
                @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){
                    return new WebResourceResponse("text/html","UTF-8",new ByteArrayInputStream(new byte[0]));
                }
            });
            loadDataWithBaseURL("https://app.kadr.preview80/","<html><body><iframe src='https://rutube.ru/preload'></iframe></body></html>","text/html","UTF-8",null);
        }
        @Override public void setWebViewClient(WebViewClient client){
            super.setWebViewClient(new WebViewClient(){
                @Override public void onLoadResource(WebView w,String url){client.onLoadResource(w,url);}
                @Override public boolean onRenderProcessGone(WebView view,RenderProcessGoneDetail detail){
                    return client.onRenderProcessGone(view,detail);
                }
                @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){
                    String path=r.getUrl().getPath();
                    if("static.rutube.ru".equals(r.getUrl().getHost()))
                        return new WebResourceResponse("application/javascript","UTF-8",new ByteArrayInputStream(new byte[0]));
                    if(path==null||r.isForMainFrame()||!"rutube.ru".equals(r.getUrl().getHost())||!path.startsWith("/play/embed/"))return null;
                    boolean first=path.endsWith("8826689d8ac37b03eefaa5cedcf7904a");
                    String body="<html><body style='background:black;color:white'>API TEST ONLY"+
                        "<script src='https://static.rutube.ru/kadr-fixture.js'></script><script>"+
                        "var t=0,playing=false, duration="+(first&&!reaction&&!skip?97:3486)+";"+
                        "function emit(type,data){parent.postMessage(JSON.stringify({type:'player:'+type,data:data||{}}),'https://app.kadr.preview80')}"+
                        "window.addEventListener('message',function(e){var x=JSON.parse(e.data);"+
                        "if(x.type==='player:play'){playing=true;emit('changeState',{state:'playing'})}"+
                        "if(x.type==='player:pause'){playing=false;emit('changeState',{state:'pause'})}"+
                        "if(x.type==='player:setCurrentTime'){t=x.data.time;emit('currentTime',{time:t})}});"+
                        "emit('ready');"+
                        (first&&reaction?"emit('playOptionsLoaded',{title:'Во все тяжкие 1 сезон 1 серия',author:{name:'Реакция на сериал'}});":"")+
                        "emit('durationChange',{duration:duration});"+
                        "setInterval(function(){if(playing){t+=0.25;emit('currentTime',{time:t})}},250);</script></body></html>";
                    return new WebResourceResponse("text/html","UTF-8",new ByteArrayInputStream(body.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                }
            });
        }
    }
}
