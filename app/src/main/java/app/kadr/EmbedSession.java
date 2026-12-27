package app.kadr;

import android.content.Context;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.*;
import java.util.function.Function;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** One official platform embed. No JavascriptInterface, playback URL extraction or external navigation. */
final class EmbedSession {
    interface Events {
        void report(JSONObject status);
        void loadingScripts();
        void failed();
    }
    static Function<Context,WebView> views=WebView::new;
    final WebView view;
    final Streams.Choice source;
    final Events events;
    final Handler ui=new Handler(Looper.getMainLooper());
    boolean closed,playing,ad,ready;
    int time;
    private static String html;
    EmbedSession(Context context,Streams.Choice source,Events events) {
        this.source=source;
        this.events=events;
        view=views.apply(context);
    }
    static String page(Context ctx,Streams.Choice c,int start,int quality)throws Exception{
        if(!Program.embeddable(c)&&!("kodik".equals(c.kind)&&Anime.kodik(c.url)))throw new IllegalArgumentException();
        JSONObject spec=new JSONObject().put("kind",c.kind).put("start",start);
        if(c.kind.equals("rt")){
            String id=Uri.parse(Feed.canonical(c)).getLastPathSegment();
            if(id==null||!id.matches("[0-9a-f]{32}"))throw new IllegalArgumentException();
            String url="https://rutube.ru/play/embed/"+id+"?autoplay=true&autostartmute=false&skinColor=9ee9d5&getPlayOptions=title,duration,is_deleted,is_paid,is_hidden,author,description";
            if(start>0)url+="&t="+start;
            if(quality>0&&quality<=2160)url+="&q="+quality;
            spec.put("url",url);
        }else if(c.kind.equals("kodik")&&Anime.kodik(c.url)){
            spec.put("url",c.url+"?autoplay=true&hide_selectors=true");
        }else if(c.kind.equals("vk")){
            if(!c.url.matches("https://vk[.]com/video_ext[.]php[?]oid=-?[0-9]+&id=[0-9]+&hd=2&autoplay=1"))throw new IllegalArgumentException();
            spec.put("url",c.url+"&js_api=1");
        }else if(c.kind.equals("yt")&&c.url.matches("[a-zA-Z0-9_-]{11}"))spec.put("id",c.url);
        else throw new IllegalArgumentException();
        if(html==null)try(InputStream in=ctx.getAssets().open("embed721.html")){
            html=new String(Library.readLimited(in,65536),StandardCharsets.UTF_8);
        }
        return html.replace("__CONFIG__",spec.toString());
    }
    void open(int start,int quality)throws Exception {
        view.setBackgroundColor(Color.BLACK);
        WebSettings settings=view.getSettings();
        settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);
        settings.setAllowFileAccessFromFileURLs(false);settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setJavaScriptEnabled(true);settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        view.setWebViewClient(new WebViewClient(){
            private boolean started;
            @Override public void onLoadResource(WebView w,String url){
                if(closed||started||url==null)return;
                // The provider page can take most of the initial timeout on a cold WebView.
                if(url.startsWith("https://static.rutube.ru/")||url.startsWith("https://kodikplayer.com/")||url.startsWith("https://s.ytimg.com/")||
                   url.startsWith("https://vk.com/js/api/videoplayer.js")){
                    started=true;
                    events.loadingScripts();
                }
            }
            @Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){
                return r.isForMainFrame()||!"https".equals(r.getUrl().getScheme());
            }
            @Override public void onReceivedError(WebView w,WebResourceRequest r,WebResourceError e){
                if(r.isForMainFrame()||isEmbed(r))lost();
            }
            @Override public void onReceivedHttpError(WebView w,WebResourceRequest r,WebResourceResponse res){
                if(isEmbed(r)&&res.getStatusCode()>=400)lost();
            }
            @Override public boolean onRenderProcessGone(WebView w,RenderProcessGoneDetail detail){lost();return true;}
        });
        Context ctx=view.getContext();
        view.loadDataWithBaseURL("https://"+ctx.getPackageName()+"/",page(ctx,source,start,quality),"text/html","UTF-8",null);
        ui.postDelayed(this::poll,350);
    }
    private boolean isEmbed(WebResourceRequest request){
        Uri u=request.getUrl();String path=u.getPath();
        return path!=null&&("kodikplayer.com".equals(u.getHost())&&(path.startsWith("/seria/")||path.startsWith("/video/"))||
            "rutube.ru".equals(u.getHost())&&path.startsWith("/play/embed/")||
            "vk.com".equals(u.getHost())&&path.equals("/video_ext.php")||
            "www.youtube.com".equals(u.getHost())&&path.startsWith("/embed/"));
    }
    private void lost(){ui.post(()->{if(!closed)events.failed();});}
    private void poll(){
        if(closed)return;
        try{
            view.evaluateJavascript("window.kadrReport ? window.kadrReport() : null",result->{
                if(closed)return;
                if(result!=null&&result.startsWith("{")){
                    JSONObject item;
                    try{item=new JSONObject(result);}catch(Exception invalid){lost();return;}
                    events.report(item);
                }
                if(!closed)ui.postDelayed(this::poll,playing?480:330);
            });
        }catch(RuntimeException unavailable){lost();}
    }
    void command(String cmd,int value){
        if(!closed)try{view.evaluateJavascript("window.kadrCommand && window.kadrCommand("+JSONObject.quote(cmd)+","+value+")",null);}
        catch(RuntimeException e){lost();}
    }
    void close(){
        if(closed)return;
        closed=true;ui.removeCallbacksAndMessages(null);
        ViewParent parent=view.getParent();
        if(parent instanceof ViewGroup)((ViewGroup)parent).removeView(view);
        try{view.stopLoading();view.onPause();view.destroy();}catch(RuntimeException ignored){}
    }
}
