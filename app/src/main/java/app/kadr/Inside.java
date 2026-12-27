package app.kadr;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import java.util.*;

import static app.kadr.V7.*;

/** Non-exported screen for a provider-controlled player. No native JS interface or URL intents. */
public final class Inside extends Activity {
    static final String LABEL="Flicksbar · kinopoisk.me";
    static void offer(Activity host, Library.Film f, int pair){
        String kp=Ids.get(host,f.id)[0];
        if(kp.isEmpty()){
            V7.bindAndPlay(host,f,id->confirm(host,f.title,id,f.series&&!f.splitMovie,pair));
        }else confirm(host,f.title,kp,f.series&&!f.splitMovie,pair);
    }
    static void confirm(Activity host,String title,String id,boolean series,int pair){
        if(!alive(host)||!Rules.ID.matcher(id).matches())return;
        String note=series&&pair>0?"\nВыбери сезон "+(pair/10000)+" и серию "+(pair%10000)+" в плеере сайта.":"";
        new AlertDialog.Builder(host).setTitle("Открыть Flicksbar?")
            .setMessage("Сайт получит ID Кинопоиска "+id+". Возможна реклама."+note)
            .setNegativeButton("Отмена",null).setPositiveButton("Открыть",(d,k)->{
                if(!alive(host))return;
                host.startActivity(new Intent(host,Inside.class).putExtra("kp",id).putExtra("name",title)
                    .putExtra("series",series).putExtra("s",pair/10000).putExtra("e",pair%10000));
            }).show();
    }
    static void channel(Activity host,Library.Film f,int pair){
        if(!alive(host)||Channels.label(f).isEmpty())return;
        host.startActivity(new Intent(host,Inside.class).putExtra("channel",f.source).putExtra("name",f.title)
            .putExtra("series",true).putExtra("s",pair/10000).putExtra("e",pair%10000));
    }
    private String kp,name,channel,playerUrl,brand;
    private java.util.concurrent.Future<?> request;
    private boolean frameRequested;
    private String origin(){return "https://"+getPackageName()+"/";}
    private boolean firstChannel(){return channel!=null&&channel.startsWith(Channels.FIRST+"/movies/");}
    private boolean allow(String url){
        if(firstChannel())return playerUrl!=null&&playerUrl.equals(url);
        return channel==null?Rules.allow(url,kp,series):origin().equals(url);
    }
    private int season,number;
    private boolean series,cinema;
    private FrameLayout root,stage;
    private LinearLayout bar,buttons;
    private TextView status;
    private WebView web;
    private View video;
    private WebChromeClient.CustomViewCallback closeVideo;
    private ProgressBar progress;
    private int gen,checked;
    private int lastError;
    
