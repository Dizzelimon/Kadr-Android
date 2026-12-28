package app.kadr;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PictureInPictureParams;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.common.*;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Rational;
import android.view.*;
import android.widget.*;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import static app.kadr.Ui.*;

public final class PlayerActivity extends Activity implements TextureView.SurfaceTextureListener {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService opener = java.util.concurrent.Executors.newFixedThreadPool(2);
    private int sourceRequest, pendingSeek = -1;
    private int beforeVideo,previousDuration;
    private boolean fillScreen, receiverRegistered;
    private AudioManager audioManager;
    private AudioFocusRequest audioFocus;
    private boolean hasAudioFocus;
    private final AudioAttributes movieAudio = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build();
    private final Runnable retryOpen = this::open;
    private final Runnable hidePreview = () -> this.preview.setVisibility(View.GONE);
    private final BroadcastReceiver headphoneReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction())) pause(true);
        }
    };
    private Library library;
    private Downloads downloads;
    private Library.Film film;
    private Library.Episode episode;
    private int index, position, duration, width, height, subtitleOffset;
    private int pair;
    private PlayPlan plan;
    private final java.util.Set<String> failed=new java.util.LinkedHashSet<>();
    private DirectLookup lookup;
    private boolean searched,localChecked;
    private String preferredUrl="",requested;
    private PlayPlan.Pick active;
    private LinearLayout transport;
    private TextView source;
    private ProgressBar spinner;
    // Used by Android instrumentation to measure PCM at the renderer output.
    static androidx.media3.exoplayer.RenderersFactory testRenderers;
    private boolean prepared, finished, locked, playWhenReady = true, controls = true, dragging, inPip;
    private boolean error, screenStopped, playingDownload;
    private long lastSave, seekRequestedAt;
    private float speed = 1f;
    private TextView audioButton,speedButton;
    private long sleepAt;
    private boolean remainingTime;
    private final Runnable sleepNow=()->{
        sleepAt=0;
        pause(true);
        showPreview("Таймер сна · пауза");
    };
    private Surface surface;
    private ExoPlayer player;
    private EmbedSession platform;
    private View touch;
    private long stalledSince;
    private boolean restoredEmbed;
    private FrameLayout root;
    private TextureView video;
    private LinearLayout header, footer, center;
    private TextView name, time, caption, status, play, lock, retry, flicks, preview;
    private SeekBar seek;
    private AudibleGesture gestures;
    private List<Cue> captions = new ArrayList<>();
    private int subtitleRequest;
    private final Reader reader=new Reader(this);
    private final Runnable hideControls = () -> { if (isPlaying()&&!separatePanel()) setControls(false); };
    private PlaybackHealth.BufferWindow progressive;
    private final Runnable timeout = new Runnable(){
        public void run(){
            if(finished||screenStopped)return;
            if(progressive!=null&&player!=null&&player.getPlaybackState()==Player.STATE_BUFFERING){
                long delay=progressive.extend(android.os.SystemClock.uptimeMillis(),!prepared&&!plan.reserve(active,failed));
                if(delay>0){
                    playbackStage="receiving";
                    ui.postDelayed(this,delay);return;
                }
            }
            if(prepared&&!playWhenReady)return;
            if(player!=null)playbackStage="timeout-"+playbackStage;
            fail(true);
        }
    };
    private final PlaybackHealth.Progress progress=new PlaybackHealth.Progress();
    private boolean noted,renderedFrame;
    // Test instrumentation can read these counters. No address or user data is logged.
    private String playbackStage="idle";
    private int playbackCode;
    private long firstFrameMs=-1;
    private long lastTick,watchedMs,sourceMs;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            long now=android.os.SystemClock.elapsedRealtime();
            boolean playing=prepared&&isPlaying();
            if(player!=null&&prepared){
                androidx.media3.exoplayer.DecoderCounters counters=player.getVideoDecoderCounters();
                boolean expected=active!=null&&PlaybackHealth.online(active.url)&&playWhenReady&&player.getPlayWhenReady()&&!finished&&!screenStopped&&!dragging&&
                    surface!=null&&player.getPlaybackState()==Player.STATE_READY&&
                    player.getPlaybackSuppressionReason()==Player.PLAYBACK_SUPPRESSION_REASON_NONE&&
                    (seekRequestedAt==0||android.os.SystemClock.uptimeMillis()-seekRequestedAt>3500);
                if(counters!=null)counters.ensureUpdated();
                if(progress.stalled(now,currentPosition(),counters==null?-1:counters.renderedOutputBufferCount,
                        expected,plan.reserve(active,failed))){
                    fail();ui.postDelayed(this,300);return;
                }
            }
            if(playing&&(platform!=null||renderedFrame)&&lastTick>0&&now-lastTick<1500){
                watchedMs+=now-lastTick;
                if(sourceMs<15000){
                    sourceMs+=now-lastTick;
                    if(!noted&&sourceMs>=2400&&currentPosition()>beforeVideo&&library.prefs.getBoolean("remember",true)){
                        noted=true;library.prefs.edit().putLong("played89:"+plan.key,System.currentTimeMillis()).apply();
                    }
                    if(sourceMs>=15000)plan.successful(active);
                }
                if(watchedMs>=10000){library.addWatch(10);watchedMs-=10000;}
            }
            lastTick=now;
            if (prepared && !dragging) {
                if(player!=null&&duration>0)seek.setSecondaryProgress((int)Math.min(duration,player.getBufferedPosition()));
                position = currentPosition();
                skipMarkedSection();
                updateTime();
                updateSubtitle();
                if (isPlaying() && android.os.SystemClock.uptimeMillis() - lastSave >= 4500) save(false);
            }
            ui.postDelayed(this, reader.enabled() ? 120 : 300);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        audioManager = getSystemService(AudioManager.class);
        audioFocus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(movieAudio)
            .setAcceptsDelayedFocusGain(true).setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(this::onAudioFocus, ui).build();
        library = new Library(this);
        downloads = new Downloads(this);
        film = library.find(getIntent().getStringExtra("film"));
        if(film==null){finish();return;}
        int wanted=getIntent().getIntExtra("episode",0);
        int first=PlayPlan.initial(this,library,film);
        if(getIntent().hasExtra("episode")&&!film.episodes.isEmpty())first=PlayPlan.pairAt(film,Math.min(Math.max(wanted,0),film.episodes.size()-1));
        pair=state==null?getIntent().getIntExtra("pair",first):state.getInt("pair",first);
        if(film.series&&(pair/10000<1||pair/10000>999||pair%10000<1))pair=first;
        if(!film.series)pair=0;
        requested=getIntent().getStringExtra("selected");
        fillScreen = library.fillScreen();
        speed = library.playbackSpeed();
        maxHeight=library.prefs.getInt("quality",0);step=library.prefs.getInt("step",10);
        intro=library.prefs.getInt("intro",85);hideAfter=library.prefs.getInt("controls",4)*1000;
        build();
        selectPair(pair);
        IntentFilter filter = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(headphoneReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(headphoneReceiver, filter);
        receiverRegistered = true;
        if (state != null) {
            position = state.getInt("position");
            playWhenReady = state.getBoolean("playing", true);
        }
        ui.post(tick);
        immersive();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("pair",pair);
        state.putInt("position", currentPosition());
        state.putBoolean("playing", playWhenReady);
    }

    private int d(int v) { return dp(this, v); }

    private void build() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.setClipChildren(true);
        setContentView(root);
        video = new TextureView(this);
        video.setSurfaceTextureListener(this);
        root.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            if (r - l != or - ol || b - t != ob - ot) fitVideo();
        });

        touch = new View(this);
        root.addView(touch, new FrameLayout.LayoutParams(-1, -1));
        gestures = new AudibleGesture();
        ScaleGestureDetector scaleDetector=new ScaleGestureDetector(this,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
            @Override public boolean onScale(ScaleGestureDetector gesture){
                if(locked||inPip)return false;
                zoom=Math.max(1f,Math.min(3f,zoom*gesture.getScaleFactor()));
                fitVideo();showPreview(String.format(Locale.ROOT,"%.1f×",zoom));return true;
            }
        });
        scaleDetector.setQuickScaleEnabled(false);
        touch.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            scaleDetector.onTouchEvent(event);
            if(action==MotionEvent.ACTION_DOWN){pinching=false;gestures.begin(event);}
            if(event.getPointerCount()>1&&!pinching){
                pinching=true;gestures.end(false);
                MotionEvent cancel=MotionEvent.obtain(event);cancel.setAction(MotionEvent.ACTION_CANCEL);gestures.detector.onTouchEvent(cancel);cancel.recycle();
            }
            if(pinching)return true;
            boolean consumed = gestures.detector.onTouchEvent(event);
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                consumed |= gestures.end(action == MotionEvent.ACTION_UP);
            }
            return consumed;
        });

        header = row(this);
        header.setPadding(d(13), d(14), d(13), d(15));
        header.setBackground(shade(true));
        root.addView(header, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        header.addView(Deck.icon(this,"back","Назад",v->finish()),new LinearLayout.LayoutParams(d(46),d(46)));
        name=text(this,"",16,PAPER,"sans-serif-medium");
        name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);name.setGravity(Gravity.CENTER_VERTICAL);
        name.setPadding(d(12),0,d(8),0);header.addView(name,new LinearLayout.LayoutParams(0,d(48),1));
        header.addView(Deck.icon(this,"more","Настройки плеера",v->settings()),new LinearLayout.LayoutParams(d(46),d(46)));
        transport=row(this);transport.setGravity(Gravity.CENTER);
        root.addView(transport,new FrameLayout.LayoutParams(-1,d(78),Gravity.CENTER));
        TextView back=Deck.icon(this,"rewind","Назад на "+step+" секунд",v->seekBy(-step*1000));
        back.setText(""+step);transport.addView(back,new LinearLayout.LayoutParams(d(54),d(54)));
        space(transport,22);
        play=Deck.icon(this,"play","Воспроизвести",v->toggle());
        transport.addView(play,new LinearLayout.LayoutParams(d(74),d(74)));space(transport,22);
        TextView next=Deck.icon(this,"advance","Вперёд на "+step+" секунд",v->seekBy(step*1000));
        next.setText(""+step);transport.addView(next,new LinearLayout.LayoutParams(d(54),d(54)));

        center = column(this);
        center.setGravity(Gravity.CENTER);
        root.addView(center, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        spinner=new ProgressBar(this);spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(WatchUi.MINT));
        center.addView(spinner,new LinearLayout.LayoutParams(d(46),d(46)));
        status = text(this, "", 15, PAPER, "sans-serif-medium");
        status.setGravity(Gravity.CENTER);
        status.setPadding(d(14), d(9), d(14), d(9));
        status.setBackground(bg(0xc9202029, 12, this));
        center.addView(status, new LinearLayout.LayoutParams(-2, -2));
        retry=WatchUi.pill(this,"  Повторить  ",true,v->refreshAll());
        LinearLayout.LayoutParams retryParams = new LinearLayout.LayoutParams(-2, d(44));
        retryParams.topMargin = d(10);
        center.addView(retry, retryParams);
        retry.setVisibility(View.GONE);
        String station=Channels.label(film);
        flicks=WatchUi.pill(this,station.isEmpty()?Inside.LABEL:"Смотреть · "+station,false,v->{
            if(station.isEmpty())Inside.offer(this,film,pair);else Inside.channel(this,film,pair);
        });
        LinearLayout.LayoutParams alt=new LinearLayout.LayoutParams(-2,d(44));alt.topMargin=d(6);
        center.addView(flicks,alt);flicks.setVisibility(View.GONE);

        footer = column(this);
        footer.setPadding(d(12),d(14),d(12),d(14));
        footer.setGravity(Gravity.CENTER_HORIZONTAL);
        footer.setBackground(shade(false));
        root.addView(footer, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        seek = new SeekBar(this);
        seek.setContentDescription("Позиция просмотра");
        seek.setProgressTintList(android.content.res.ColorStateList.valueOf(WatchUi.MINT));
        seek.setThumbTintList(android.content.res.ColorStateList.valueOf(PAPER));
        seek.setMax(1);
        seek.setEnabled(false);
        time=text(this,"0:00   /   0:00",13,PAPER,"sans-serif-medium");
        time.setPadding(d(11),0,0,0);time.setSingleLine();time.setGravity(Gravity.CENTER_VERTICAL);
        time.setOnClickListener(v->{remainingTime=!remainingTime;updateTime();});
        footer.addView(time,new LinearLayout.LayoutParams(-1,d(24)));
        footer.addView(seek,new LinearLayout.LayoutParams(-1,d(36)));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar bar) { dragging = true; ui.removeCallbacks(hideControls); }
            public void onStopTrackingTouch(SeekBar bar) {
                seekTo(bar.getProgress());
                dragging = false;hideFrame();
                armHide();
            }
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) { time.setText(format(progress) + "  /  " + format(duration)); showPreview(format(progress));previewFrame(progress); }
            }
        });
        LinearLayout tools=row(this);tools.setGravity(Gravity.CENTER_VERTICAL);
        footer.addView(tools,new LinearLayout.LayoutParams(-1,d(52)));
        source=WatchUi.pill(this,"Источник",false,v->chooseSource());source.setTextSize(13);
        source.setTextColor(WatchUi.MINT);source.setPadding(d(9),0,d(9),0);
        tools.addView(source,new LinearLayout.LayoutParams(-2,d(46)));
        tools.addView(new Space(this),new LinearLayout.LayoutParams(0,1,1));
        if(film.series)tools.addView(Deck.icon(this,"list",film.splitMovie?"Части фильма":"Сезоны и серии",v->episodeMenu()),new LinearLayout.LayoutParams(d(46),d(46)));
        audioButton=Deck.icon(this,"voice","Озвучка",v->audioTracks());
        space(tools,4);tools.addView(audioButton,new LinearLayout.LayoutParams(d(46),d(46)));
        space(tools,4);tools.addView(Deck.icon(this,"subs","Субтитры",v->subtitleMenu()),new LinearLayout.LayoutParams(d(46),d(46)));
        space(tools,4);tools.addView(Deck.icon(this,"expand","Полный экран",v->rotate()),new LinearLayout.LayoutParams(d(46),d(46)));
        speedButton=new TextView(this);
        lock=new TextView(this);
        TextView unlock = button(this, "Разблокировать", INK, ACCENT, v -> {
            locked = false;
            v.setVisibility(View.GONE);
            setControls(true);
        });
        unlock.setVisibility(View.GONE);
        FrameLayout.LayoutParams unlockPosition = new FrameLayout.LayoutParams(-2, d(46), Gravity.TOP | Gravity.END);
        unlockPosition.setMargins(0, d(15), d(15), 0);
        root.addView(unlock, unlockPosition);
        lock.setTag(unlock);

        caption = text(this, "", 17, Color.WHITE, "sans-serif-medium");
        caption.setPadding(d(9), d(5), d(9), d(5));
        caption.setGravity(Gravity.CENTER);
        caption.setBackground(bg(0xc4000000, 7, this));
        caption.setMaxLines(4);
        root.addView(caption, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        caption.setVisibility(View.GONE);
        thumbnail=new ImageView(this);thumbnail.setScaleType(ImageView.ScaleType.FIT_CENTER);
        thumbnail.setVisibility(View.GONE);thumbnail.setBackground(glass(this,12));thumbnail.setClipToOutline(true);
        FrameLayout.LayoutParams thumb=new FrameLayout.LayoutParams(d(160),d(90),Gravity.CENTER);
        root.addView(thumbnail,thumb);
        preview = text(this, "", 20, PAPER, "sans-serif-medium");
        preview.setPadding(d(19), d(12), d(19), d(12));
        preview.setBackground(glass(this, 19));
        preview.setVisibility(View.GONE);
        FrameLayout.LayoutParams previewParams = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        previewParams.topMargin = d(80);
        root.addView(preview, previewParams);
        captionPosition();
        if (android.os.Build.VERSION.SDK_INT >= 30) root.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets cutout = insets.getInsets(WindowInsets.Type.displayCutout());
            header.setPadding(d(13) + cutout.left, d(14) + cutout.top, d(13) + cutout.right, d(15));
            footer.setPadding(d(16) + cutout.left, d(20), d(16) + cutout.right, d(15) + cutout.bottom);
            return insets;
        });
    }

    private void space(LinearLayout row, int width) {
        row.addView(new View(this), new LinearLayout.LayoutParams(d(width), 1));
    }

    private TextView addAction(LinearLayout row, String label, Runnable callback) {
        TextView item = button(this, label, PAPER, PANEL, v -> callback.run());
        item.setPadding(d(10), 0, d(10), 0);
        item.setMinWidth(d(59));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, d(42), 1);
        p.rightMargin = d(4);
        row.addView(item, p);
        return item;
    }

    private GradientDrawable shade(boolean top) {
        return new GradientDrawable(top ? GradientDrawable.Orientation.TOP_BOTTOM : GradientDrawable.Orientation.BOTTOM_TOP,
            new int[]{0xe9010102, 0xaa08090c, 0x0008090c});
    }

    private void lockControls() {
        locked = true;
        setControls(false);
        if (!inPip) ((View) lock.getTag()).setVisibility(View.VISIBLE);
    }

    private void setControls(boolean visible) {
        controls = visible && !inPip && !locked;
        header.setVisibility(controls ? View.VISIBLE : View.GONE);
        footer.setVisibility(controls ? View.VISIBLE : View.GONE);
        transport.setVisibility(!separatePanel()&&controls&&prepared&&!error&&center.getVisibility()!=View.VISIBLE?View.VISIBLE:View.GONE);
        captionPosition();
        if (controls) armHide();
    }

    private void captionPosition() {
        if (caption == null) return;
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) caption.getLayoutParams();
        params.setMargins(d(15), 0, d(15), d(controls ? 161 : 34));
        caption.setLayoutParams(params);
    }

    private void armHide() {
        ui.removeCallbacks(hideControls);
        ui.postDelayed(hideControls, hideAfter);
    }

    private void selectPair(int code){
        release();
        cancelRace();clearDubs();skipCursor=new Segments.Cursor();pair=code;
        plan=new PlayPlan(library,film,pair,requested);requested=null;
        index=plan.idx;episode=plan.row;
        reader.close();position=PlayPlan.saved(this,library,film,pair);duration=0;width=height=0;
        preferredUrl="";failed.clear();localChecked=false;searched=false;active=null;
        finished=false;playWhenReady=true;error=false;
        captions=new ArrayList<>();subtitleOffset=0;
        name.setText(film.series?film.title+"\n"+plan.label():film.title);
        caption.setVisibility(View.GONE);
        String previous=library.subtitles(film,episode);
        if(!previous.isEmpty())loadSubtitles(Uri.parse(previous),false);else subtitleRequest++;
        if(film.series)library.prefs.edit().putInt("at72:"+film.id,pair).apply();
        open();
    }

    // Every callback belongs to one immutable episode. Changing the card or retrying invalidates it.
    private Dubs dubs;
    private String pendingStudio="";
    private Segments.Cursor skipCursor=new Segments.Cursor();
    private void skipMarkedSection(){
        if(!film.series||active==null||player==null||duration<=0||!isPlaying()||pendingSeek>=0||finished)return;
        Segments markers=plan.markers.get(active.url);
        int next=skipCursor.target(markers,position,duration,
            library.prefs.getBoolean("skipOpen87",false),library.prefs.getBoolean("skipEnd87",false));
        if(next<0)return;
        // Avoid decoding a long GOP for a tiny difference at the opening cut.
        // Never round an ending forward into a post-credits scene.
        ExoPlayer current=player;
        androidx.media3.exoplayer.SeekParameters original=current.getSeekParameters();
        boolean opening=markers.opening!=null&&next==markers.opening.end;
        try{
            current.setSeekParameters(new androidx.media3.exoplayer.SeekParameters(500000L,opening?500000L:0L));
            seekTo(next);
        }finally{
            if(current==player)current.setSeekParameters(original);
        }
    }
    private void skipPrefs(){
        String[] keys={"skipOpen87","skipEnd87"};
        boolean[] state={library.prefs.getBoolean(keys[0],false),library.prefs.getBoolean(keys[1],false)};
        new AlertDialog.Builder(this).setTitle("Пропуск по меткам видео")
            .setMultiChoiceItems(new String[]{"Пропускать опенинг","Пропускать эндинг"},state,
                (d,i,on)->library.prefs.edit().putBoolean(keys[i],on).apply()).setPositiveButton("Готово",null).show();
    }
    private final class Dubs {
        final PlayPlan target=plan;
        final String preferred=Anime.norm(Anime.preference(target));
        final List<java.util.concurrent.Future<?>> jobs=new ArrayList<>();
        final java.util.Set<String> waiting=new java.util.HashSet<>();
        final java.util.Set<Integer> unavailable=new java.util.HashSet<>();
        Anime.ListPage page;
        boolean expired;
        int attempts,examined,budget;
        long rescueDeadline;
        final java.util.Set<Integer> checking=new java.util.HashSet<>();
        final java.util.Map<Integer,String> verified=new java.util.LinkedHashMap<>();
        AlertDialog menu;
        android.widget.ArrayAdapter<String> rows;
        final List<Runnable> actions=new ArrayList<>();
        final Runnable stopWaiting=()->{expired=true;wake();};
        boolean alive(){return dubs==this&&plan==target&&!isDestroyed()&&!isFinishing();}
        void cancel(){
            ui.removeCallbacks(stopWaiting);
            for(java.util.concurrent.Future<?> job:jobs)job.cancel(true);
            if(menu!=null)menu.dismiss();
        }
        <T> void submit(String id,java.util.concurrent.Callable<T> call,java.util.function.Consumer<T> accept){
            waiting.add(id);
            jobs.add(Anime.workers.submit(()->{
                T data=null;
                try{data=call.call();}catch(Exception unavailable){}
                final T result=data;
                ui.post(()->{
                    if(!alive())return;
                    waiting.remove(id);accept.accept(result);wake();updateRows();
                });
            }));
        }
        void start(int quality){
            ui.postDelayed(stopWaiting,PlaybackHealth.DUB_WAIT);
            if(ServiceRegistry.LIBRIA.covers(target))
                submit("anilibria",()->Libria.findAll(target,quality,Libria::read),this::merge);
            if(ServiceRegistry.VOST.covers(target))
                submit("animevost",()->Anime.vost(target,quality,Anime::read),this::merge);
            if(ServiceRegistry.ANIX.covers(target)){
                submit("catalog",()->Anime.catalog(target,Anime::read),value->{
                    page=value;
                    if(page==null)return;
                    Anime.Dub first=page.find(preferred);
                    if(ServiceRegistry.ANIX.mode(library.prefs)==ServiceRegistry.AUTO&&first!=null&&!preferred.equals("anilibria")&&!preferred.equals("animevost")){
                        resolve(first);
                    }
                });
            }
        }
        void merge(List<ProviderHub.Entry> items){
            if(items!=null)ProviderHub.merge(target,items);
        }
        void wake(){
            if(alive()&&active==null&&localChecked&&valid(sourceRequest)&&!error&&!finished&&(lookup==null||target.next(failed)>=0))attempt(sourceRequest);
        }
        boolean delay(int index){
            if(!alive()||!preferredUrl.isEmpty())return false;
            if(index>=0){
                if(target.choices.get(index).score>=7500)return false;
                if(!expired&&PlaybackHealth.rank(library.prefs,target.choices.get(index),System.currentTimeMillis())<0&&
                   (waiting.contains("animevost")||waiting.contains("anilibria")||waiting.contains("preferred")))return true;
                if(!expired&&target.choices.get(index).embed!=null&&
                    (waiting.contains("animevost")||waiting.contains("anilibria"))&&
                    (preferred.isEmpty()||!Anime.norm(plan.studio(target.choices.get(index))).equals(preferred)))return true;
                if(expired||preferred.isEmpty())return false;
                if(Anime.norm(plan.studio(target.choices.get(index))).equals(preferred))return false;
                if(preferred.equals("anilibria")||preferred.equals("animevost"))return waiting.contains(preferred);
                return waiting.contains("catalog")||waiting.contains("preferred");
            }
            if(!expired&&(waiting.contains("animevost")||waiting.contains("anilibria")||waiting.contains("catalog")||
                    waiting.contains("preferred")))return true;
            if(page!=null&&attempts<3&&ServiceRegistry.ANIX.mode(library.prefs)==ServiceRegistry.AUTO){
                if(rescueDeadline>0&&android.os.SystemClock.elapsedRealtime()>=rescueDeadline)return false;
                if(rescueDeadline==0)rescueDeadline=android.os.SystemClock.elapsedRealtime()+9000;
                for(String link:failed)if(Anime.kodik(link))return false;
                for(Anime.Dub d:page.dubs){
                    if(skip(d)||checking.contains(d.id))continue;
                    resolve(d);return true;
                }
                if(!checking.isEmpty())return true;
            }
            return false;
        }
        boolean skip(Anime.Dub dub){
            String key=Anime.norm(dub.name);
            return unavailable.contains(dub.id)||"anilibria".equals(key)||"animevost".equals(key);
        }
        void resolve(Anime.Dub dub){
            attempts++;
            String found=verified.get(dub.id);
            if(found!=null){
                if(target.addKodik(found,dub.name)==null)unavailable.add(dub.id);
                ui.post(()->{if(alive())wake();});return;
            }
            checking.add(dub.id);
            Anime.ListPage selected=page;
            submit("preferred",()->Anime.resolve(target,selected,dub,Anime::read),url->{
                checking.remove(dub.id);
                if(target.addKodik(url,dub.name)==null)unavailable.add(dub.id);
                else verified.put(dub.id,url);
            });
        }
        void inspect(){
            // Run at most two episode lookups together. Never start the iframe during inspection.
            while(page!=null&&menu!=null&&menu.isShowing()&&!screenStopped&&
                  checking.size()<2&&budget>0&&examined<page.dubs.size()){
                Anime.Dub dub=page.dubs.get(examined++);
                if(skip(dub)||verified.containsKey(dub.id)||!checking.add(dub.id))continue;
                budget--;
                Anime.ListPage selected=page;
                submit("inspect"+dub.id,()->Anime.resolve(target,selected,dub,Anime::read),url->{
                    checking.remove(dub.id);
                    if(!Anime.kodik(url)||target.excluded.contains(url)||
                        library.blocked(new Streams.Choice(dub.name,url,"kodik",0)))unavailable.add(dub.id);
                    else verified.put(dub.id,url);
                });
            }
        }
        void updateRows(){
            if(!alive()||menu==null||!menu.isShowing()||screenStopped)return;
            inspect();
            fillDubs(this);
        }
    }
    private void clearDubs(){
        if(dubs!=null){dubs.cancel();dubs=null;}
        pendingStudio="";
    }
    private void chooseDub(PlayPlan.Pick pick){
        pendingStudio=plan.studio(pick);
        if(active==pick&&prepared){rememberDub();return;}
        if(prepared)position=currentPosition();
        preferredUrl=pick.url;failed.remove(preferredUrl);playWhenReady=true;open();
    }
    private void rememberDub(){
        if(!pendingStudio.isEmpty()&&pendingStudio.equals(plan.studio(active))){
            if(library.prefs.getBoolean("remember",true))
                library.prefs.edit().putString(Anime.prefKey(plan),pendingStudio).apply();
            pendingStudio="";
        }
    }
    private void dubMenu(){
        final Dubs owner=dubs;
        if(owner==null||!owner.alive()||owner.menu!=null)return;
        owner.rows=new android.widget.ArrayAdapter<>(this,android.R.layout.select_dialog_singlechoice,new ArrayList<String>());
        AlertDialog popup=new AlertDialog.Builder(this).setTitle("Озвучка")
            .setSingleChoiceItems(owner.rows,-1,(dialog,n)->{
                if(!owner.alive()||n<0||n>=owner.actions.size())return;
                Runnable action=owner.actions.get(n);
                if(action==null){owner.budget+=4;owner.updateRows();return;}
                dialog.dismiss();action.run();
            }).setNegativeButton("Закрыть",null).create();
        owner.menu=popup;
        popup.setOnDismissListener(d->{if(owner.menu==popup){owner.budget=0;owner.menu=null;owner.rows=null;}});
        popup.show();
        owner.budget=owner.verified.isEmpty()?4:0;owner.updateRows();
    }
    private void fillDubs(Dubs owner){
        final String current=Anime.norm(plan.studio(active));
        List<String> labels=new ArrayList<>();
        List<Runnable> actions=owner.actions;actions.clear();
        java.util.Set<String> used=new java.util.LinkedHashSet<>();int selected=-1;
        for(PlayPlan.Pick pick:plan.choices){
            String studio=plan.studio(pick),key=Anime.norm(studio);
            if(key.isEmpty()||failed.contains(pick.url)||!used.add(key))continue;
            PlayPlan.Pick choice=key.equals(current)?active:pick;
            if(key.equals(current))selected=labels.size();
            String resolution=plan.quality(choice.url);
            labels.add(studio+(resolution.isEmpty()?"":" · "+resolution)+(Anime.isKodik(choice)?" · Kodik":""));
            actions.add(()->chooseDub(choice));
        }
        if(owner.page!=null)for(Anime.Dub dub:owner.page.dubs){
            String url=owner.verified.get(dub.id);
            if(url==null||failed.contains(url)||!used.add(Anime.norm(dub.name)))continue;
            labels.add(dub.name+" · Anixart · "+Anime.quality(url));
            actions.add(()->{
                PlayPlan.Pick pick=plan.addKodik(url,dub.name);
                if(pick!=null)chooseDub(pick);
            });
        }
        boolean pending=!owner.checking.isEmpty()||owner.waiting.contains("catalog")||
            owner.waiting.contains("animevost")||owner.waiting.contains("anilibria");
        owner.menu.setTitle(pending?"Озвучка · поиск…":"Озвучка");
        if(owner.page!=null&&owner.examined<owner.page.dubs.size()&&owner.budget==0){
            labels.add("Проверить ещё озвучки");actions.add(null);
        }
        if(player!=null&&prepared){
            final ExoPlayer currentPlayer=player;
            List<Sound> tracks=sounds();
            for(int i=0;i<tracks.size();i++){
                final int slot=i;
                Sound sound=tracks.get(i);
                Format format=sound.group.getTrackFormat(sound.index);
                String label=format.label==null?"":Finder.trim(format.label,35);
                if(tracks.size()==1&&label.isEmpty()&&sound.lang().equalsIgnoreCase("und"))continue;
                labels.add("Дорожка "+(slot+1)+" · "+AudioChoice.name(sound.lang())+
                    (label.isEmpty()?"":" · "+label)+(sound.group.isTrackSelected(sound.index)?"  ✓":""));
                actions.add(()->selectSound(currentPlayer,sound,slot));
            }
        }
        labels.add("Автовыбор");actions.add(()->{
            library.prefs.edit().remove(Anime.prefKey(plan)).apply();pendingStudio="";
            if(prepared)position=currentPosition();
            refreshAll();
        });
        labels.add("Источник");actions.add(this::chooseSource);
        owner.rows.setNotifyOnChange(false);owner.rows.clear();owner.rows.addAll(labels);owner.rows.notifyDataSetChanged();
        owner.menu.getListView().clearChoices();
        if(selected>=0)owner.menu.getListView().setItemChecked(selected,true);
    }

    private void refreshAll(){
        plan=new PlayPlan(library,film,pair,null);
        retryAll();
    }
    private void retryAll(){
        cancelRace();clearDubs();Anime.clear();
        playWhenReady=true;failed.clear();searched=false;localChecked=false;preferredUrl="";Finder.clear();open();
    }
    private void open() {
        release();
        if(surface==null||episode==null||screenStopped||isFinishing())return;
        error=false;finished=false;active=null;playingDownload=false;
        seek.setEnabled(false);seek.setSecondaryProgress(0);
        audioButton.setText("");showStatus("…",false);
        int run=sourceRequest;
        if(localChecked){attempt(run);return;}
        PlayPlan wanted=plan;
        List<String> urls=new ArrayList<>();
        boolean network=library.prefs.getBoolean("network",true)&&!film.personal;
        for(PlayPlan.Pick pick:wanted.choices){
            urls.add(pick.url);
            if(pick.url.startsWith("asset:")||pick.url.startsWith("content:"))network=false;
        }
        final boolean online=network;
        final int qualityLimit=maxHeight==0&&library.economy()?480:maxHeight;
        String raw=online&&ServiceRegistry.CUSTOM.enabled(library.prefs)?library.prefs.getString(ProviderHub.KEY,""):"";
        opener.execute(()->{
            Uri local=null;
            try{
                if(!wanted.numbered)local=downloads.localUri(wanted.film,wanted.row);
                if(local==null){
                    String key=Offline.Target.get(wanted.film,Math.max(0,wanted.part),wanted.season,wanted.number).key;
                    String copy=library.prefs.getString(key,"");
                    if(!copy.isEmpty()){
                        Library.Film f=library.find(copy);
                        if(f!=null&&!f.series&&!f.episodes.isEmpty())local=downloads.localUri(f,f.episodes.get(0));
                    }
                }
            }catch(RuntimeException ignored){}
            final Uri stored=local;
            boolean anime=online&&stored==null&&(ServiceRegistry.VOST.covers(wanted)||ServiceRegistry.LIBRIA.covers(wanted)||ServiceRegistry.ANIX.covers(wanted));
            ui.post(()->{
                if(!valid(run)||wanted!=plan)return;
                localChecked=true;
                if(stored!=null&&plan.seen.add(stored.toString())){
                    plan.choices.add(new PlayPlan.Pick(stored.toString(),"Загрузка",15000));plan.sort();
                }
                if(stored==null){
                    if(anime||wanted.hasStudios()){
                        clearDubs();dubs=new Dubs();
                        if(anime)dubs.start(qualityLimit);else dubs.expired=true;
                    }
                    if(online){cancelRace();race=new Discovery(wanted);race.start(raw,urls);}
                }
                attempt(run);
            });
        });
    }
    private Discovery race;
    private void cancelRace(){if(race!=null){race.cancel();race=null;}}
    // Lives for one exact title/episode, across retries of individual URLs.
    private final class Discovery {
        final PlayPlan target;
        final List<java.util.concurrent.Future<?>> tasks=new ArrayList<>();
        boolean searchAllowed,customPending;
        int pending;
        Discovery(PlayPlan p){target=p;}
        boolean current(){return race==this&&target==plan&&!isDestroyed()&&!isFinishing();}
        final Runnable headStart=()->{searchAllowed=true;wake();};
        void cancel(){
            ui.removeCallbacks(headStart);
            for(java.util.concurrent.Future<?> task:tasks)task.cancel(true);
        }
        boolean hold(int index){
            if(index<0||!customPending||searchAllowed||!preferredUrl.isEmpty()||!failed.isEmpty())return false;
            PlayPlan.Pick p=target.choices.get(index);
            String preferred=Anime.norm(Anime.preference(target));
            return p.score<7500&&(p.embed!=null||!preferred.isEmpty())&&
                (preferred.isEmpty()||!preferred.equals(Anime.norm(target.studio(p))));
        }
        void wake(){
            if(!current())return;
            if(dubs!=null)dubs.updateRows();
            if(active==null&&!error&&!finished&&valid(sourceRequest))attempt(sourceRequest);
        }
        void start(String raw,List<String> urls){
            ui.postDelayed(headStart,PlaybackHealth.SEARCH_HEAD_START);
            if(!raw.isEmpty()){
                pending++;customPending=true;
                tasks.add(opener.submit(()->{
                    try{
                        ProviderHub.collect(raw,Ids.get(PlayerActivity.this,target.film.id),target,u->Finder.fetch(u,1500000),
                            batch->ui.post(()->{
                                if(!current())return;
                                ProviderHub.merge(target,batch,true);
                                if(dubs==null&&target.hasStudios()){dubs=new Dubs();dubs.expired=true;}
                                wake();
                            }));
                    }finally{ui.post(()->{if(current()){pending--;customPending=false;wake();}});}
                }));
            }
            boolean refresh=library.prefs.getBoolean("studioRefresh",true);
            int mask=library.mask();
            if((refresh&&Studio.eligible(target))||urls.stream().anyMatch(u->Streams.RT.matcher(u).matches())){
                pending++;
                tasks.add(opener.submit(()->{
                    Studio response;
                    try{response=Studio.check(target,urls,mask,refresh,Studio::read);}
                    catch(RuntimeException unavailable){response=new Studio();}
                    Studio result=response;
                    ui.post(()->{
                        if(!current())return;
                        pending--;result.merge(target);failed.addAll(result.failed);wake();
                    });
                }));
            }
        }
    }
    private boolean valid(int run){
        return run==sourceRequest&&!screenStopped&&surface!=null&&!isDestroyed()&&!isFinishing();
    }
    private void attempt(int run){
        if(!valid(run))return;
        int pick=plan.next(failed);
        if(!preferredUrl.isEmpty())for(int i=0;i<plan.choices.size();i++){
            String url=plan.choices.get(i).url;
            if(preferredUrl.equals(url)&&!failed.contains(url)){pick=i;break;}
        }
        if(active!=null)return;
        if(dubs!=null&&dubs.delay(pick))return;
        if(race!=null&&race.hold(pick))return;
        if(pick<0){
            if(race!=null&&race.pending>0&&!race.searchAllowed)return;
            if(lookup!=null&&!lookup.finished())return;
            if(!searched){
                searched=true;
                lookup=new DirectLookup(library,plan,()->{
                    if(!valid(run))return;
                    if(lookup!=null&&lookup.finished())lookup=null;
                    if(active==null)attempt(run);
                });
                lookup.failed.addAll(failed);lookup.start();return;
            }
            if((race!=null&&race.pending>0)||(dubs!=null&&(!dubs.waiting.isEmpty()||!dubs.checking.isEmpty())))return;
            error=true;abandonAudio();
            showStatus(plan.choices.stream().anyMatch(plan::manualOnly)?"Выбери источник":"Видео недоступно",true);
            setControls(true);return;
        }
        beforeVideo=position;previousDuration=library.duration(film,episode);
        sourceMs=0;active=plan.choices.get(pick);String path=active.url;
        if(active.embed!=null){openPlatform(run,active.embed);return;}
        playingDownload=path.startsWith("content:")||path.startsWith("file:");
        // Packaged MP4s are local. Missing assets fail at open, but indexing long
        // sample tables on software decoders can take longer than an HTTP request.
        long limit=path.startsWith("asset:")?65000:isHls(Uri.parse(path))?23000:Anime.vost(path)?35000:path.startsWith(FilmArchive.CDN)?18000:7800;
        prepare(Uri.parse(path.startsWith("asset:")?"asset:///"+path.substring(6):path));
        if(active!=null&&player!=null&&!prepared)
            waitForVideo(playingDownload||path.startsWith("asset:")?limit:startupLimit(limit));
    }

    private Uri currentUri;
    private int maxHeight,step=10,intro=85,hideAfter=4000;
    private boolean separatePanel(){return platform!=null&&"yt".equals(platform.source.kind);}
    private void platformSize(){
        if(platform==null||root.getHeight()<=0)return;
        boolean yt=separatePanel();
        int h=root.getHeight(),w=root.getWidth();
        int top=yt&&!inPip?d(64):0, bottom=yt&&!inPip?d(140):0;
        int available=Math.max(1,h-top-bottom);
        int height=Math.min(available,Math.max(d(200),Math.round(w*9/16f)));
        FrameLayout.LayoutParams box=new FrameLayout.LayoutParams(-1,yt?available:height,Gravity.TOP);
        box.topMargin=top+(yt?0:(available-height)/2);
        platform.view.setLayoutParams(box);
    }
    private long startupLimit(long normal){
        return PlaybackHealth.deadline(normal,preferredUrl.isEmpty()&&plan.reserve(active,failed));
    }
    private void waitForVideo(long ms){
        ui.removeCallbacks(timeout);ui.postDelayed(timeout,ms);
    }
    private void openPlatform(int run,Streams.Choice candidate){
        try{
            abandonAudio();
            restoredEmbed=false;
            stalledSince=android.os.SystemClock.elapsedRealtime();
            platform=new EmbedSession(this,candidate,new EmbedSession.Events(){
                public void report(org.json.JSONObject s){if(valid(run)&&platform!=null)platformState(s);}
                public void loadingScripts(){
                    if(valid(run)&&!prepared&&platform!=null&&!platform.ad&&!platform.ready)waitForVideo(startupLimit(27500));
                }
                public void failed(){if(valid(run))fail();}
            });
            root.addView(platform.view,1,new FrameLayout.LayoutParams(-1,-1));
            platformSize();
            touch.setVisibility(View.GONE);
            root.setKeepScreenOn(true);
            if(separatePanel()||Anime.isKodik(active)){setControls(true);center.setVisibility(View.GONE);}
            waitForVideo(startupLimit(24000));
            platform.open(position/1000,maxHeight==0&&library.economy()?480:maxHeight);
        }catch(Exception|LinkageError unavailable){fail();}
    }
    private void platformState(org.json.JSONObject state){
        EmbedSession session=platform;
        if(session==null||finished)return;
        if(state.optBoolean("error")){fail();return;}
        if(!state.optBoolean("ad")&&(Program.reject(state.optString("title"),plan)||
                Trust.reject(state,film.title))){
            if(active!=null)plan.discard(active.url);
            if(prepared)plan.restorePosition(beforeVideo,previousDuration);
            position=beforeVideo;prepared=false;pendingSeek=-1;fail();return;
        }
        long now=android.os.SystemClock.elapsedRealtime();
        // One extra buffering window only after a genuine provider-ready event.
        if(!session.ready&&state.optBoolean("ready")){
            session.ready=true;
            if(!prepared&&!session.ad)waitForVideo(startupLimit(35000));
        }
        if(state.optBoolean("ad")){
            if(!session.ad){
                session.ad=true;session.playing=false;touch.setVisibility(View.GONE);
                waitForVideo(120000);showStatus("",false);transport.setVisibility(View.GONE);
                seek.setEnabled(false);reader.clear();
            }
            return;
        }
        if(session.ad){
            session.ad=false;stalledSince=now;waitForVideo(prepared?16500:startupLimit(35000));
        }
        String stateName=state.optString("state");
        int ms=(int)Math.round(state.optDouble("t",0)*1000);
        int length=(int)Math.round(state.optDouble("len",0)*1000);
        if(length>0&&Program.tooShort(plan,length/1000)){fail();return;}
        if(stateName.equals("ended")){
            if(!prepared||duration<=0||Math.max(session.time,ms)<duration-6000){fail();return;}
            ui.removeCallbacks(timeout);
            finished=true;position=duration;session.playing=false;save(true);
            root.setKeepScreenOn(false);updateTime();refreshPlay();
            if(film.series&&nextCode()>0&&library.autoNext())ui.post(()->{if(session==platform&&finished)nextEpisode();});
            else{playWhenReady=false;setControls(true);}
            return;
        }
        if(!prepared){
            // onPageFinished, loaded metadata and ads are not evidence of video playback.
            if(!state.optBoolean("moved")||ms<=0||length<=0){
                if(state.optBoolean("ready"))center.setVisibility(View.GONE);
                return;
            }
            duration=length;prepared=true;rememberDub();
            if(position>5000&&position<duration-1500&&ms<position-4500&&!restoredEmbed){
                restoredEmbed=true;session.command("seek",position/1000);
                pendingSeek=position;seekRequestedAt=android.os.SystemClock.uptimeMillis();
            }
            if(!playWhenReady)session.command("pause",0);
            showStatus("",false);updateTime();armHide();
            audioButton.setContentDescription("Выбрать озвучку или источник");
        }
        touch.setVisibility(separatePanel()?View.GONE:View.VISIBLE);
        if(separatePanel())transport.setVisibility(View.GONE);
        seek.setEnabled(true);
        if(length>0)duration=length;
        boolean advancing=ms!=session.time;
        if(advancing){
            stalledSince=now;session.time=ms;
            if(pendingSeek>=0&&Math.abs(ms-pendingSeek)<2400)pendingSeek=-1;
        }
        boolean wasPlaying=session.playing;
        session.playing=stateName.equals("playing");
        if(stateName.equals("paused")||!playWhenReady){
            stalledSince=now;ui.removeCallbacks(timeout);
        }else if(advancing||now-stalledSince<1000){
            waitForVideo(15500);
        }else if(now-stalledSince>startupLimit(15500)){fail();return;}
        if(wasPlaying!=session.playing){
            refreshPlay();root.setKeepScreenOn(session.playing);
            if(session.playing)armHide();else if(stateName.equals("paused"))setControls(true);
        }
    }

    private static boolean isHls(Uri url){
        return "https".equals(url.getScheme())&&url.getPath()!=null&&url.getPath().endsWith(".m3u8");
    }
    private void prepare(Uri link){
        try{
            currentUri=link;
            final long started=android.os.SystemClock.elapsedRealtime();
            playbackStage="connecting";firstFrameMs=-1;playbackCode=0;
            final boolean hls=isHls(link),archive=link.toString().startsWith(FilmArchive.CDN),vost=Anime.vost(link.toString());
            androidx.media3.exoplayer.DefaultLoadControl buffering=new androidx.media3.exoplayer.DefaultLoadControl.Builder()
                .setBufferDurationsMs(12000,35000,1000,2500).setTargetBufferBytes(library.economy()?8388608:20971520).build();
            androidx.media3.datasource.DefaultHttpDataSource.Factory net=new androidx.media3.datasource.DefaultHttpDataSource.Factory()
                .setConnectTimeoutMs(vost?9500:hls||archive?6500:4000).setReadTimeoutMs(vost?22000:hls||archive?15000:5200).setAllowCrossProtocolRedirects(false);
            String path=link.getPath()==null?"":link.getPath().toLowerCase(java.util.Locale.ROOT);
            boolean direct="https".equalsIgnoreCase(link.getScheme())&&!hls&&(vost||archive||path.endsWith(".mp4")||path.endsWith(".webm"));
            if(direct){
                PlaybackHealth.BufferWindow window=new PlaybackHealth.BufferWindow();
                window.begin(android.os.SystemClock.uptimeMillis(),false);
                progressive=window;
                net.setTransferListener(new androidx.media3.datasource.TransferListener(){
                    public void onTransferInitializing(androidx.media3.datasource.DataSource s,androidx.media3.datasource.DataSpec spec,boolean remote){}
                    public void onTransferStart(androidx.media3.datasource.DataSource s,androidx.media3.datasource.DataSpec spec,boolean remote){}
                    public void onTransferEnd(androidx.media3.datasource.DataSource s,androidx.media3.datasource.DataSpec spec,boolean remote){}
                    public void onBytesTransferred(androidx.media3.datasource.DataSource s,androidx.media3.datasource.DataSpec spec,boolean remote,int count){
                        if(remote)window.bytes(count);
                    }
                });
            }
            androidx.media3.exoplayer.source.DefaultMediaSourceFactory media=new androidx.media3.exoplayer.source.DefaultMediaSourceFactory(
                new androidx.media3.datasource.DefaultDataSource.Factory(this,direct?
                    ()->new RangeStream(net.createDataSource()):net));
            // Never reset the startup deadline. Keep the next source immediately available.
            final boolean retryHttp=!plan.reserve(active,failed)&&"https".equalsIgnoreCase(link.getScheme());
            media.setLoadErrorHandlingPolicy(new androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy(retryHttp?1:0){
                @Override public long getRetryDelayMsFor(androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo event){
                    if(retryHttp&&event.exception instanceof androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException){
                        androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException problem=
                            (androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)event.exception;
                        if(PlaybackHealth.retryServer(problem.responseCode,event.errorCount,problem.headerFields))return 350;
                    }
                    return androidx.media3.common.C.TIME_UNSET;
                }
            });
            ExoPlayer.Builder builder=testRenderers==null?new ExoPlayer.Builder(this):new ExoPlayer.Builder(this,testRenderers);
            final ExoPlayer current=builder.setMediaSourceFactory(media).setLoadControl(buffering).build();
            player=current;
            final long[] stopAt={android.os.SystemClock.uptimeMillis()+52000};
            if(hls){
                current.addAnalyticsListener(new androidx.media3.exoplayer.analytics.AnalyticsListener(){
                    @Override public void onLoadCompleted(EventTime e,androidx.media3.exoplayer.source.LoadEventInfo info,
                            androidx.media3.exoplayer.source.MediaLoadData data){
                        if(current!=player||screenStopped||finished||current.getPlaybackState()!=Player.STATE_BUFFERING)return;
                        if(info.bytesLoaded<=0)return;
                        ui.removeCallbacks(timeout);
                        ui.postAtTime(timeout,Math.min(stopAt[0],android.os.SystemClock.uptimeMillis()+startupLimit(23000)));
                    }
                });
            }
            current.setVideoSurface(surface);
            current.setAudioAttributes(new androidx.media3.common.AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),false);
            current.setTrackSelectionParameters(current.getTrackSelectionParameters().buildUpon().setPreferredAudioLanguages("ru","rus").setTrackTypeDisabled(C.TRACK_TYPE_TEXT,true).build());
            applyQuality();
            current.addListener(new Player.Listener(){
                @Override public void onRenderedFirstFrame(){
                    if(current!=player||renderedFrame)return;
                    renderedFrame=true;
                    playbackStage="frame";firstFrameMs=android.os.SystemClock.elapsedRealtime()-started;
                    progress.reset();
                    if(prepared)rememberDub();
                }
                @Override public void onPlayerError(PlaybackException reason){
                    if(current==player){
                        playbackStage="error";playbackCode=reason.errorCode;
                        Throwable cause=reason.getCause();
                        if(cause instanceof androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)
                            playbackCode=((androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)cause).responseCode;
                    }
                    if(current==player)ui.post(()->{if(current==player)fail(ServiceRegistry.serviceFailure(reason));});
                }
                @Override public void onCues(androidx.media3.common.text.CueGroup group){
                    if(player!=current||!showingEmbedded)return;
                    StringBuilder words=new StringBuilder();
                    for(androidx.media3.common.text.Cue cue:group.cues)if(cue.text!=null){
                        if(words.length()>0)words.append('\n');
                        words.append(cue.text);
                    }
                    embeddedText=words.toString();updateSubtitle();
                }
                private boolean tracksSeen;
                @Override public void onTracksChanged(androidx.media3.common.Tracks tracks){
                    // Allow decoder initialization only after the video track was actually selected.
                    if(current!=player||prepared||tracksSeen||progressive==null||
                            !tracks.isTypeSelected(C.TRACK_TYPE_VIDEO))return;
                    tracksSeen=true;playbackStage=renderedFrame?"frame":"tracks";
                    // A selected video track is stronger evidence than a pending URL.
                    waitForVideo(plan.reserve(active,failed)?16000:45000);
                }
                @Override public void onVideoSizeChanged(VideoSize size){
                    if(current!=player)return;
                    width=Math.round(size.width*size.pixelWidthHeightRatio);height=size.height;fitVideo();
                }
                @Override public void onIsPlayingChanged(boolean value){
                    if(current==player){refreshPlay();root.setKeepScreenOn(value||current.getPlayWhenReady()&&!finished);}
                }
                @Override public void onPlaybackStateChanged(int state){
                    if(current!=player)return;
                    if(state==Player.STATE_BUFFERING&&prepared){
                        // Continue only on real segment progress, with a bound on each rebuffer.
                        if(progressive!=null){
                            long now=android.os.SystemClock.uptimeMillis();
                            // A fresh seek may need another range request and a decoder preroll.
                            progressive.begin(now,seekRequestedAt==0||now-seekRequestedAt>2000);
                        }
                        if(hls)stopAt[0]=android.os.SystemClock.uptimeMillis()+46000;
                        reader.clear();showStatus("…",false);
                        ui.removeCallbacks(timeout);ui.postDelayed(timeout,"asset".equals(link.getScheme())?65000:startupLimit(hls?23000:archive?18000:vost?15000:9000));
                    }else if(state==Player.STATE_READY){
                        ui.removeCallbacks(timeout);showStatus("",false);
                        duration=(int)Math.max(0,Math.min(Integer.MAX_VALUE,current.getDuration()));
                        seek.setEnabled(duration>0&&current.isCurrentMediaItemSeekable());
                        if(!prepared){
                            if(Program.tooShort(plan,duration/1000)){
                                current.setPlayWhenReady(false);
                                ui.post(()->{if(current==player)fail();});return;
                            }
                            prepared=true;applyAudio(current);
                            if(!current.getCurrentTracks().isTypeSelected(C.TRACK_TYPE_VIDEO)){
                                ui.post(()->{if(current==player)fail();});return;
                            }
                            if(renderedFrame)rememberDub();transport.setVisibility(controls&&!inPip?View.VISIBLE:View.GONE);
                            if(position>0&&duration>0&&position>=duration)seekTo(0);
                            if(playWhenReady&&!screenStopped)start();
                            refreshPlay();updateTime();armHide();
                        }
                    }else if(state==Player.STATE_ENDED){
                        reader.clear();finished=true;pendingSeek=-1;position=duration;root.setKeepScreenOn(false);
                        abandonAudio();save(true);ui.removeCallbacks(timeout);
                        if(film.series&&nextCode()>0&&library.autoNext())ui.post(()->{if(current==player&&finished)nextEpisode();});
                        else{playWhenReady=false;refreshPlay();setControls(true);}
                    }
                }
                @Override public void onPositionDiscontinuity(Player.PositionInfo previous,Player.PositionInfo next,int reason){
                    if(current==player&&reason==Player.DISCONTINUITY_REASON_SEEK)pendingSeek=-1;
                }
            });
            if(position>0)current.setMediaItem(MediaItem.fromUri(link),position);
            else current.setMediaItem(MediaItem.fromUri(link));
            current.prepare();
        }catch(RuntimeException failure){fail();}
    }
    private void applyQuality(){
        if(platform!=null){platform.command("quality",maxHeight==Integer.MAX_VALUE?0:maxHeight);return;}
        if(player==null)return;
        int cap=maxHeight==0?(library.economy()?480:Integer.MAX_VALUE):maxHeight;
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
            .setMaxVideoSize(Integer.MAX_VALUE,cap).setMaxVideoBitrate(cap<=480?1200000:Integer.MAX_VALUE).build());
    }
    private String sourceName(PlayPlan.Pick pick){
        String q=plan.quality(pick.url);
        return q.isEmpty()||pick.title.contains(q)?pick.title:pick.title+" · "+q;
    }
    private void quality(){
        int[] heights={0,360,480,720,1080,2160,Integer.MAX_VALUE};
        String[] titles={library.economy()?"Авто · экономия до 480p":"Авто","До 360p","До 480p","До 720p","До 1080p","До 2160p","Без ограничения"};
        int selected=0;for(int i=0;i<heights.length;i++)if(maxHeight==heights[i])selected=i;
        Format video=player==null?null:player.getVideoFormat();
        // A provider can supply separate files for each quality of one dub.
        if(active!=null&&(Anime.libria(active.url)||Anime.vost(active.url)||
            !plan.quality(active.url).isEmpty()&&!plan.studio(active).isEmpty()&&plan.choices.stream()
                .anyMatch(p->p!=active&&plan.studio(p).equals(plan.studio(active))&&!plan.quality(p.url).isEmpty()))){
            ArrayList<PlayPlan.Pick> available=new ArrayList<>();
            for(PlayPlan.Pick pick:plan.choices)
                if(plan.studio(pick).equals(plan.studio(active)))available.add(pick);
            String[] options=new String[available.size()];
            for(int i=0;i<options.length;i++)options[i]=sourceName(available.get(i));
            new AlertDialog.Builder(this).setTitle("Качество · "+plan.studio(active))
                .setSingleChoiceItems(options,available.indexOf(active),(d,n)->{
                    d.dismiss();PlayPlan.Pick choice=available.get(n);
                    if(choice==active)return;
                    if(prepared)position=currentPosition();
                    preferredUrl=choice.url;failed.remove(preferredUrl);open();
                }).setNegativeButton("Закрыть",null).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle("Адаптивный поток"+(video!=null&&video.height>0?" · "+video.height+"p":""))
            .setSingleChoiceItems(titles,selected,(d,n)->{maxHeight=heights[n];library.prefs.edit().putInt("quality",maxHeight).apply();applyQuality();d.dismiss();})
            .setNegativeButton("Закрыть",null).setNeutralButton("Справка",(d,n)->toast("Ограничение действует при наличии нескольких вариантов качества")).show();
    }
    private void start() {
        if (!prepared || !playWhenReady || screenStopped) return;
        if(player!=null&&player.getPlaybackState()==Player.STATE_BUFFERING)waitForVideo(startupLimit(23000));
        if(platform!=null){platform.command("play",0);stalledSince=android.os.SystemClock.elapsedRealtime();waitForVideo(15500);return;}
        if (!hasAudioFocus) {
            int status = audioManager.requestAudioFocus(audioFocus);
            hasAudioFocus = status == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            if (!hasAudioFocus) {
                if (status == AudioManager.AUDIOFOCUS_REQUEST_FAILED) {
                    playWhenReady = false;
                    toast("Звук занят другим приложением");
                }
                refreshPlay();
                return;
            }
        }
        try {
            player.play();
            try { player.setPlaybackSpeed(speed); }
            catch (RuntimeException ignored) {
                speed = 1f;
                speedButton.setText(speedLabel());
                library.setPlaybackSpeed(speed);
            }
            root.setKeepScreenOn(true);
            refreshPlay();
        } catch (RuntimeException failed) { fail(); }
    }

    private void pause(boolean user) {
        reader.clear();
        if (user) {
            playWhenReady = false;
            abandonAudio();
        }
        if(platform!=null){
            platform.command("pause",0);ui.removeCallbacks(timeout);
            if(prepared){position=currentPosition();save(false);}
        }
        if (player!=null&&player.getPlayWhenReady()) {
            player.pause();
            position = currentPosition();
            save(false);
        }
        if (root == null) return;
        root.setKeepScreenOn(false);
        refreshPlay();
        if (!inPip && !screenStopped) setControls(true);
    }

    private void onAudioFocus(int change) {
        if (change == AudioManager.AUDIOFOCUS_GAIN) {
            hasAudioFocus = true;
            if (playWhenReady) start();
        } else {
            hasAudioFocus = false;
            pause(change == AudioManager.AUDIOFOCUS_LOSS);
        }
    }

    private void abandonAudio() {
        if (audioManager != null && audioFocus != null) audioManager.abandonAudioFocusRequest(audioFocus);
        hasAudioFocus = false;
    }

    private void fail(){fail(false);}
    private void fail(boolean connectionFailed){
        if(error||active==null)return;
        if(prepared)position=currentPosition();
        if(connectionFailed&&!screenStopped&&!isFinishing()&&sourceMs<15000)
            PlaybackHealth.record(library.prefs,active,false,System.currentTimeMillis());
        duration=0;
        pendingStudio="";failed.add(active.url);active=null;preferredUrl="";
        release();showStatus("…",false);
        ui.post(retryOpen);
    }

    private void showStatus(String message, boolean retryable) {
        center.setVisibility(message.isEmpty() || inPip ? View.GONE : View.VISIBLE);
        spinner.setVisibility(!retryable?View.VISIBLE:View.GONE);
        status.setVisibility(retryable?View.VISIBLE:View.GONE);
        status.setText(message);
        transport.setVisibility(!separatePanel()&&controls&&prepared&&message.isEmpty()&&!inPip?View.VISIBLE:View.GONE);
        retry.setVisibility(retryable ? View.VISIBLE : View.GONE);
        if(retryable&&Channels.label(film).isEmpty()){
            boolean options=plan.choices.stream().anyMatch(plan::manualOnly);
            boolean voices=dubs!=null&&dubs.page!=null&&!dubs.page.dubs.isEmpty();
            flicks.setText(options?"Выбрать вручную":voices?"Выбрать озвучку":Inside.LABEL);
            flicks.setOnClickListener(v->{if(options)chooseSource();else if(voices)dubMenu();else Inside.offer(this,film,pair);});
        }
        flicks.setVisibility(retryable ? View.VISIBLE : View.GONE);
    }

    private void release() {
        progress.reset();noted=false;renderedFrame=false;progressive=null;hideFrame();currentUri=null;
        showingEmbedded=false;embeddedText="";
        if(caption!=null)caption.setVisibility(View.GONE);
        reader.clear();
        sourceRequest++;
        if(platform!=null){
            EmbedSession old=platform;platform=null;old.close();
            if(touch!=null)touch.setVisibility(View.VISIBLE);
        }
        if(lookup!=null){lookup.close();lookup=null;searched=false;}
        ui.removeCallbacks(timeout);
        ui.removeCallbacks(retryOpen);
        pendingSeek = -1;
        if (root != null) root.setKeepScreenOn(false);
        if (player != null) {
            ExoPlayer previous=player;player=null;previous.release();
        }
        prepared = false;
    }

    private boolean isPlaying() {
        if(platform!=null)return prepared&&platform.playing&&!platform.ad;
        if (!prepared || player == null) return false;
        try { return player.isPlaying(); } catch (IllegalStateException ignored) { return false; }
    }

    private int currentPosition() {
        if (pendingSeek >= 0) {
            if (android.os.SystemClock.uptimeMillis() - seekRequestedAt < 3200) return pendingSeek;
            pendingSeek = -1;
        }
        if(platform!=null&&prepared)return platform.time;
        if (!prepared || player == null) return position;
        try { return (int)Math.min(Integer.MAX_VALUE,player.getCurrentPosition()); } catch (IllegalStateException ignored) { return position; }
    }

    private void save(boolean completed) {
        if (episode == null || duration <= 0 || !prepared || !completed && finished) return;
        library.progress(film,episode,Math.max(0,position),duration,completed);
        if(plan.numbered){
            if(completed)library.streamComplete(film,Math.max(0,plan.part),film.series&&plan.part<0);
            else library.recordStream(film,Math.max(0,plan.part),position/1000);
        }
        if(film.series){
            int following=completed?nextCode():0;
            library.prefs.edit().putInt("at72:"+film.id,following>0?following:pair).apply();
        }
        lastSave = android.os.SystemClock.uptimeMillis();
    }

    private void refreshPlay() {
        play.setText(isPlaying() ? "Ⅱ" : "▶");
        play.setContentDescription(isPlaying() ? "Пауза" : "Воспроизвести");
    }

    private void toggle() {
        if(error){refreshAll();return;}
        if (!prepared) return;
        if ((platform!=null?platform.playing:player!=null&&player.getPlayWhenReady())&&!finished) {
            pause(true);
        } else {
            playWhenReady = true;
            if (finished) { finished = false; seekTo(0); }
            start();
            armHide();
        }
        refreshPlay();
    }

    private void seekTo(int next) {
        if (!prepared || duration <= 0) return;
        position = Math.max(0, Math.min(next, duration - 1));
        reader.clear();
        pendingSeek = position;
        seekRequestedAt = android.os.SystemClock.uptimeMillis();
        try{if(platform!=null){platform.command("seek",position/1000);platform.time=position;stalledSince=android.os.SystemClock.elapsedRealtime();}else player.seekTo(position);}
        catch(RuntimeException failed){pendingSeek=-1;toast("Перемотка недоступна");return;}
        finished=false;
        updateTime();
        save(false);
    }

    private void seekBy(int offset) { seekTo(currentPosition() + offset); armHide(); }

    private void updateTime() {
        seek.setMax(Math.max(1, duration));
        seek.setProgress(position);
        time.setText(duration<=0 ? format(position) : remainingTime ? "−"+format(duration-position) :
            format(position) + "  /  " + format(duration));
    }

    private String format(int ms) {
        int sec = Math.max(0, ms / 1000);
        return sec < 3600 ? String.format(Locale.ROOT, "%d:%02d", sec / 60, sec % 60)
            : String.format(Locale.ROOT, "%d:%02d:%02d", sec / 3600, sec / 60 % 60, sec % 60);
    }

    private void saveOffline(){
        Library.Episode selected=episode;
        if(downloads.builtIn(selected)||playingDownload){toast("Уже доступно офлайн");return;}
        if(!downloads.canDownload(selected)){toast("Нет прямого файла для загрузки");return;}
        opener.execute(()->{
            String result;
            try{result=downloads.start(film,selected)?(downloads.wifi()?"В очереди по Wi-Fi":"Загрузка началась"):"Уже в загрузках";}
            catch(RuntimeException unavailable){result="Не удалось начать загрузку";}
            String label=result;ui.post(()->{if(!isDestroyed())toast(label);});
        });
    }
    private int nextCode(){
        return Guide.next(PlayPlan.guide(this,film),plan.season,plan.number);
    }
    private void nextEpisode(){
        int n=nextCode();if(n==0){toast("Это последняя серия");return;}
        go(n);
    }
    private void go(int code){
        if(!finished){position=currentPosition();save(false);}
        selectPair(code);
    }

    private float zoom=1;
    private boolean pinching;
    private void fitVideo() {
        if(platform!=null){platformSize();return;}
        if (width <= 0 || height <= 0 || root.getWidth() == 0 || root.getHeight() == 0) return;
        float horizontal = root.getWidth() / (float) width;
        float vertical = root.getHeight() / (float) height;
        float scale = fillScreen && !inPip ? Math.max(horizontal, vertical) : Math.min(horizontal, vertical);
        if(!inPip)scale*=zoom;
        video.setLayoutParams(new FrameLayout.LayoutParams(Math.round(width * scale), Math.round(height * scale), Gravity.CENTER));
    }

    private void settings(){
        ui.removeCallbacks(hideControls);
        List<String> menu=new ArrayList<>();List<Runnable> run=new ArrayList<>();
        if(platform==null){menu.add("Скорость  ·  "+speedLabel());run.add(this::chooseSpeed);
        menu.add("Качество");run.add(this::quality);
        menu.add(fillScreen?"Вписать в экран":"Заполнить экран");run.add(()->{fillScreen=!fillScreen;zoom=1;library.setFillScreen(fillScreen);fitVideo();});}
        else if("rt".equals(platform.source.kind)){menu.add("Качество");run.add(this::quality);}
        if(film.series){
            menu.add(film.splitMovie?"Следующая часть":"Следующая серия");run.add(this::nextEpisode);
            if(!film.splitMovie){
                menu.add("Пропустить заставку");
                run.add(()->{
                    Segments m=active==null?null:plan.markers.get(active.url);
                    int pos=currentPosition();
                    if(m!=null&&m.opening!=null&&m.opening.valid(duration)&&pos>=m.opening.start&&pos<m.opening.end)
                        seekTo(m.opening.end);
                    else seekBy(intro*1000);
                });
            }
        }
        if(film.series&&!film.splitMovie){menu.add("Автопропуск заставок");run.add(this::skipPrefs);}
        menu.add("Картинка в картинке");run.add(this::enterPip);
        menu.add("Таймер сна");run.add(this::timer);
        menu.add("Заблокировать экран");run.add(this::lockControls);
        if(!plan.numbered&&downloads.canDownload(episode)){menu.add("Скачать");run.add(this::saveOffline);}
        new AlertDialog.Builder(this).setTitle("Плеер").setItems(menu.toArray(new String[0]),(dlg,i)->run.get(i).run()).setOnDismissListener(d->armHide()).show();
    }

    private void chooseSpeed() {
        float[] values = {.5f, .75f, 1, 1.25f, 1.5f, 2};
        String[] items = {"0,5×", "0,75×", "1×", "1,25×", "1,5×", "2×"};
        new AlertDialog.Builder(this).setTitle("Скорость").setItems(items, (dialog, which) -> {
            speed = values[which];
            if (prepared && player!=null) {
                try { player.setPlaybackSpeed(speed); }
                catch (RuntimeException ignored) { speed = 1; toast("Скорость недоступна для этого видео"); }
            }
            speedButton.setText(speedLabel());
            library.setPlaybackSpeed(speed);
        }).show();
    }

    private void wrongVideo(PlayPlan.Pick pick){
        if(pick==null||active!=pick||pick.embed==null)return;
        plan.hide(pick,beforeVideo,previousDuration);
        failed.add(pick.url);preferredUrl="";active=null;
        position=beforeVideo;duration=0;pendingSeek=-1;
        playWhenReady=true;finished=false;open();
    }
    private void chooseSource(){
        ui.removeCallbacks(hideControls);
        ArrayList<PlayPlan.Pick> picks=new ArrayList<>(plan.choices);
        ArrayList<String> names=new ArrayList<>();names.add("Автоматически");names.add(Inside.LABEL);
        boolean channel=!Channels.label(film).isEmpty();
        if(channel)names.add(Channels.label(film)+" · сезон "+plan.season+", серия "+plan.number);
        PlayPlan.Pick shown=active;
        int skip=shown!=null&&shown.embed!=null?names.size():-1;
        if(skip>=0)names.add("Не то видео · пропустить");
        final int offset=names.size();
        int selected=0;
        for(PlayPlan.Pick p:picks){names.add((plan.manualOnly(p)?"Вручную · ":"")+sourceName(p));if(active==p)selected=names.size()-1;}
        names.add("Добавить ссылку");names.add("Любимая озвучка");names.add("Провайдеры видео");
        if(dubs!=null)names.add("Озвучка");
        new AlertDialog.Builder(this).setTitle("Источник").setSingleChoiceItems(names.toArray(new String[0]),selected,(dlg,n)->{
            dlg.dismiss();
            if(n==skip){wrongVideo(shown);return;}
            if(dubs!=null&&n==picks.size()+offset+3){dubMenu();return;}
            if(n==picks.size()+offset+2){Sources.providers(this,this::refreshAll);return;}
            if(n==1){Inside.offer(this,film,pair);return;}
            if(channel&&n==2){Inside.channel(this,film,pair);return;}
            if(n==picks.size()+offset){Sources.edit(this,film,plan.season,plan.number);return;}
            if(n==picks.size()+offset+1){V7.voice(this);return;}
            if(prepared)position=currentPosition();
            if(n==0){plan=new PlayPlan(library,film,pair,null);retryAll();return;}
            preferredUrl=picks.get(n-offset).url;
            failed.remove(preferredUrl);playWhenReady=true;open();
        }).setOnDismissListener(d->armHide()).show();
    }
    void attach(String url){
        position=currentPosition();plan=new PlayPlan(library,film,pair,url);retryAll();
    }
    private String embeddedText="";
    private boolean showingEmbedded;
    private void stopEmbedded(){
        showingEmbedded=false;embeddedText="";
        if(player!=null)player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT,true).build());
    }
    private String audioKey(){return "audio72:"+film.id+":"+episode.id+":"+(active==null?0:active.url.hashCode());}

    private static final class Sound {
        final Tracks.Group group;final int index;
        Sound(Tracks.Group g,int i){group=g;index=i;}
        String lang(){String s=group.getTrackFormat(index).language;return s==null?"und":s;}
        void apply(ExoPlayer p){
            p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon()
                .setOverrideForType(new TrackSelectionOverride(group.getMediaTrackGroup(),index)).build());
        }
    }
    private List<Sound> sounds(){
        List<Sound> list=new ArrayList<>();
        for(Tracks.Group g:player.getCurrentTracks().getGroups())if(g.getType()==C.TRACK_TYPE_AUDIO){
            for(int i=0;i<g.length;i++)if(g.isTrackSupported(i))list.add(new Sound(g,i));
        }
        return list;
    }
    private void applyAudio(ExoPlayer current){
        List<Sound> options=sounds();
        String[] languages=new String[options.size()];String selected=null;
        for(int i=0;i<languages.length;i++){
            Sound t=options.get(i);languages[i]=t.lang();
            if(t.group.isTrackSelected(t.index))selected=t.lang();
        }
        int saved=library.prefs.getInt(audioKey(),-1);
        int best=AudioChoice.best(languages,saved);
        if(saved<0||saved>=languages.length){
            String studio=library.prefs.getString("studio","").trim();
            for(int i=0;i<options.size();i++){
                Sound sound=options.get(i);Format fmt=sound.group.getTrackFormat(sound.index);
                if(Rules.studioScore(fmt.label,studio)>0&&(AudioChoice.russian(sound.lang())||best<0)){best=i;break;}
            }
        }
        if(best>=0){
            Sound t=options.get(best);
            if(!t.group.isTrackSelected(t.index))t.apply(current);
            selected=languages[best];
        }
        updateAudioLabel(selected);
    }

    private void updateAudioLabel(String code){
        audioButton.setText(AudioChoice.russian(code)?"RU":"");
        audioButton.setContentDescription("Озвучка · "+AudioChoice.name(code));
    }

    private String speedLabel(){return speed==1f?"1×":String.valueOf(speed).replace('.',',')+"×";}

    private void episodeMenu(){
        WatchUi.sheet(this,film,pair,n->{if(n!=pair)go(n);});
    }

    private void timer(){
        int[] minutes={15,30,45,60,90,0};
        String heading=sleepAt==0?"Таймер сна":"Осталось "+Math.max(1,(sleepAt-android.os.SystemClock.uptimeMillis()+59999)/60000)+" мин";
        new AlertDialog.Builder(this).setTitle(heading)
            .setItems(new String[]{"15 минут","30 минут","45 минут","1 час","1 ч 30 мин","Отключить"},(dlg,n)->{
                ui.removeCallbacks(sleepNow);sleepAt=0;
                if(minutes[n]>0){
                    sleepAt=android.os.SystemClock.uptimeMillis()+minutes[n]*60000L;
                    ui.postAtTime(sleepNow,sleepAt);
                    showPreview("Пауза через "+minutes[n]+" мин");
                }else showPreview("Таймер отключён");
            }).show();
    }

    private void audioTracks() {
        if(dubs!=null){dubMenu();return;}
        if(platform!=null){chooseSource();return;}
        try{showAudioTracks();}catch(RuntimeException failure){toast("Звуковые дорожки недоступны");}
    }

    private void selectSound(ExoPlayer owner,Sound track,int slot){
        if(!prepared||owner==null||owner!=player||!owner.getCurrentTracks().getGroups().contains(track.group))return;
        track.apply(owner);
        library.prefs.edit().putInt(audioKey(),slot).apply();
        updateAudioLabel(track.lang());showPreview(AudioChoice.name(track.lang()));
    }
    private void showAudioTracks(){
        if(!prepared){toast("Подожди, пока видео загрузится");return;}
        final ExoPlayer owner=player;
        List<Sound> options=sounds();int selected=-1;
        String[] names=new String[options.size()];
        for(int i=0;i<names.length;i++){
            Sound t=options.get(i);Format f=t.group.getTrackFormat(t.index);
            if(t.group.isTrackSelected(t.index))selected=i;
            names[i]=(i+1)+"   "+AudioChoice.name(t.lang())+(episode.id.equals("caminandes-1")&&AudioChoice.russian(t.lang())?" · аудиоописание":
                film.dub&&AudioChoice.russian(t.lang())?" · синтез":"")+
                (f.label==null?"":" · "+f.label)+(f.channelCount>0?" · "+f.channelCount+" кан.":"");
        }
        if(options.isEmpty()){toast("Нет доступных звуковых дорожек");return;}
        new AlertDialog.Builder(this).setTitle("Звуковая дорожка").setSingleChoiceItems(names,selected,(dialog,n)->{
            selectSound(owner,options.get(n),n);
            dialog.dismiss();
        }).setNeutralButton("Субтитры",(d,n)->subtitleMenu()).setNegativeButton("Закрыть",null).show();
    }

    private void subtitleMenu() {
        List<String> items = new ArrayList<>();
        items.add("Открыть файл SRT или VTT");
        boolean russian = film.dub || film.id.equals("sintel") || film.id.equals("tears-of-steel") || episode.id.equals("caminandes-1");
        if (russian) items.add("Русские субтитры");
        if (!captions.isEmpty()) {
            items.add("Задержка " + (subtitleOffset / 1000f) + " с");
            items.add(reader.enabled()?"Отключить чтение":"Читать по-русски вслух");
            items.add("Перевести на русский");
            items.add("Выключить субтитры");
        }
        final int start=items.size();
        final ExoPlayer owner=player;
        List<TrackSelectionOverride> tracks=new ArrayList<>();
        if(prepared&&owner!=null)for(Tracks.Group g:owner.getCurrentTracks().getGroups()){
            if(g.getType()!=C.TRACK_TYPE_TEXT)continue;
            for(int i=0;i<g.length;i++){
                Format fmt=g.getTrackFormat(i);
                if(!g.isTrackSupported(i))continue;
                String mime=fmt.sampleMimeType;
                if("application/pgs".equals(mime)||"application/dvbsubs".equals(mime)||"application/vobsub".equals(mime))continue;
                tracks.add(new TrackSelectionOverride(g.getMediaTrackGroup(),i));
                items.add((g.isTrackSelected(i)?"✓  ":"")+AudioChoice.name(fmt.language)+(fmt.label==null?"":" · "+fmt.label));
            }
        }
        if(showingEmbedded)items.add("Выключить субтитры");
        new AlertDialog.Builder(this).setTitle("Субтитры").setItems(items.toArray(new String[0]), (dialog, which) -> {
            if(which>=start){
                if(owner==null||owner!=player)return;
                reader.close();subtitleRequest++;captions.clear();embeddedText="";
                library.subtitles(film,episode,"");
                if(which-start<tracks.size()){
                    showingEmbedded=true;
                    owner.setTrackSelectionParameters(owner.getTrackSelectionParameters().buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT,false).setOverrideForType(tracks.get(which-start)).build());
                }else stopEmbedded();
                updateSubtitle();return;
            }
            if (which == 0) {
                Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                startActivityForResult(picker, 44);
            } else if (russian && which == 1) {
                loadSubtitles(Uri.parse("asset:subtitles/"+(episode.id.equals("caminandes-1")?episode.id:film.id)+"-ru.srt"), true);
            } else if (which == (russian ? 2 : 1)) {
                String[] options = {"−2 с", "−1 с", "−0,5 с", "Без задержки", "+0,5 с", "+1 с", "+2 с"};
                int[] offsets = {-2000, -1000, -500, 0, 500, 1000, 2000};
                new AlertDialog.Builder(this).setTitle("Задержка субтитров")
                    .setItems(options, (d, index) -> subtitleOffset = offsets[index]).show();
            } else if(which==(russian?3:2)){
                if(reader.enabled())reader.toggle();
                else new AlertDialog.Builder(this).setTitle("Чтение субтитров")
                    .setMessage("Нужны русские субтитры и установленный русский голос Android. Во время реплик оригинал станет тише. Для другого языка сначала выбери перевод в меню субтитров.")
                    .setPositiveButton("Включить",(dlg,n)->reader.toggle()).setNegativeButton("Назад",null).show();
            } else if(which==(russian?4:3)){
                askTranslation();
            } else {
                reader.close();
                subtitleRequest++;
                captions.clear();
                caption.setVisibility(View.GONE);
                library.subtitles(film, episode, "");
            }
        }).show();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != 44 || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri source = data.getData();
        try { getContentResolver().takePersistableUriPermission(source, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
        catch (SecurityException ignored) {}
        loadSubtitles(source, true);
    }

    private static final Pattern TIMING = Pattern.compile("(?:([0-9]{1,2}):)?([0-9]{2}):([0-9]{2})[,.]([0-9]{3})");
    private static final class Cue {
        final int start, end;
        final String text;
        Cue(int start, int end, String text) { this.start = start; this.end = end; this.text = text; }
    }

    private java.util.concurrent.Future<?> translation;
    private void askTranslation(){
        if(captions.isEmpty())return;
        pause(true);
        EditText url=new EditText(this);url.setSingleLine(true);url.setInputType(17);
        url.setHint("https://…/translate");url.setText(library.prefs.getString("translate7",""));
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Перевод субтитров")
            .setMessage("Нужен свой сервер LibreTranslate без ключа. При подтверждении ему отправится весь текст открытых субтитров. Видео останется на устройстве. Перевод действует до смены файла или серии.")
            .setView(url).setNegativeButton("Отмена",null).setPositiveButton("Отправить текст",null).create();
        d.show();d.getButton(-1).setOnClickListener(v->{
            String endpoint=url.getText().toString().trim();
            if(!CaptionTranslation.endpoint(endpoint)){url.setError("Укажи адрес HTTPS с окончанием /translate");return;}
            d.dismiss();library.prefs.edit().putString("translate7",endpoint).apply();
            final List<Cue> source=new ArrayList<>(captions);
            final int request=++subtitleRequest;
            AlertDialog progress=new AlertDialog.Builder(this).setTitle("Перевод на русский")
                .setMessage("Подготовка…").setNegativeButton("Отменить",(dlg,k)->cancelTranslation(request)).create();
            progress.setOnCancelListener(dlg->cancelTranslation(request));progress.show();
            translation=V7.io.submit(()->{
                try{
                    List<String> text=new ArrayList<>();for(Cue cue:source)text.add(cue.text);
                    List<String> result=CaptionTranslation.russian(text,json->CaptionTranslation.send(endpoint,json),
                            count->ui.post(()->{if(progress.isShowing())progress.setMessage(count+" из "+source.size());}));
                    List<Cue> translated=new ArrayList<>();
                    for(int n=0;n<result.size();n++){
                        Cue old=source.get(n);translated.add(new Cue(old.start,old.end,result.get(n)));
                    }
                    ui.post(()->{
                        if(isDestroyed()||isFinishing()||!progress.isShowing())return;
                        progress.dismiss();if(request!=subtitleRequest)return;
                        reader.clear();captions=translated;updateSubtitle();toast("Перевод готов. В меню субтитров можно включить чтение.");
                    });
                }catch(Exception err){
                    ui.post(()->{
                        if(isDestroyed()||!progress.isShowing())return;
                        progress.dismiss();if(request==subtitleRequest)toast("Перевод не получен. Исходные субтитры сохранены.");
                    });
                }
            });
        });
    }
    private void cancelTranslation(int request){
        if(request==subtitleRequest){subtitleRequest++;if(translation!=null)translation.cancel(true);}
    }

    private void loadSubtitles(Uri uri, boolean notify) {
        int request = ++subtitleRequest;
        new Thread(() -> {
            List<Cue> found = new ArrayList<>();
            try (InputStream file = "asset".equals(uri.getScheme())
                    ? getAssets().open(uri.getSchemeSpecificPart()) : getContentResolver().openInputStream(uri)) {
                if (file == null) throw new java.io.IOException("No subtitles");
                byte[] data = Library.readLimited(file, 4 * 1024 * 1024);
                String raw = new String(data, StandardCharsets.UTF_8);
                if (raw.indexOf('\ufffd') >= 0) raw = new String(data, java.nio.charset.Charset.forName("windows-1251"));
                for (String block : raw.replace("\r", "").split("\n[ \\t]*\n")) {
                    int arrow = block.indexOf("-->");
                    int lineEnd = block.indexOf('\n', arrow);
                    if (arrow < 0 || lineEnd < 0) continue;
                    int begin = block.lastIndexOf('\n', arrow) + 1;
                    Matcher timestamps = TIMING.matcher(block.substring(begin, lineEnd));
                    if (!timestamps.find()) continue;
                    int start = timestamp(timestamps);
                    if (!timestamps.find()) continue;
                    int end = timestamp(timestamps);
                    String words = block.substring(lineEnd + 1).replaceAll("<[^>]*>", "").trim();
                    if (!words.isEmpty() && end > start) found.add(new Cue(start, end, words));
                }
                found.sort(Comparator.comparingInt(cue -> cue.start));
            } catch (Exception ignored) {}
            ui.post(() -> {
                if (request != subtitleRequest || isDestroyed()) return;
                if (found.isEmpty()) { if (notify) toast("Не удалось прочитать SRT или VTT"); return; }
                reader.clear();
                stopEmbedded();captions = found;
                if (notify) { library.subtitles(film, episode, uri.toString()); toast("Субтитры добавлены"); }
                updateSubtitle();
            });
        }, "kadr-subtitles").start();
    }

    private static int timestamp(Matcher match) {
        return (match.group(1) == null ? 0 : Integer.parseInt(match.group(1)) * 3600000)
            + Integer.parseInt(match.group(2)) * 60000 + Integer.parseInt(match.group(3)) * 1000
            + Integer.parseInt(match.group(4));
    }

    private void updateSubtitle() {
        int time = position - subtitleOffset;
        String message = showingEmbedded?embeddedText:"";
        int lo=0,hi=captions.size();
        while(lo<hi){int mid=(lo+hi)>>>1;if(captions.get(mid).start<=time)lo=mid+1;else hi=mid;}
        if(lo>0&&captions.get(lo-1).end>time){
            Cue cue=captions.get(lo-1);
            message=cue.text;
            if(player!=null&&reader.enabled() && pendingSeek<0 && isPlaying())reader.cue(player,cue.start,cue.end-time,message,speed);
            else reader.clear();
        } else reader.clear();
        if (!message.contentEquals(caption.getText())) caption.setText(message);
        int visible = message.isEmpty() || inPip ? View.GONE : View.VISIBLE;
        if (caption.getVisibility() != visible) caption.setVisibility(visible);
    }

    private void rotate() {
        boolean landscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        setRequestedOrientation(landscape ? ActivityInfo.SCREEN_ORIENTATION_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }

    @Override protected void onUserLeaveHint(){
        super.onUserLeaveHint();
        if(library!=null&&library.prefs.getBoolean("pipHome87",false)&&!inPip&&!isFinishing()&&
              !screenStopped&&prepared&&player!=null&&isPlaying()&&hasWindowFocus()&&
              getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE))
            enterPip();
    }

    private void enterPip() {
        if (!getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            toast("Устройство не поддерживает режим окна");
            return;
        }
        if (!prepared) return;
        Rational ratio = width > 0 && height > 0 && width / (float) height < 2.39f && width / (float) height > .42f
            ? new Rational(width, height) : new Rational(16, 9);
        try { enterPictureInPictureMode(new PictureInPictureParams.Builder().setAspectRatio(ratio).build()); }
        catch (RuntimeException unavailable) { toast("Режим окна пока недоступен"); }
    }

    @Override public void onPictureInPictureModeChanged(boolean active, Configuration config) {
        super.onPictureInPictureModeChanged(active, config);
        inPip = active;
        setControls(!active);
        ((View) lock.getTag()).setVisibility(locked && !active ? View.VISIBLE : View.GONE);
        if (active) center.setVisibility(View.GONE);
        else if (error) showStatus("Видео недоступно", true);
        fitVideo();
        updateSubtitle();
    }

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        immersive();
        fitVideo();
    }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) immersive();
    }

    private void immersive() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                controller.hide(WindowInsets.Type.systemBars());
            }
        } else getWindow().getDecorView().setSystemUiVisibility(5894);
    }

    @Override protected void onStart() {
        super.onStart();
        if (screenStopped) {
            screenStopped = false;
            if (surface != null && !finished && !error) open();
        }
    }

    @Override protected void onStop() {
        if (!inPip) {
            position = currentPosition();
            save(false);
            screenStopped = true;
            if(dubs!=null&&dubs.menu!=null)dubs.menu.dismiss();
            abandonAudio();
            release();
        }
        super.onStop();
        if(!isChangingConfigurations())new Cloud(this).auto(true,null);
    }

    @Override protected void onDestroy() {
        cancelRace();clearDubs();reader.close();
        if(library!=null)library.addWatch((int)(watchedMs/1000));
        ui.removeCallbacksAndMessages(null);
        release();
        abandonAudio();
        if(translation!=null)translation.cancel(true);
        opener.shutdownNow();previews.shutdownNow();
        if (receiverRegistered) unregisterReceiver(headphoneReceiver);
        if (surface != null) { surface.release(); surface = null; }
        super.onDestroy();
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture texture, int w, int h) {
        if (surface != null) surface.release();
        surface = new Surface(texture);
        if(!error)open();
    }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int w, int h) {}
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
        if (surface != null) {
            position = currentPosition();
            save(false);
            release();
            surface.release();
            surface = null;
        }
        return true;
    }
    @Override public void onSurfaceTextureUpdated(SurfaceTexture texture) {}

    private final java.util.concurrent.ExecutorService previews=java.util.concurrent.Executors.newSingleThreadExecutor();
    private ImageView thumbnail;
    private long lastFrame;
    private int frameRequest;
    private boolean decoding;
    private void previewFrame(int ms){
        if(currentUri==null||inPip||locked||decoding||previews.isShutdown())return;
        String scheme=currentUri.getScheme();
        if(!"asset".equals(scheme)&&!"content".equals(scheme)&&!"file".equals(scheme))return;
        long t=android.os.SystemClock.elapsedRealtime();if(t-lastFrame<210)return;lastFrame=t;
        final int token=++frameRequest;
        Uri uri=currentUri;decoding=true;
        previews.execute(()->{
            android.media.MediaMetadataRetriever grab=new android.media.MediaMetadataRetriever();
            android.graphics.Bitmap frame=null;
            try{
                if("asset".equals(scheme)){
                    try(android.content.res.AssetFileDescriptor afd=getAssets().openFd(uri.getPath().substring(1))){
                        grab.setDataSource(afd.getFileDescriptor(),afd.getStartOffset(),afd.getLength());
                    }
                }else grab.setDataSource(this,uri);
                if(android.os.Build.VERSION.SDK_INT>=27)frame=grab.getScaledFrameAtTime(ms*1000L,android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC,384,216);
            }catch(Exception ignored){}finally{try{grab.release();}catch(Exception ignored){}}
            android.graphics.Bitmap value=frame;
            ui.post(()->{
                decoding=false;
                if(token!=frameRequest||isDestroyed()||value==null||inPip||!uri.equals(currentUri))return;
                thumbnail.setImageBitmap(value);thumbnail.setVisibility(View.VISIBLE);
            });
        });
    }
    private void hideFrame(){
        frameRequest++;
        if(thumbnail!=null){thumbnail.setVisibility(View.GONE);thumbnail.setImageDrawable(null);}
    }
    private void showPreview(String value) {
        if (inPip || preview == null) return;
        preview.setText(value);
        preview.setVisibility(View.VISIBLE);
        ui.removeCallbacks(hidePreview);
        ui.postDelayed(hidePreview, 900);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event);
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_SPACE:
                if (event.getRepeatCount() == 0) toggle();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                pause(true); return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY:
                if (!isPlaying()) toggle();
                return true;
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                seekBy(-1000*step); return true;
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                seekBy(1000*step); return true;
            default: return super.dispatchKeyEvent(event);
        }
    }

    private void toast(String value) { Toast.makeText(this, value, Toast.LENGTH_SHORT).show(); }

    private final class AudibleGesture extends GestureDetector.SimpleOnGestureListener {
        final GestureDetector detector = new GestureDetector(PlayerActivity.this, this);
        final AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        float initialBrightness;
        int initialVolume, initialPosition, scrubTarget, direction;
        void begin(MotionEvent event) {
            initialPosition = currentPosition();
            direction = 0;
            scrubTarget = -1;
            initialBrightness = getWindow().getAttributes().screenBrightness;
            if (initialBrightness <= 0) initialBrightness = .55f;
            initialVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        }
        @Override public boolean onDown(MotionEvent event) { return true; }
        @Override public boolean onSingleTapConfirmed(MotionEvent event) { setControls(!controls); return true; }
        @Override public boolean onDoubleTap(MotionEvent event) {
            if (!locked && prepared) {
                if(event.getX()>root.getWidth()*.35 && event.getX()<root.getWidth()*.65){toggle();setControls(true);return true;}
                if(duration<=0)return true;
                boolean forward = event.getX() >= root.getWidth() / 2f;
                seekBy((forward?1000:-1000)*step);
                showPreview((forward?"+":"−")+step+" сек");
            }
            return true;
        }
        @Override public boolean onScroll(MotionEvent down, MotionEvent current, float dx, float dy) {
            if (locked || down == null || !library.prefs.getBoolean("swipe",true)) return false;
            float horizontal = current.getX() - down.getX();
            float vertical = current.getY() - down.getY();
            if (direction == 0) direction = Math.abs(horizontal) > Math.abs(vertical) ? 1 : 2;
            if (direction == 1) {
                if (!prepared || duration <= 0) return false;
                int range = Math.min(180000, duration);
                scrubTarget = Math.max(0, Math.min(duration - 1, initialPosition + Math.round(horizontal * range / root.getWidth())));
                showPreview(format(scrubTarget));previewFrame(scrubTarget);
                return true;
            }
            float progress = (down.getY() - current.getY()) / Math.max(d(140), root.getHeight() * .6f);
            if (down.getX() >= root.getWidth() / 2f) {
                int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                int level = Math.max(0, Math.min(max, initialVolume + Math.round(progress * max)));
                try{
                    if (level != audio.getStreamVolume(AudioManager.STREAM_MUSIC))
                        audio.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0);
                    showPreview("Звук "+Math.round(100f*level/Math.max(1,max))+"%");
                }catch(SecurityException blocked){toast("Используй кнопки громкости");}
            } else {
                WindowManager.LayoutParams params = getWindow().getAttributes();
                params.screenBrightness = Math.max(.08f, Math.min(1f, initialBrightness + progress));
                getWindow().setAttributes(params);
                showPreview("Яркость " + Math.round(params.screenBrightness * 100f) + "%");
            }
            return true;
        }

        boolean boosted;
        ExoPlayer boostedPlayer;
        @Override public void onLongPress(MotionEvent event){
            if(platform!=null||locked||!isPlaying()||direction!=0||speed>=2f||!library.prefs.getBoolean("hold",true))return;
            try{
                player.setPlaybackSpeed(2f);
                boostedPlayer=player; boosted=true;
                showPreview("2×   ·   удерживай");
            }catch(RuntimeException ignored){}
        }
        boolean end(boolean commit) {
            if(boosted){
                boosted=false;
                if(boostedPlayer!=null&&boostedPlayer==player){
                    try{player.setPlaybackSpeed(speed);}
                    catch(RuntimeException ignored){}
                }
                boostedPlayer=null;
                showPreview(speedLabel());
                return true;
            }
            hideFrame();
            int target = scrubTarget;
            scrubTarget = -1;
            if (target < 0) return false;
            if (commit) seekTo(target);
            return true;
        }
    }
}
