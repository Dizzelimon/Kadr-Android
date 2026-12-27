package app.kadr;

import android.app.*;
import android.content.*;
import android.os.*;
import android.webkit.WebView;
import static app.kadr.PlayerChecks.*;

/** Verify real episode resolution and the provider frame in the app WebView. Does not claim playback. */
public final class ChannelChecks extends Instrumentation {
    private boolean first;
    public void onCreate(Bundle b){super.onCreate(b);first=b!=null&&"1".equals(b.getString("first"));start();}
    public void onStart(){
        Bundle out=new Bundle();
        int result=Activity.RESULT_OK;
        String[][] cases={
            {"Бригада","https://smotrim.ru/brand/22965",Channels.SM_PLAYER+"2299795"},
            {"Медвежий угол","https://www.ntv.ru/serial/medvejiy_ugol",Channels.NT+"/embed/2174102/"}
        };
        if(first){
            String base=Channels.FIRST+"/movies/uchastok-derevenskiy-detektiv",page=base+"/uchastok-1-seriya";
            try{
                check(page.equals(Channels.resolve(base,1,1,Channels::read)),"episode URL mismatch");
                out.putString("metadata","Uchastok S1E1 resolved");
                checkOne(new String[]{"Участок",base,page});
                out.putString("web","official episode page loaded");
            }catch(Throwable error){result=Activity.RESULT_CANCELED;out.putString("error",error.toString());}
            finish(result,out);
            return;
        }
        for(String[] row:cases){
            try{checkOne(row);out.putString(row[0],"verified episode embed URL");}
            catch(Throwable error){result=Activity.RESULT_CANCELED;out.putString(row[0],error.toString());}
        }
        finish(result,out);
    }
    void checkOne(String[] row)throws Exception{
        Context ctx=getTargetContext();
        Activity a=startActivitySync(new Intent(ctx,Inside.class).putExtra("name",row[0]).putExtra("channel",row[1])
            .putExtra("s",1).putExtra("e",1).putExtra("series",true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try{
            int[] progress={0};
            boolean[] fail={false};
            String[] link={""};boolean[] requested={false};
            for(int i=0;i<170;i++){
                Thread.sleep(640);
                runOnMainSync(()->{
                    WebView web=(WebView)get(a,"web");
                    if(web!=null){
                        progress[0]=web.getProgress();
                        link[0]=(String)get(a,"playerUrl");
                        requested[0]=first?row[2].equals(web.getUrl()):
                            (Boolean)get(a,"frameRequested")&&("https://"+ctx.getPackageName()+"/").equals(web.getUrl());
                    }
                    fail[0]=get(a,"failure")!=null;
                });
                if(fail[0]||requested[0]&&progress[0]>=100)break;
            }
            check(!fail[0]&&requested[0]&&row[2].equals(link[0])&&progress[0]>=100,"embed unavailable, progress "+progress[0]+", requested "+requested[0]);
        }finally{runOnMainSync(a::finish);waitForIdleSync();}
    }
}
