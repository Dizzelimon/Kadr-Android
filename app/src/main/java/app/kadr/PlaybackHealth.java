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
        long extend(long now){return extend(now,false);}
        long extend(long now,boolean parsing){
            long total=received.get();
            if(now>=until||total-observed<65536)return 0;
            long chunk=total-observed;
            observed=total;
            // A large MP4 index can occupy the extractor without further HTTP reads.
            return Math.min(parsing&&chunk>=262144?47000:15000,until-now);
        }
    }
    static long[] range(String header,long position,long count){
        if(header==null||header.length()>90||position<0||count<=0)return null;
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?i)bytes ([0-9]+)-([0-9]+)/([0-9]+)").matcher(header.trim());
        if(!m.matches())return null;
        try{
            long first=Long.parseLong(m.group(1)),last=Long.parseLong(m.group(2)),total=Long.parseLong(m.group(3));
            if(first!=position||last<first||last>=total||last-first>=count)return null;
            return new long[]{last+1,total};
        }catch(NumberFormatException e){return null;}
    }
    static boolean online(String url){return url!=null&&url.startsWith("https://");}
    static long deadline(long original,boolean backup){return backup?Math.min(8000,original):original;}
    // A single transient server failure need not discard an otherwise playable link.
    static boolean retryServer(int code,int errors,java.util.Map<String,java.util.List<String>> headers){
        if(errors!=1||(code!=502&&code!=503&&code!=504))return false;
        if(headers!=null)for(String header:headers.keySet())if("Retry-After".equalsIgnoreCase(header))return false;
        return true;
    }
    static final long DUB_WAIT=1400, SEARCH_HEAD_START=1100;
    // An advancing clock alone is insufficient if the decoder has stopped rendering.
    static final class Progress {
        private long since=-1;
        private int lastPosition=-1,lastFrames=-1;
        void reset(){since=-1;lastFrames=-1;lastPosition=-1;}
        boolean stalled(long now,int position,int frames,boolean expected,boolean backup){
            if(!expected){reset();return false;}
            if(since<0||position<lastPosition||frames<lastFrames||
                    (position>lastPosition&&(frames<0||frames>lastFrames))){
                since=now;lastPosition=position;lastFrames=frames;
            }
            return now-since>=(backup?9000:20000);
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
