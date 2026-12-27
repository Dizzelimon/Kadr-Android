package app.kadr;

import org.json.JSONObject;

/** Markers are scoped to one exact stream. Never infer credits from a fixed duration. */
final class Segments {
    static final class Span {
        final int start,end;
        Span(int from,int to){start=from;end=to;}
        boolean valid(int duration){return duration>=360000&&end<=duration+1200;}
    }
    final Span opening,ending;
    private Segments(Span a,Span b){opening=a;ending=b;}
    static Span parse(JSONObject src,String end){
        if(src==null||!(src.opt("start") instanceof Number)||!(src.opt(end) instanceof Number))return null;
        double a=src.optDouble("start",-1),b=src.optDouble(end,-1);
        if(!Double.isFinite(a)||!Double.isFinite(b)||a<0||b>12*3600||b-a<12||b-a>210)return null;
        return new Span((int)Math.round(a*1000),(int)Math.round(b*1000));
    }
    static Segments read(JSONObject src,String end){
        if(src==null)return null;
        Span a=parse(src.optJSONObject("opening"),end),b=parse(src.optJSONObject("ending"),end);
        if(a!=null&&b!=null&&a.end>b.start)return null;
        return a==null&&b==null?null:new Segments(a,b);
    }
    // A user who seeks back into a skipped song can deliberately watch it.
    static final class Cursor {
        private boolean didOpen,didEnd;
        int target(Segments markers,int at,int duration,boolean op,boolean ed){
            if(markers==null||at<0||duration<360000)return -1;
            Span a=markers.opening,b=markers.ending;
            if(op&&!didOpen&&a!=null&&a.valid(duration)&&a.end<duration/2&&at>=a.start&&at<a.end-500){
                didOpen=true;return a.end;
            }
            if(ed&&!didEnd&&b!=null&&b.valid(duration)&&b.start>duration/2&&
                duration-b.start<420000&&at>=b.start&&at<b.end-500){
                didEnd=true;return Math.min(duration-300,b.end);
            }
            return -1;
        }
    }
}
