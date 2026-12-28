package app.kadr;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import static app.kadr.Ui.*;
import java.util.*;
import java.util.function.IntConsumer;
import org.json.*;

/** Compact card controls and the season sheet shared by the card and the player. */
final class WatchUi {
    static final int MINT=0xff9ee9d5,DARK=0xff101c20,CELL=0xff232831;
    static TextView pill(Context a,String s,boolean active,View.OnClickListener fn){
        TextView t=text(a,s,15,active?DARK:PAPER,"sans-serif-medium");
        t.setPadding(dp(a,8),0,dp(a,8),0);t.setGravity(Gravity.CENTER);
        t.setSingleLine();t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setMinHeight(dp(a,46));Ui.interactive(t,active?MINT:CELL,16);
        t.setFocusable(true);t.setOnClickListener(fn);return t;
    }
    static LinearLayout.LayoutParams lp(Context c,int w,int h,int gap){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(w,dp(c,h));p.topMargin=dp(c,gap);return p;
    }
    static void launch(Activity a,Library.Film film,int code,String request){
        if(request==null&&!film.personal&&V7.settings(a).getBoolean("flicksFirst80",false)){
            Inside.offer(a,film,code);return;
        }
        if(a instanceof MainActivity)((MainActivity)a).refreshAfterVideo();
        Intent i=new Intent(a,PlayerActivity.class).putExtra("film",film.id).putExtra("pair",code);
        if(request!=null)i.putExtra("selected",request);
        a.startActivity(i);
    }
    static String label(Context a,Library l,Library.Film f,int code){
        return PlayPlan.saved(a,l,f,code)>0?"Продолжить":"Смотреть";
    }
    static void card(Activity a,Library lib,Library.Film f,LinearLayout body,Runnable download){
        int code=PlayPlan.initial(a,lib,f);
        LinearLayout line=row(a);body.addView(line,lp(a,-1,56,16));
        String action=label(a,lib,f,code);
        TextView play=pill(a,"▶    "+action,true,v->launch(a,f,code,null));
        play.setContentDescription(action);play.setTextSize(18);play.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        line.addView(play,new LinearLayout.LayoutParams(0,-1,1));
        TextView opt=pill(a,"•••",false,v->{
            ArrayList<String> labels=new ArrayList<>(Arrays.asList("Любимая озвучка","Добавить источник","Обновить список источников"));
            if(download!=null)labels.add("Скачать");
            int station=Channels.label(f).isEmpty()?-1:labels.size();
            if(station>=0)labels.add(Channels.label(f)+" · серия "+(code%10000));
            labels.add(Inside.LABEL);labels.add("ID Кинопоиска");labels.add("Плеер Кадра");
            new AlertDialog.Builder(a).setTitle("Настройки  ·  "+f.id).setItems(labels.toArray(new String[0]),(d,n)->{
                if(n==0)V7.voice(a);
                else if(n==1)Sources.edit(a,f,code/10000,code%10000);
                else if(n==2)Sources.manage(a,null);
                else if(n==3&&download!=null)download.run();
                else if(n==station)Inside.channel(a,f,code);
                else if(n==labels.size()-1)launch(a,f,code,"");
                else if(n==labels.size()-3)Inside.offer(a,f,code);
                else V7.bindAndPlay(a,f,null);
            }).show();
        });
        opt.setContentDescription("Ещё");opt.setTextSize(18);LinearLayout.LayoutParams more=lp(a,dp(a,54),56,0);
        more.leftMargin=dp(a,9);line.addView(opt,more);
        if(f.series){
            TextView pick=pill(a,f.splitMovie?"Часть "+code%10000+"      ⌄":"Сезон "+code/10000+"     ·     Серия "+code%10000+"      ⌄",false,v->sheet(a,f,code,p->{
                lib.prefs.edit().putInt("at72:"+f.id,p).apply();launch(a,f,p,null);
            }));
            body.addView(pick,lp(a,-1,49,9));
        }
        // Card inspection never submits the user's title or contacts a provider.
        TextView status=text(a,"",13,0xffb0bacc,"sans-serif");
        status.setGravity(Gravity.CENTER);status.setVisibility(View.GONE);
        body.addView(status,lp(a,-1,-2,7));
        play.post(()->{
            if(!play.isAttachedToWindow()||a.isFinishing()||a.isDestroyed())return;
            PlayPlan candidates=new PlayPlan(lib,f,code,null);
            String state=candidates.availability(System.currentTimeMillis());
            status.setText(state);
            if(state.equals("Недавно воспроизводилось")||state.equals("На устройстве"))status.setTextColor(MINT);
            status.setVisibility(View.VISIBLE);
        });
    }
    static void sheet(Activity a,Library.Film f,int code,IntConsumer pick){
        if(f.splitMovie){
            String[] parts=new String[f.parts.size()];
            for(int i=0;i<parts.length;i++)parts[i]="Часть "+(i+1);
            new AlertDialog.Builder(a).setTitle(f.title).setSingleChoiceItems(parts,code%10000-1,
                (dialog,i)->{dialog.dismiss();pick.accept(PlayPlan.pair(1,i+1));}).show();
            return;
        }
        TreeMap<Integer,TreeSet<Integer>> guide=PlayPlan.guide(a,f);
        Guide.put(guide,code/10000,code%10000);
        final int[] current={code/10000};
        Dialog dlg=new Dialog(a,android.R.style.Theme_Material_NoActionBar);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box=column(a);box.setBackground(bg(0xff12151c,24,a));
        int pad=dp(a,18);box.setPadding(pad,dp(a,12),pad,pad);
        View handle=new View(a);handle.setBackground(bg(0xff525a66,2,a));
        LinearLayout.LayoutParams hp=lp(a,dp(a,40),4,0);hp.gravity=Gravity.CENTER;box.addView(handle,hp);
        LinearLayout title=row(a);box.addView(title,lp(a,-1,51,6));
        TextView name=text(a,f.title,19,PAPER,"sans-serif-medium");name.setSingleLine();name.setEllipsize(android.text.TextUtils.TruncateAt.END);name.setGravity(Gravity.CENTER_VERTICAL);
        title.addView(name,new LinearLayout.LayoutParams(0,-1,1));
        TextView close=pill(a,"×",false,v->dlg.dismiss());close.setTextSize(22);close.setContentDescription("Закрыть");title.addView(close,lp(a,dp(a,46),46,0));
        HorizontalScrollView strip=new HorizontalScrollView(a);strip.setHorizontalScrollBarEnabled(false);
        LinearLayout seasons=row(a);strip.addView(seasons);box.addView(strip,lp(a,-1,48,12));
        ScrollView scroll=new ScrollView(a);LinearLayout rows=column(a);scroll.addView(rows);
        int max=Math.max(62,Math.min(310,a.getResources().getConfiguration().screenHeightDp-251));
        box.addView(scroll,lp(a,-1,max,13));
        boolean fetchChannel=!Channels.label(f).isEmpty()&&V7.settings(a).getBoolean("network",true);
        Set<Integer> requested=new HashSet<>();
        final Runnable[] draw=new Runnable[1];
        draw[0]=()->{
            if(!V7.alive(a))return;
            rows.removeAllViews();seasons.removeAllViews();
            int target=current[0];
            if(fetchChannel&&requested.add(target)){
                V7.io.execute(()->{
                    try{
                        Channels.Listing found=Channels.list(f.source,target,Channels::read);
                        a.runOnUiThread(()->{
                            if(!dlg.isShowing()||!V7.alive(a))return;
                            for(int s:found.seasons)guide.computeIfAbsent(s,key->new TreeSet<>());
                            for(int ep:found.episodes.keySet())Guide.put(guide,target,ep);
                            draw[0].run();
                        });
                    }catch(Exception unavailable){}
                });
            }
            for(int s:guide.keySet()){
                TextView t=pill(a,"Сезон "+s,s==current[0],v->{current[0]=s;draw[0].run();});
                LinearLayout.LayoutParams p=lp(a,dp(a,102),46,0);p.rightMargin=dp(a,7);seasons.addView(t,p);
                if(s==current[0])strip.post(()->strip.scrollTo(Math.max(0,t.getLeft()-dp(a,25)),0));
            }
            int width=a.getResources().getConfiguration().screenWidthDp;
            int cols=Math.min(8,Math.max(3,(width-36)/60)),i=0,selected=0;
            LinearLayout line=null;
            for(int e:guide.get(current[0])){
                if(i%cols==0){line=row(a);rows.addView(line,lp(a,-1,54,0));}
                int value=PlayPlan.pair(current[0],e);boolean on=code==value;
                if(on)selected=i/cols;
                TextView cell=pill(a,""+e,on,v->{dlg.dismiss();pick.accept(value);});
                cell.setContentDescription("Сезон "+current[0]+", серия "+e);
                LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(a,48),1);p.setMargins(dp(a,3),0,dp(a,3),0);line.addView(cell,p);
                i++;
            }
            if(line==null){
                TextView hint=text(a,"Можно ввести номер серии",14,MUTED,"sans-serif");
                hint.setGravity(Gravity.CENTER);rows.addView(hint,lp(a,-1,50,0));
            }
            if(line!=null)while(i++%cols!=0)line.addView(new Space(a),new LinearLayout.LayoutParams(0,1,1));
            scroll.getLayoutParams().height=dp(a,Math.min(max,Math.max(54,rows.getChildCount()*54)));
            int selectedRow=selected;
            scroll.post(()->scroll.scrollTo(0,dp(a,Math.max(0,selectedRow-1)*54)));
        };
        draw[0].run();
        TextView manual=pill(a,"Ввести номер",false,v->{
            LinearLayout fields=column(a);fields.setPadding(pad,pad,pad,0);
            EditText s=new EditText(a),e=new EditText(a);
            s.setInputType(2);e.setInputType(2);s.setHint("Сезон");s.setText(""+current[0]);e.setHint("Серия");fields.addView(s);fields.addView(e);
            AlertDialog d=new AlertDialog.Builder(a).setView(fields).setTitle("Сезон и серия").setPositiveButton("Смотреть",null).setNegativeButton("Назад",null).create();
            d.show();d.getButton(-1).setOnClickListener(b->{
                try{
                    int x=Integer.parseInt(s.getText().toString()),y=Integer.parseInt(e.getText().toString());
                    if(x<1||x>999||y<1||y>9999)throw new NumberFormatException();
                    d.dismiss();dlg.dismiss();pick.accept(PlayPlan.pair(x,y));
                }catch(Exception invalid){e.setError("Проверь номер");}
            });
        });manual.setTextColor(MINT);box.addView(manual,lp(a,-1,48,8));
        dlg.setContentView(box);Window w=dlg.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));w.setGravity(Gravity.BOTTOM);
        w.setLayout(-1,-2);w.setDimAmount(.65f);dlg.setCanceledOnTouchOutside(true);
        box.setOnApplyWindowInsetsListener((v,in)->{if(android.os.Build.VERSION.SDK_INT>=30)v.setPadding(pad+in.getSystemWindowInsetLeft(),dp(a,12),pad+in.getSystemWindowInsetRight(),pad+in.getSystemWindowInsetBottom());return in;});
        dlg.show();
        SharedPreferences p=V7.settings(a);String k="guide7:"+f.id;
        if(f.id.matches("tv-[1-9][0-9]*")&&p.getBoolean("network",true)&&System.currentTimeMillis()-p.getLong(k+":time",0)>86400000L){
            V7.io.execute(()->{
                try{
                    JSONArray all=new JSONArray(Finder.fetch("https://api.tvmaze.com/shows/"+f.id.substring(3)+"/episodes",5500000)),now=new JSONArray();
                    String today=java.time.LocalDate.now().toString();
                    for(int i=0;i<all.length();i++){
                        JSONObject ep=all.getJSONObject(i);String date=ep.optString("airdate");
                        if(ep.optInt("number")>0&&ep.optInt("season")>0&&!date.isEmpty()&&date.compareTo(today)<=0)now.put(new JSONArray().put(ep.getInt("season")).put(ep.getInt("number")));
                    }
                    if(now.length()>0){
                        p.edit().putString(k,now.toString()).putLong(k+":time",System.currentTimeMillis()).apply();
                        a.runOnUiThread(()->{if(dlg.isShowing()){Guide.append(guide,now);draw[0].run();}});
                    }
                }catch(Exception ignored){}
            });
        }
    }
}
