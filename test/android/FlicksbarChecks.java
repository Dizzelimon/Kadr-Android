package app.kadr;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;
import java.util.*;
import static app.kadr.PlayerChecks.*;

/** Test on a disposable emulator. Checks the real source picker, intent and fallback, not playback. */
public final class FlicksbarChecks extends Instrumentation {
    public void onCreate(Bundle b){super.onCreate(b);start();}
    boolean tap(String label)throws Exception{
        UiAutomation ua=getUiAutomation();
        android.accessibilityservice.AccessibilityServiceInfo info=ua.getServiceInfo();
        info.flags|=android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        ua.setServiceInfo(info);
        for(int i=0;i<50;i++){
            Thread.sleep(370);
            List<AccessibilityNodeInfo> roots=new ArrayList<>();
            roots.add(ua.getRootInActiveWindow());
            for(android.view.accessibility.AccessibilityWindowInfo window:ua.getWindows())roots.add(window.getRoot());
            for(AccessibilityNodeInfo root:roots){
                if(root==null)continue;
                ArrayDeque<AccessibilityNodeInfo> tree=new ArrayDeque<>();
                tree.add(root);
                while(!tree.isEmpty()){
                    AccessibilityNodeInfo node=tree.remove();
                    for(int j=0;j<node.getChildCount();j++){
                        AccessibilityNodeInfo child=node.getChild(j);
                        if(child!=null)tree.add(child);
                    }
                    if(node.getText()==null||!label.equalsIgnoreCase(node.getText().toString().trim())||
                        !getTargetContext().getPackageName().contentEquals(root.getPackageName()))continue;
                    android.graphics.Rect r=new android.graphics.Rect();
                    node.getBoundsInScreen(r);
                    if(!node.isVisibleToUser()||r.isEmpty())continue;
                    // CheckedTextView rows are handled by the enclosing ListView.
                    long t=SystemClock.uptimeMillis();
                    for(int action:new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}){
                        MotionEvent e=MotionEvent.obtain(t,SystemClock.uptimeMillis(),action,r.centerX(),r.centerY(),0);
                        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
                        try{sendPointerSync(e);}finally{e.recycle();}
                        Thread.sleep(110);
                    }
                    return true;
                }
            }
        }
        return false;
    }
    public void onStart(){
        Context ctx=getTargetContext();SharedPreferences profile=Profiles.state(ctx);
        String old=Profiles.suffix(ctx);int result=Activity.RESULT_OK; Bundle out=new Bundle();
        try{
            profile.edit().putString("profile","-flicks722").commit();
            Profiles.prefs(ctx,"kadr-library").edit().clear().putBoolean("network",false).putBoolean("auto-next",false).commit();
            check(Ids.get(ctx,"kp-84830")[0].equals("84830"),"film ID");
            check(Ids.get(ctx,"tv-169")[0].equals("404900"),"series ID");
            check(!ctx.getPackageManager().getActivityInfo(new ComponentName(ctx,Inside.class),0).exported,"exported");
            out.putString("ids","film 84830, series 404900, private activity");
            // This intentionally unlisted episode has no built-in sources.
            PlayerActivity a=(PlayerActivity)startActivitySync(new Intent(ctx,PlayerActivity.class)
                    .putExtra("film","tv-169").putExtra("pair",10099).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            boolean[] offered={false};
            for(int i=0;i<50&&!offered[0];i++){
                Thread.sleep(400);runOnMainSync(()->offered[0]=((View)get(a,"flicks")).isShown()&&((View)get(a,"retry")).isShown());
            }
            check(offered[0],"missing fallback");
            out.putString("fallback","Flicksbar and retry visible after exhausted choices");
            ActivityMonitor m=addMonitor(Inside.class.getName(),null,false);
            runOnMainSync(()->((View)get(a,"source")).performClick());
            check(tap(Inside.LABEL),"picker entry");
            check(tap("Открыть"),"consent");
            Inside child=(Inside)waitForMonitorWithTimeout(m,40000);
            removeMonitor(m);check(child!=null,"missing internal screen");
            Intent intent=child.getIntent();
            check("404900".equals(intent.getStringExtra("kp"))&&intent.getBooleanExtra("series",false)
                    &&intent.getIntExtra("s",0)==1&&intent.getIntExtra("e",0)==99,"target");
            out.putString("picker","player > Flicksbar > confirm > Inside with expected series and episode hint");
            runOnMainSync(child::finish);
            Thread.sleep(1700);
            runOnMainSync(a::finish);
        }catch(Throwable t){result=Activity.RESULT_CANCELED;out.putString("failure",t.toString());}
        finally{profile.edit().putString("profile",old).commit();finish(result,out);}
    }
}