    private TextView failure;
    private final Handler ui=new Handler(Looper.getMainLooper());

    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        Intent i=getIntent();kp=i.getStringExtra("kp");name=i.getStringExtra("name");
        series=i.getBooleanExtra("series",false);
        season=i.getIntExtra("s",0);number=i.getIntExtra("e",0);
        channel=i.getStringExtra("channel");
        brand=channel==null?"Flicksbar":Channels.label(channel);
        if(name==null||brand.isEmpty()||(channel==null?(kp==null||!Rules.ID.matcher(kp).matches()):
            (!series||season<1||season>999||number<1||number>9999))){finish();return;}
        getWindow().setStatusBarColor(Color.BLACK);getWindow().setNavigationBarColor(Color.BLACK);
        root=new FrameLayout(this);root.setBackgroundColor(Color.BLACK);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            if(Build.VERSION.SDK_INT>=30)v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());return insets;});
        LinearLayout stack=col(this);root.addView(stack);
        bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);bar.setPadding(dp(this,8),dp(this,5),dp(this,8),dp(this,4));
        TextView back=btn(this,"‹",false,v->onBackPressed());back.setContentDescription("Назад");back.setTextSize(25);bar.addView(back,lp(dp(this,44),dp(this,46),0,this));
        TextView title=text(this,name,17,PAPER);title.setMaxLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setPadding(dp(this,12),0,dp(this,8),0);
        bar.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        bar.addView(btn(this,"Экран",false,v->{cinema=true;bars();}));stack.addView(bar);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        stack.addView(progress,lp(-1,dp(this,3),0,this));
        stage=new FrameLayout(this);stage.setBackgroundColor(Color.BLACK);
        stack.addView(stage,new LinearLayout.LayoutParams(-1,0,1));
        status=text(this,"",13,MUTED);status.setMaxLines(3);status.setPadding(dp(this,14),dp(this,6),dp(this,14),dp(this,6));stack.addView(status);
        buttons=new LinearLayout(this);buttons.setPadding(dp(this,8),0,dp(this,8),dp(this,9));
        buttons.addView(btn(this,"Назад в Кадр",false,v->finish()),new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams rp=lp(-2,-2,0,this);rp.leftMargin=dp(this,7);
        buttons.addView(btn(this,"Обновить",false,v->load()),rp);
        stack.addView(buttons);
        setContentView(root);root.requestApplyInsets();bars();load();
    }
    private String help(){
        if(channel!=null)return brand+"  ·  Сезон "+season+"  ·  Серия "+number;
        String s=settings(this).getString("studio","");
        if(season>0)return "Flicksbar  ·  Выбери сезон "+season+" и серию "+number+(s.isEmpty()?"":"  ·  "+s);
        return "Flicksbar  ·  "+(series?"Сезон и звук в меню плеера":"Звук в меню плеера")+(s.isEmpty()?"":"  ·  "+s);
    }
    private void bars(){
        int g=cinema||video!=null?View.GONE:View.VISIBLE;
        bar.setVisibility(g);buttons.setVisibility(g);status.setVisibility(g);
        getWindow().getDecorView().setSystemUiVisibility(g==View.GONE?5894:0);
    }
    private void load(){
        clearPage();
        if(failure!=null){stage.removeView(failure);failure=null;}
        final int token=++gen;lastError=0;
        status.setText("Открываю "+brand+"…");progress.setProgress(0);progress.setVisibility(View.VISIBLE);
        if(channel==null){openWeb(token,Rules.link(kp,series));return;}
        progress.setIndeterminate(true);
        request=V7.io.submit(()->{
            String result="";
            try{result=Channels.resolve(channel,season,number,Channels::read);}catch(Exception unavailable){}
            final String link=result;
            ui.post(()->{
                if(!alive(this)||token!=gen)return;
                request=null;
                if(link.isEmpty()){fail(token,"Не удалось открыть серию");return;}
                openWeb(token,link);
            });
        });
        ui.postDelayed(()->{
            if(token==gen&&request!=null)fail(token,"Сайт долго не отвечает");
        },36000);
    }
    private void openWeb(int token,String url){
        playerUrl=url;frameRequested=false;
        progress.setIndeterminate(false);
        final WebView w;
        try{w=new WebView(this);}catch(RuntimeException err){
            progress.setVisibility(View.INVISIBLE);status.setText("Нет Android System WebView. Выбери другой источник.");return;
        }
        web=w;stage.addView(w,new FrameLayout.LayoutParams(-1,-1));w.setBackgroundColor(Color.BLACK);
        WebSettings cfg=w.getSettings();cfg.setJavaScriptEnabled(true);cfg.setDomStorageEnabled(true);
        cfg.setAllowFileAccess(false);cfg.setAllowContentAccess(false);cfg.setAllowFileAccessFromFileURLs(false);
        cfg.setAllowUniversalAccessFromFileURLs(false);cfg.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        cfg.setSupportMultipleWindows(true);cfg.setJavaScriptCanOpenWindowsAutomatically(false);
        cfg.setSafeBrowsingEnabled(true);cfg.setGeolocationEnabled(false);
        cfg.setMediaPlaybackRequiresUserGesture(true);cfg.setUseWideViewPort(true);cfg.setLoadWithOverviewMode(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(w,false);
        w.setDownloadListener((u,a,d,m,l)->{});
        w.setWebChromeClient(new WebChromeClient(){
            public boolean onCreateWindow(WebView v,boolean dialog,boolean gesture,Message msg){return false;}
            public void onPermissionRequest(PermissionRequest r){r.deny();}
            public void onProgressChanged(WebView v,int p){if(gen==token){progress.setProgress(p);if(p==100)progress.setVisibility(View.INVISIBLE);}}
            public void onShowCustomView(View view,CustomViewCallback c){
                if(video!=null||gen!=token||lastError==token){c.onCustomViewHidden();return;}
                video=view;closeVideo=c;root.addView(view,new FrameLayout.LayoutParams(-1,-1));bars();
            }
            public void onHideCustomView(){hideVideo();}
        });
        w.setWebViewClient(new WebViewClient(){
            @Override public void onLoadResource(WebView v,String resource){
                if(channel!=null&&gen==token&&playerUrl.equals(resource))frameRequested=true;
            }
            private boolean primary(WebResourceRequest r){
                return r.isForMainFrame()||channel!=null&&playerUrl.equals(r.getUrl().toString());
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){
                Uri u=r.getUrl();
                if(!r.isForMainFrame())return !"https".equalsIgnoreCase(u.getScheme())&&!"about:blank".equals(u.toString());
                if(channel!=null)return true;
                if(!allow(u.toString())&&r.isRedirect()&&!r.hasGesture()){
                    fail(token,"Адрес плеера изменился");return true;
                }
                return !allow(u.toString());
            }
            @Override public void onPageStarted(WebView v,String url,android.graphics.Bitmap icon){
                if(!allow(url)){v.stopLoading();fail(token,"Переход на другой сайт отклонён");}
            }
            @Override public void onPageFinished(WebView v,String url){
                if(token==gen&&lastError!=token&&allow(url))status.setText(help());
            }
            @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){
                if(primary(r))fail(token,"Ошибка соединения");
            }
            @Override public void onReceivedHttpError(WebView v,WebResourceRequest r,WebResourceResponse res){
                // The provider legitimately serves the dynamic shell with status 404.
                if(primary(r)&&(channel!=null||res.getStatusCode()!=404)&&res.getStatusCode()>=400)
                    fail(token,"Сайт временно недоступен");
            }
            @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail d){
                if(token==gen&&v==web){stage.removeView(v);web=null;v.destroy();fail(token,"Плеер был закрыт системой");}
                return true;
            }
        });
        if(firstChannel()){
            // The channel publishes a viewing page, not a reusable stream. No JS bridge.
            w.loadUrl(url);
            ui.postDelayed(()->{
                if(token==gen&&web==w&&video==null&&w.getProgress()<100)fail(token,"Сайт долго не отвечает");
            },35000);
            return;
        }
        if(channel==null)w.loadUrl(url);
        else{
            // The public embeds expect a parent. Use the same app identity as EmbedSession.
            // Only a URL selected from Channels.resolve can reach this branch.
            String html="<!doctype html><meta name='viewport' content='width=device-width,initial-scale=1'>"+
                "<style>html,body,iframe{border:0;margin:0;width:100%;height:100%;background:#000;display:block}</style>"+
                "<iframe src='"+android.text.TextUtils.htmlEncode(url)+"' allow='fullscreen; autoplay' allowfullscreen></iframe>";
            w.loadDataWithBaseURL(origin(),html,"text/html","UTF-8",null);
            ui.postDelayed(()->{
                if(token==gen&&web==w&&video==null&&!frameRequested)fail(token,"Плеер не загрузился");
            },45000);
            return;
        }
        ui.postDelayed(()->{
            if(token!=gen||web!=w||lastError==token||!alive(this)||!hasWindowFocus())return;
            // Presence of a player frame is not proof of playback or language.
            w.evaluateJavascript("Boolean(document.querySelector('iframe, video'))",v->{
                if(gen!=token||web!=w)return;
                checked=token;
                if(!"true".equals(v)&&video==null)fail(token,"Плеер не загрузился");
            });
        },25000);
        ui.postDelayed(()->{
            if(web==w&&token==gen&&checked!=token&&video==null&&hasWindowFocus()&&w.getProgress()<100)
                fail(token,"Сайт долго не отвечает");
        },35000);
    }
    private void fail(int token,String msg){
        if(!alive(this)||token!=gen||token==lastError)return;
        lastError=token;progress.setVisibility(View.INVISIBLE);cinema=false;bars();
        clearPage();
        if(failure!=null)stage.removeView(failure);
        failure=text(this,msg,16,PAPER);
        failure.setGravity(Gravity.CENTER);failure.setPadding(dp(this,26),0,dp(this,26),0);
        stage.addView(failure,new FrameLayout.LayoutParams(-1,-1));
        status.setText(brand);
    }
    private void hideVideo(){
        if(video==null)return;
        root.removeView(video);video=null;
        WebChromeClient.CustomViewCallback c=closeVideo;closeVideo=null;
        if(c!=null)c.onCustomViewHidden();bars();
    }
    private void clearPage(){
        gen++;ui.removeCallbacksAndMessages(null);hideVideo();
        if(request!=null){request.cancel(true);request=null;}
        if(web!=null){WebView old=web;web=null;stage.removeView(old);old.stopLoading();old.setWebChromeClient(null);old.setWebViewClient(new WebViewClient());old.destroy();}
    }
    @Override public void onBackPressed(){if(video!=null)hideVideo();else if(cinema){cinema=false;bars();}else finish();}
    @Override protected void onPause(){if(web!=null)web.onPause();super.onPause();}
    @Override protected void onResume(){super.onResume();if(web!=null&&lastError!=gen)web.onResume();}
    @Override protected void onDestroy(){clearPage();getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);super.onDestroy();}
}
