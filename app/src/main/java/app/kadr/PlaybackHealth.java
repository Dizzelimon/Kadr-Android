package app.kadr;

import android.content.SharedPreferences;
import java.util.*;

/** Small per-profile history of known services. No URLs, queries or credentials persisted. */
final class PlaybackHealth {
    /** Extra decode time only for a transfer which delivered data since the last deadline. */
    static final class BufferWindow {
        private final java.util.concurrent.atomic.AtomicLong received=new java.util.concurrent.atomic.AtomicLong();
        private long until,observed;
        void begin(long now,boolean retry){
            observed=received.get();until=now+(retry?37000:65000);
        }
        void bytes(int n){if(n>0)received.addAndGet(n);}
        long extend(long now){
            long total=received.get();
            if(now>=until||total-observed<65536)return 0;
            observed=total;
            return Math.min(15000,until-now);
        }
    }
    static final String PREFIX="health87.";
    static final long MINUTE=60000L,DAY=1440*MINUTE;
    private static String key(PlayPlan.Pick pick){return ServiceRegistry.healthKey(pick);}
    static String status(SharedPreferences prefs,ServiceRegistry service,long now){
        if(!prefs.getBoolean("health87",true)||!service.enabled(prefs))return "";
        String prefix=PREFIX+service.key+".";
        long left=prefs.getLong(prefix+"until",0)-now;
        if(left>0&&left<=30*MINUTE)return "Сбой связи · ниже в очереди ещё "+((left+MINUTE-1)/MINUTE)+" мин";
        long last=prefs.getLong(prefix+"ok",0);
        return last>0&&now>=last&&now-last<DAY?"Воспроизведение за последние сутки":"";
    }
    static void clear(SharedPreferences prefs){
        SharedPreferences.Editor change=prefs.edit();
        for(String k:prefs.getAll().keySet())if(k.startsWith(PREFIX))change.remove(k);
        change.apply();
    }
    static int rank(SharedPreferences prefs,PlayPlan.Pick pick,long now){
        String key=key(pick);
        if(key.isEmpty()||!prefs.getBoolean("health87",true))return 0;
        long remaining=prefs.getLong(PREFIX+key+".until",0)-now;
        if(remaining>0&&remaining<=30*MINUTE)return -1;
        long ok=prefs.getLong(PREFIX+key+".ok",0);
        return ok>0&&now>=ok&&now-ok<DAY?1:0;
    }
    static void record(SharedPreferences prefs,PlayPlan.Pick pick,boolean ok,long now){
        String key=key(pick);
        if(key.isEmpty()||!prefs.getBoolean("health87",true))return;
        String p=PREFIX+key+".";
        SharedPreferences.Editor edit=prefs.edit();
        if(ok)edit.remove(p+"until").remove(p+"count").remove(p+"last").putLong(p+"ok",now);
        else{
            long age=now-prefs.getLong(p+"last",0);
            int n=age>=0&&age<DAY?Math.min(3,1+prefs.getInt(p+"count",0)):1;
            edit.putInt(p+"count",n).putLong(p+"last",now).putLong(p+"until",now+(n==1?2:n==2?10:30)*MINUTE);
        }
        edit.apply();
    }
}
