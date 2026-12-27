package app.kadr;
import android.app.*;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import android.content.*;
import android.net.Uri;
import java.util.*;
import java.util.concurrent.*;
import static app.kadr.Ui.*;

/** Independently populated source rows. No request or queue survives a dismissed sheet by accident. */
final class OfflineSheet {
    final Activity a;final Library lib;final Downloads downloads;
    final Library.Film film;final Offline.Target target;final Runnable refresh;
    final Dialog dialog;final LinearLayout body;
    final ExecutorService pool=Executors.newFixedThreadPool(3);
    final Set<String> seen=new HashSet<>();
    int d(int n){return dp(a,n);}
    void add(LinearLayout to,View v,int space){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=d(space);to.addView(v,p);
    }
    TextView note(String text){return text(a,text,13,MUTED,"sans-serif");}
    OfflineSheet(Activity activity,Library library,Library.Film f,Offline.Target t,Runnable onUpdate){
        a=activity;lib=library;film=f;target=t;refresh=onUpdate;downloads=new Downloads(a);
        dialog=new Dialog(a,android.R.style.Theme_Material_NoActionBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        ScrollView scroll=new ScrollView(a);scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(false);
        body=column(a);body.setBackground(glass(a,26));body.setPadding(d(18),d(16),d(18),d(28));scroll.addView(body);
        dialog.setContentView(scroll);dialog.setOnDismissListener(x->pool.shutdownNow());
        Window window=dialog.getWindow();window.setBackgroundDrawable(new ColorDrawable(0));window.setGravity(Gravity.BOTTOM);
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);window.setDimAmount(.64f);
        LinearLayout bar=row(a);bar.addView(text(a,"Скачать",26,PAPER,"sans-serif-black"),new LinearLayout.LayoutParams(0,-2,1));
        bar.addView(button(a,"Готово",ACCENT,0x1cffffff,v->dialog.dismiss()));add(body,bar,0);
        add(body,text(a,target.name,16,PAPER,"sans-serif-medium"),9);
        Switch wifi=new Switch(a);wifi.setText("Только Wi-Fi  ");wifi.setTextColor(ACCENT);
        wifi.setChecked(downloads.wifi());wifi.setOnCheckedChangeListener((v,b)->downloads.wifi(b));wifi.setMinHeight(d(48));add(body,wifi,6);
        add(body,note("Выбери файл. Офлайн-копия появится в библиотеке и на этой карточке. Если автор оставил только плеер, проверь другие версии."),3);
    }
    private boolean alive(){return !a.isDestroyed()&&!a.isFinishing()&&dialog.isShowing();}
    void show(List<Streams.Choice> sources,Runnable manual){
        dialog.show();
        Window win=dialog.getWindow();
        win.setLayout(Math.min(a.getResources().getDisplayMetrics().widthPixels,d(620)),(int)(a.getResources().getDisplayMetrics().heightPixels*.82));
        win.getDecorView().setOnApplyWindowInsetsListener((v,i)->{v.setPadding(0,0,0,i.getSystemWindowInsetBottom());return i;});
        List<Offline.File> linked=Offline.attached(film,target);
        if(!linked.isEmpty()){
            LinearLayout section=section(body,"Файлы из твоего списка");
            for(Offline.File f:linked)add(section,button(a,"↓   "+f.title+"  ·  "+f.by,INK,ACCENT,v->queue(f)),7);
        }
        String saved=lib.prefs.getString(target.key,"");
        Library.Film local=saved.isEmpty()?null:lib.find(saved);
        if(local!=null&&!local.episodes.isEmpty()){
            add(body,button(a,"Открыть мою версию",ACCENT,PANEL,v->{
                dialog.dismiss();a.startActivity(new Intent(a,PlayerActivity.class).putExtra("film",local.id).putExtra("episode",0));
            }),8);
        }
        for(Streams.Choice c:sources)source(c);
        LinearLayout more=column(a);add(body,more,0);
        if(sources.isEmpty()&&lib.mask()!=0&&!film.personal&&!film.title.startsWith("VK Видео · ")){
            TextView status=note("Проверяем источники по названию и длительности…");add(more,status,13);
            pool.submit(()->{
                try{
                    Finder.Result result=Finder.search(film.title,film.year,film.minutes,target.season,target.episode,true,lib.mask(),null);
                    a.runOnUiThread(()->{
                        if(!alive())return;
                        int count=0;Set<String> platforms=new HashSet<>();
                        for(Finder.Hit hit:result.items)if(lib.accept(hit,true)&&platforms.add(hit.choice().kind)){
                            count++;source(hit.choice(),more);
                        }
                        status.setText(count==0?"Точных совпадений на площадках не найдено":"Другие публикации · проверь соответствие");
                    });
                }catch(Exception ex){a.runOnUiThread(()->{if(alive())status.setText("Нет ответа от площадок");});}
            });
        }
        if(!film.title.startsWith("VK Видео · ")&&(lib.mask()&4)!=0){
            LinearLayout list=section(body,"Другие копии · Internet Archive");
            String hint="Возможные совпадения. Сверь название, язык и версию до загрузки.";
            if(lib.prefs.getBoolean("alternatives",true))check(list,()->Offline.search(film,target),hint);
            else add(list,button(a,"Проверить архив",ACCENT,PANEL,v->check(list,()->Offline.search(film,target),hint)),6);
        }
        if(manual!=null&&lib.pinned(target)!=null)add(body,button(a,"Отвязать мою публикацию",MUTED,PANEL,v->{
            lib.prefs.edit().remove("pinned:"+target.key).apply();dialog.dismiss();refresh.run();
        }),12);
        if(manual!=null)add(body,button(a,"Добавить свой источник",ACCENT,PANEL,v->{dialog.dismiss();manual.run();}),18);
        add(body,note("Открытие площадки по кнопке не добавляет файл в «Кадр». Скачанное в другом приложении остаётся в нём."),12);
    }
    LinearLayout section(LinearLayout parent,String name){
        LinearLayout block=column(a);block.setBackground(bg(0x10ffffff,17,a));block.setPadding(d(14),d(14),d(14),d(14));add(parent,block,12);
        add(block,text(a,name,16,PAPER,"sans-serif-medium"),0);return block;
    }
    void source(Streams.Choice choice){source(choice,body);}
    void source(Streams.Choice choice,LinearLayout parent){
        String url=Offline.watch(choice);if(url.isEmpty()||!seen.add(url))return;
        LinearLayout box=section(parent,Offline.brand(choice));
        if(choice.label.length()>12)add(box,note(choice.label),6);
        LinearLayout list=column(a);add(box,list,0);
        if(choice.kind.equals("yt")||choice.kind.equals("vk")||choice.kind.equals("rt"))
            add(list,note("Проверим открытые ссылки автора. Офлайн-режим самой площадки работает только в её приложении."),6);
        LinearLayout files=column(a);add(list,files,0);
        check(files,()->Offline.provider(choice),"Файлы публикации");
        add(box,button(a,"Открыть в "+Offline.brand(choice)+"  ↗",ACCENT,0x12ffffff,v->{
            try{a.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(Exception err){toast("На телефоне нет подходящего приложения");}
        }),10);
    }
    void check(LinearLayout into,Callable<List<Offline.File>> task,String label){
        into.removeAllViews();add(into,note("Ищем открытые файлы…"),8);
        pool.submit(()->{
            List<Offline.File> files=new ArrayList<>();boolean failed=false;
            try{files.addAll(task.call());}catch(Exception err){failed=true;}
            files.sort(Comparator.comparingLong(f->f.size));
            if(!lib.prefs.getBoolean("small-first",true))Collections.reverse(files);
            boolean error=failed;
            a.runOnUiThread(()->{
                if(!alive())return;
                into.removeAllViews();
                if(error){add(into,button(a,"Нет ответа · Повторить",ACCENT,0x14ffffff,v->check(into,task,label)),9);return;}
                if(files.isEmpty()){add(into,note("Открытого файла для скачивания не найдено."),8);return;}
                add(into,note(label),8);Set<String> links=new HashSet<>();
                for(Offline.File f:files){
                    if(!links.add(f.url))continue;
                    String size=f.size>0?"  ·  "+android.text.format.Formatter.formatFileSize(a,f.size):"";
                    TextView button=button(a,"↓  "+f.title+size,INK,ACCENT,v->queue(f));
                    button.setPadding(d(10),d(10),d(10),d(10));add(into,button,9);
                }
            });
        });
    }
    private void queue(Offline.File f){
        if(f.size>0&&a.getExternalFilesDir(null)!=null&&a.getExternalFilesDir(null).getUsableSpace()<f.size){toast("Недостаточно места на телефоне");return;}
        if(!Offline.valid(f.url)){toast("Нужна прямая ссылка на видео");return;}
        new AlertDialog.Builder(a).setTitle("Сохранить в «Кадре»?").setMessage(f.by+"\n"+f.title+"\n\nДля «"+target.name+"»"+(downloads.wifi()?" · только по Wi-Fi":""))
            .setNegativeButton("Отмена",null).setPositiveButton("Скачать",(v,n)->{
                if(!alive())return;
                Library.Film copy=lib.addMedia(target.name,f.url,false,false);
                try{
                    boolean added=downloads.start(copy,copy.episodes.get(0));
                    lib.prefs.edit().putString(target.key,copy.id).putString("last-copy:"+film.id,copy.id).apply();
                    toast(added?"Добавлено в «Библиотека → Загрузки»":"Уже в загрузках");dialog.dismiss();refresh.run();
                }catch(RuntimeException err){toast("Не удалось добавить в очередь. Проверь хранилище и диспетчер загрузок.");}
            }).show();
    }
    void toast(String message){Toast.makeText(a,message,Toast.LENGTH_LONG).show();}
}
