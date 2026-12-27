package app.kadr;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import android.text.*;
import android.net.Uri;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import app.kadr.Library.Film;

final class V7 {
    static final int PAPER=0xfff3f5ff, MUTED=0xffb3becf, ACCENT=0xffc7d8ff, INK=0xff101521, PANEL=0xff1b2332;
    static final ExecutorService io=Executors.newFixedThreadPool(3);
    static SharedPreferences settings(Context a){return Profiles.prefs(a,"kadr-library");}
    static boolean alive(Activity a){return !a.isFinishing()&&!a.isDestroyed();}
    static void toast(Context a,String msg){Toast.makeText(a,msg,Toast.LENGTH_LONG).show();}
    static int dp(Context a,int n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
    static LinearLayout col(Context a){ LinearLayout l=new LinearLayout(a); l.setOrientation(LinearLayout.VERTICAL);return l; }
    static LinearLayout.LayoutParams lp(int w,int h,int top,Context a){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(w,h);
        p.topMargin=dp(a,top);return p;
    }
    static TextView text(Context a,String title,float size,int color){
        TextView t=new TextView(a);t.setText(title);t.setTextSize(size);t.setTextColor(color);t.setGravity(Gravity.CENTER_VERTICAL);return t;
    }
    static TextView btn(Context a,String title,boolean strong,View.OnClickListener action){
        TextView t=text(a,title,strong?16:14,strong?INK:ACCENT);
        t.setGravity(Gravity.CENTER);t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        t.setPadding(dp(a,12),dp(a,9),dp(a,12),dp(a,9));t.setMinHeight(dp(a,46));
        GradientDrawable bg=new GradientDrawable();bg.setColor(strong?ACCENT:PANEL);bg.setCornerRadius(dp(a,15));
        t.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x409aade0),bg,null));
        t.setOnClickListener(action);return t;
    }
    static void shared(Activity a,Library library,String link){
        boolean series=!Rules.id(link,true).isEmpty();
        String kp=Rules.id(link,series);
        if(kp.isEmpty())return;
        io.execute(()->{
            String key=series?Ids.lookup(a,"series-"+kp):"kp-"+kp;
            for(java.util.Map.Entry<String,?> e:settings(a).getAll().entrySet())
                if(e.getKey().startsWith("kp:")&&kp.equals(e.getValue())){
                    Film own=library.find(e.getKey().substring(3));
                    if(own!=null&&(own.series&&!own.splitMovie)==series){key=own.id;break;}
                }
            final String id=key;
            a.runOnUiThread(()->{
                if(!alive(a))return;
                Film f=id==null?null:library.find(id);
                if(f==null||Rules.flicksLink(link)){
                    if(f!=null&&series)WatchUi.sheet(a,f,PlayPlan.initial(a,library,f),code->Inside.confirm(a,f.title,kp,true,code));
                    else Inside.confirm(a,f!=null?f.title:series?"Сериал":"Фильм",kp,series,0);
                    return;
                }
                if(f.series)WatchUi.sheet(a,f,PlayPlan.initial(a,library,f),code->WatchUi.launch(a,f,code,null));
                else WatchUi.launch(a,f,0,null);
            });
        });
    }
    static void bindAndPlay(Activity a,Film f,java.util.function.Consumer<String> after){
        EditText field=new EditText(a);field.setSingleLine(true);field.setHint("ID или ссылка на карточку");
        String[] ids=Ids.get(a,f.id);
        field.setText(ids[0]);field.selectAll();
        LinearLayout box=col(a);box.setPadding(dp(a,22),dp(a,8),dp(a,22),0);
        TextView hint=text(a,f.title+(f.year>0?" · "+f.year:"")+"\n"+(f.series&&!f.splitMovie?"Номер сериала с Кинопоиска":"Номер фильма с Кинопоиска"),14,MUTED);
        box.addView(hint);box.addView(field);
        if(f.id.matches("tv-[0-9]+")||!ids[1].isEmpty()){
            TextView find=btn(a,"Найти по TVmaze и IMDb",false,v->{
                v.setEnabled(false);hint.setText("Проверяю совпадение в Wikidata…");
                io.execute(()->{
                    try{
                        String[] auto=Ids.discover(f.id,ids[1]);
                        a.runOnUiThread(()->{
                            if(!alive(a))return;v.setEnabled(true);
                            if(!auto[1].isEmpty())settings(a).edit().putString("tt:"+f.id,auto[1]).apply();
                            if(auto[0].isEmpty())hint.setText("Нет однозначного совпадения. Введи ID вручную.");
                            else {field.setText(auto[0]);hint.setText("Найдено по ID. Проверь номер перед сохранением.");}
                        });
                    }catch(Exception ex){a.runOnUiThread(()->{v.setEnabled(true);hint.setText("Справочник не ответил. Можно ввести ID вручную.");});}
                });
            }); box.addView(find,lp(-1,-2,10,a));
        }
        AlertDialog d=new AlertDialog.Builder(a).setTitle("Привязка Кинопоиска").setView(box)
            .setPositiveButton(after!=null?"Далее":"Сохранить",null).setNegativeButton("Отмена",null)
            .setNeutralButton("Сбросить",(x,y)->{settings(a).edit().remove("kp:"+f.id).apply();}).create();
        d.show();
        d.getButton(-1).setOnClickListener(v->{
            String id=Rules.id(field.getText().toString(),f.series&&!f.splitMovie);
            if(id.isEmpty()){field.setError(f.series&&!f.splitMovie?"Нужна ссылка на сериал или его номер":"Нужна ссылка на фильм или его номер");return;}
            settings(a).edit().putString("kp:"+f.id,id).apply();d.dismiss();
            if(after!=null)after.accept(id);else toast(a,"ID сохранён");
        });
    }
    static void voice(Activity a){
        EditText edit=new EditText(a);edit.setSingleLine(true);edit.setHint("Например, LostFilm");edit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(60)});
        edit.setText(settings(a).getString("studio",""));
        new AlertDialog.Builder(a).setTitle("Любимая озвучка").setMessage("Среди источников «Кадра» выше будут варианты с этой студией в названии.")
            .setView(edit).setPositiveButton("Сохранить",(d,k)->settings(a).edit().putString("studio",edit.getText().toString().trim()).apply())
            .setNeutralButton("Любая",(d,k)->settings(a).edit().remove("studio").apply()).setNegativeButton("Отмена",null).show();
    }
}
