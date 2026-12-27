package app.kadr;
import android.content.*;
import android.view.*;
import android.graphics.*;
import android.widget.*;
import android.graphics.drawable.*;
import java.util.*;
import static app.kadr.Ui.*;

final class Deck {
    private Deck(){}
    static TextView icon(Context ctx,String kind,String label,View.OnClickListener tap){
        TextView t=new Glyph(ctx,kind);
        t.setGravity(Gravity.CENTER);t.setContentDescription(label);t.setOnClickListener(tap);t.setFocusable(true);
        boolean main=kind.equals("play");
        interactive(t,main?WatchUi.MINT:0x99232a34,44);
        return t;
    }
    static final class Glyph extends TextView {
        final String icon;
        final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        Glyph(Context c,String name){super(c);icon=name;}
        void line(Canvas c,float x,float y,float u,float v){c.drawLine(x,y,u,v,pen);}
        @Override public void onDraw(Canvas c){
            float size=Math.min(getWidth(),getHeight())*.56f;
            c.save();c.translate((getWidth()-size)/2,(getHeight()-size)/2);c.scale(size/24,size/24);
            pen.setColor(PAPER);pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(1.7f);
            pen.setStrokeCap(Paint.Cap.ROUND);pen.setStrokeJoin(Paint.Join.ROUND);
            Path p=new Path();
            switch(icon){
                case "play":
                    pen.setColor(WatchUi.DARK);pen.setStyle(Paint.Style.FILL);
                    if(getText().toString().equals("Ⅱ")){
                        c.drawRoundRect(6,4,10,20,1,1,pen);c.drawRoundRect(14,4,18,20,1,1,pen);
                    }else{p.moveTo(7,3.5f);p.lineTo(20,12);p.lineTo(7,20.5f);p.close();c.drawPath(p,pen);}
                    break;
                case "back":line(c,14,5,7,12);line(c,7,12,14,19);break;
                case "expand":
                    for(int i=0;i<4;i++){line(c,4,9,4,4);line(c,4,4,9,4);c.rotate(90,12,12);}break;
                case "subs":
                    c.drawRoundRect(2,5,22,19,3,3,pen);line(c,6,11,9,11);line(c,12,11,18,11);
                    line(c,6,15,13,15);line(c,16,15,18,15);break;
                case "voice":
                    p.moveTo(3,9);p.lineTo(7,9);p.lineTo(12,5);p.lineTo(12,19);p.lineTo(7,15);p.lineTo(3,15);p.close();c.drawPath(p,pen);
                    c.drawArc(8,7,17,17,-43,86,false,pen);c.drawArc(5,3,21,21,-40,80,false,pen);
                    if(getText().toString().contains("RU")){pen.setStyle(Paint.Style.FILL);pen.setColor(WatchUi.MINT);c.drawCircle(19.7f,19.7f,2,pen);}
                    break;
                case "more":pen.setStyle(Paint.Style.FILL);for(int i=5;i<21;i+=7)c.drawCircle(i,12,1.65f,pen);break;
                case "list":for(int i=6;i<20;i+=6){line(c,9,i,21,i);line(c,3,i,4,i);}break;
                case "rewind":case "advance":
                    c.save();if(icon.equals("advance"))c.scale(-1,1,12,12);
                    c.drawArc(2.3f,3,21.7f,22,-119,292,false,pen);line(c,6,1,6,5);line(c,6,5,10,5);c.restore();
                    pen.setStyle(Paint.Style.FILL);pen.setTextAlign(Paint.Align.CENTER);pen.setTextSize(9);
                    pen.setTypeface(Typeface.DEFAULT_BOLD);c.drawText(getText().toString(),12,16,pen);break;
            }
            c.restore();
        }
    }
}
