package app.kadr;
import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.*;
import static app.kadr.Ui.*;

/** Profile-local controls. Rows are built from live preferences and commit immediately. */
public final class SettingsActivity extends Activity {
    private SharedPreferences p,w;
    private Downloads downloads;
    private LinearLayout root,box,body;
    private ScrollView scroll;
    private int d(int v){return dp(this,v);}
    private static final String[] TITLES={"Настройки","Внешний вид","Плеер","Поиск и источники","Загрузки","Обновления","Мои данные","Режимы площадок"};
    private static final String[] ICONS={"tune","catalog","play","search","down","logo","saved"};
    private static final int[] TINTS={ACCENT,0xffb0bbff,0xffa6e5d9,0xff9dcaff,0xffe7c191,0xffc6a9ff,0xffa9cabc,0xff9dcaff};
    private int index;
    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);
        p=Profiles.prefs(this,"kadr-library");w=Profiles.web(this);downloads=new Downloads(this);
        root=column(this);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff121928,0xff06070b,0xff000000}));
        setContentView(root);
        root.setOnApplyWindowInsetsListener((v,i)->{
            v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;
        });
        show(saved==null?getIntent().getIntExtra("tab",0):saved.getInt("tab"));
        if(saved!=null)scroll.post(()->scroll.scrollTo(0,saved.getInt("scroll")));
    }
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putInt("tab",index);out.putInt("scroll",scroll.getScrollY());}
    @Override public void onBackPressed(){if(index==7){show(3);return;}if(index!=0&&getIntent().getIntExtra("tab",0)==0)show(0);else finish();}
    private void add(LinearLayout parent,View v,int space){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=d(space);parent.addView(v,lp);
    }
    private TextView t(String s,int size,int color){return text(this,s,size,color,size>=15?"sans-serif-medium":"sans-serif");}
    private void head(String title){
        TextView caption=t(title,13,TINTS[index]);caption.setLetterSpacing(.06f);caption.setPadding(d(7),0,0,0);add(body,caption,22);
        box=column(this);box.setBackground(glass(this,22));box.setPadding(d(4),d(3),d(4),d(3));add(body,box,9);
    }
    private void line(){
        if(box.getChildCount()==0)return;
        View v=new View(this);v.setBackgroundColor(0x1cffffff);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,1);lp.setMargins(d(14),0,d(14),0);box.addView(v,lp);
    }
    private LinearLayout rowLabel(String title,String detail,int icon){
        line();LinearLayout row=row(this);row.setMinimumHeight(d(64));row.setPadding(d(13),d(14),d(13),d(14));
        if(icon>0){
            Icon pic=new Icon(this,ICONS[icon],TINTS[icon]);pic.setBackground(bg(0x19000000|(TINTS[icon]&0xffffff),13,this));
            row.addView(pic,new LinearLayout.LayoutParams(d(40),d(40)));
        }
        LinearLayout copy=column(this);copy.setPadding(icon>0?d(12):0,0,d(9),0);
        copy.addView(t(title,16,PAPER));
        if(!detail.isEmpty()){TextView note=t(detail,13,MUTED);note.setLineSpacing(d(2),1f);add(copy,note,5);}
        row.addView(copy,new LinearLayout.LayoutParams(0,-2,1));add(box,row,0);return row;
    }
    private void link(String name,String desc,int icon,Runnable action){
        LinearLayout r=rowLabel(name,desc,icon);interactive(r,0,17);r.setFocusable(true);r.setOnClickListener(v->action.run());
        r.addView(t("›",25,MUTED));
    }
    private void toggle(String title,String hint,boolean current,Consumer<Boolean> save){
        LinearLayout r=rowLabel(title,hint,0);Switch s=new Switch(this);s.setChecked(current);s.setContentDescription(title);
        int[][] states={{android.R.attr.state_checked},{}};
        s.setThumbTintList(new ColorStateList(states,new int[]{TINTS[index],0xffa9afbd}));
        s.setTrackTintList(new ColorStateList(states,new int[]{0xff52617f,0xff393c45}));
        r.addView(s);s.setOnCheckedChangeListener((v,b)->save.accept(b));r.setOnClickListener(v->s.toggle());
    }
    private void flag(String key,boolean fallback,String title,String desc){
        toggle(title,desc,p.getBoolean(key,fallback),b->p.edit().putBoolean(key,b).apply());
    }
    private void choose(String title,String detail,String[] labels,int selected,IntConsumer save){
        line();LinearLayout block=column(this);block.setPadding(d(13),d(14),d(13),d(14));add(box,block,0);
        block.addView(t(title,16,PAPER));if(!detail.isEmpty())add(block,t(detail,13,MUTED),5);
        ArrayList<TextView> buttons=new ArrayList<>();LinearLayout list=null;
        int per=getResources().getConfiguration().fontScale>1.18||getResources().getConfiguration().screenWidthDp<355?2:3;
        IntConsumer paint=n->{
            for(int j=0;j<buttons.size();j++){
                TextView b=buttons.get(j);boolean active=j==n;
                interactive(b,active?TINTS[index]:0x12ffffff,13);b.setTextColor(active?INK:PAPER);b.setSelected(active);
            }
        };
        int split=labels.length==4?2:per;
        for(int i=0;i<labels.length;i++){
            int n=i;
            if(i%split==0){list=row(this);add(block,list,i==0?12:7);}
            TextView b=button(this,labels[i],PAPER,0,v->{save.accept(n);paint.accept(n);});
            b.setTextSize(13);b.setPadding(d(4),d(5),d(4),d(5));buttons.add(b);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);if(i%split>0)lp.leftMargin=d(6);list.addView(b,lp);
        }
        paint.accept(selected);
    }
    private void values(String key,int initial,String title,String desc,int[] options,String unit){
        int selected=0;String[] labels=new String[options.length];
        for(int n=0;n<options.length;n++){
            int value=options[n];if(p.getInt(key,initial)==value)selected=n;
            labels[n]=value==0?"Авто":value==Integer.MAX_VALUE?"Макс.":value+unit;
        }
        choose(title,desc,labels,selected,n->p.edit().putInt(key,options[n]).apply());
    }
    private void result(String action){setResult(RESULT_OK,new Intent().putExtra("action",action));finish();}
    private void show(int tab){
        index=tab;root.removeAllViews();LinearLayout bar=row(this);bar.setPadding(d(16),d(10),d(18),d(5));add(root,bar,0);
        Ui.Icon back=new Icon(this,"back",PAPER);interactive(back,PANEL,16);back.setContentDescription("Назад");back.setOnClickListener(v->onBackPressed());
        bar.addView(back,new LinearLayout.LayoutParams(d(46),d(46)));
        TextView title=text(this,TITLES[index],25,PAPER,"sans-serif-black");title.setLetterSpacing(-.035f);title.setPadding(d(13),0,0,0);
        bar.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        body=column(this);body.setPadding(d(17),0,d(17),d(40));scroll.addView(body);
        body.setAlpha(.4f);body.animate().alpha(1f).setDuration(150).start();
        switch(tab){
          case 7:
            head("АВТОЗАПУСК");
            rowLabel("Как выбирать видео","«Авто» запускает проверенные варианты. «Вручную» оставляет их в меню «Источник». «Выкл» исключает площадку из подбора. Личные ссылки можно открыть самим.",0);
            for(ServiceRegistry service:new ServiceRegistry[]{ServiceRegistry.VOST,ServiceRegistry.LIBRIA,
                ServiceRegistry.ANIX,ServiceRegistry.COMMONS,ServiceRegistry.RUTUBE,ServiceRegistry.VK,
                ServiceRegistry.YOUTUBE,ServiceRegistry.ARCHIVE,ServiceRegistry.CUSTOM}){
                String recent=PlaybackHealth.status(p,service,System.currentTimeMillis());
                choose(service.label,service.hint+(recent.isEmpty()?"":"\n"+recent),
                    new String[]{"Авто","Вручную","Выкл"},service.mode(p),n->service.mode(p,n));
            }
            break;
          case 0:
            LinearLayout banner=column(this);banner.setPadding(d(19),d(18),d(19),d(18));
            GradientDrawable wash=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff283451,0xff1f2337,0xff181723});
            wash.setCornerRadius(d(24));wash.setStroke(d(1),0x33ffffff);banner.setBackground(wash);add(body,banner,15);
            TextView mark=t("К А Д Р     /     8.0",12,ACCENT);mark.setLetterSpacing(.1f);banner.addView(mark);
            long time=p.getLong("watchSeconds",0)/60;
            add(banner,text(this,"Твой кинозал",25,PAPER,"sans-serif-black"),10);
            add(banner,t((time>0?time/60+" ч "+time%60+" мин просмотра  ·  ":"")+(downloads.wifi()?"Загрузки по Wi-Fi":"Загрузки по любой сети"),13,ACCENT),7);
            head("ПРОСМОТР");
            String[] descriptions={"","Главная, постеры, рекомендации","Качество, жесты, перемотка","Фильмы, сериалы и озвучки","Сеть, размер файлов, очередь","Серии, каталог, фоновый поиск","Источники, резервная копия, импорт"};
            for(int i=1;i<descriptions.length;i++){int n=i;if(i==4)head("НА УСТРОЙСТВЕ");link(TITLES[i],descriptions[i],i,()->show(n));}
            add(body,t("Изменения сохраняются сразу в текущем профиле.",13,MUTED),18);break;
          case 1:
            head("КАТАЛОГ");
            choose("При запуске","",new String[]{"Главная","Каталог","Поиск","Библиотека"},p.getInt("start",0),n->p.edit().putInt("start",n).apply());
            values("grid",0,"Постеров в ряду","Авто подстраивается под размер экрана.",new int[]{0,2,3},"");
            flag("discover",true,"Расширенный поиск","Искать по началу русского и оригинального названия в личном индексе IMDb.");
            head("ГЛАВНАЯ");
            flag("show-vk",true,"Подборка VK Видео","Твои пять ссылок и открытые видео группы.");
            flag("hide-watched",true,"Скрывать просмотренное","В персональных рекомендациях.");
            flag("show-history",true,"Продолжить просмотр","Показывать незавершённые видео вверху.");break;
          case 2:
            head("ВОСПРОИЗВЕДЕНИЕ");
            flag("auto-next",true,"Следующая серия","Запускать автоматически, когда плеер сообщает о завершении.");
            values("step",10,"Шаг перемотки","Кнопки и двойное касание по краям экрана.",new int[]{5,10,15,30}," с");
            head("ПЛЕЕР КАДРА");
            flag("skipOpen87",false,"Пропускать опенинг","Только по меткам выбранного видео. Перемотка назад позволяет посмотреть заставку.");
            flag("skipEnd87",false,"Пропускать эндинг","До конца отмеченных титров, чтобы сохранить сцену после них.");
            flag("pipHome87",false,"Мини-плеер при сворачивании","Когда видео идёт, кнопка «Домой» включает режим «Картинка в картинке».");
            float[] speeds={.75f,1f,1.25f,1.5f,1.75f,2f};int selected=1;
            for(int i=0;i<speeds.length;i++)if(speeds[i]==p.getFloat("speed",1))selected=i;
            choose("Скорость","",new String[]{"0,75×","1×","1,25×","1,5×","1,75×","2×"},selected,n->p.edit().putFloat("speed",speeds[n]).apply());
            values("quality",0,"Качество потока","Верхний предел для адаптивного видео.",new int[]{0,360,480,720,1080,2160,Integer.MAX_VALUE},"p");
            flag("flicksFirst80",false,"Сначала Flicksbar","Открывать kinopoisk.me внутри приложения по кнопке «Смотреть». У сайта свой плеер.");
            link("Провайдеры видео","Дополнительные списки JSON для плеера Кадра",3,()->Sources.providers(this,null));
            flag("fill-screen",false,"Заполнять экран","Края видео могут обрезаться.");
            flag("swipe",true,"Жесты","Яркость, громкость и перемотка свайпом.");
            flag("hold",true,"Ускорение при удержании","Временно включать скорость 2×.");
            values("controls",4,"Скрывать кнопки через","",new int[]{2,4,6,10}," с");
            values("intro",85,"Пропуск заставки","Шаг кнопки в сериалах.",new int[]{30,60,85,90}," с");break;
          case 3:
            head("ПОИСК И ЗАПУСК");
            flag("network",true,"Искать автоматически","Для поиска площадки получают название или номер релиза и серию.");
            flag("studioRefresh",true,"Мосфильм","Обновлять ссылки на фильм или выбранную часть по странице киностудии.");
            link("Режимы площадок","Авто, только ручной выбор или отключение. Здесь же видны недавние сбои связи.",3,()->show(7));
            flag("health87",true,"Учитывать сбои источников","Сначала пробовать рабочие площадки. После сбоя приоритет восстановится через 2, 10 или 30 минут.");
            link("Сбросить историю доступности","Вернуть исходный порядок площадок.",3,()->{
                PlaybackHealth.clear(p);Toast.makeText(this,"История сброшена",Toast.LENGTH_SHORT).show();
            });
            link("Вернуть скрытые видео","Снять отметки «Не то видео» в этом профиле.",3,()->{
                Library.restoreSources(p);
                Toast.makeText(this,"Скрытые видео возвращены",Toast.LENGTH_SHORT).show();
            });
            head("ПЛЕЕР В КАРТОЧКЕ");
            link("Любимая озвучка","Выше в списке будут версии с названием студии.",2,()->V7.voice(this));
            link("Мои источники","Обновить или удалить свой список HTTPS-ссылок.",3,()->Sources.manage(this,null));
            head("ВЫБОР ВЕРСИИ");
            String[] codes={"auto","vk","rt","yt","ia"};
            choose("Приоритет","Для уже найденных вариантов.",new String[]{"Авто","VK Видео","RUTUBE","YouTube","Архив"},Arrays.asList(codes).indexOf(p.getString("preferred","auto")),n->p.edit().putString("preferred",codes[n]).apply());
            flag("remember",true,"Запоминать удачный вариант","Учитывать источник при следующем запуске той же серии или фильма.");
            flag("ads",true,"Учитывать рекламу","Выбирать в первую очередь варианты без пометки о рекламе.");
            flag("eco",false,"Экономия трафика","В режиме «Авто» ограничивает адаптивное видео до 480p и отключает запрос максимального качества.");break;
          case 4:
            head("ОФЛАЙН");
            toggle("Только Wi-Fi","Применяется к новым загрузкам. Роуминг отключён.",downloads.wifi(),b->downloads.wifi(b));
            flag("alternatives",true,"Искать другие копии","При нажатии «Скачать» искать доступный файл по названию в Internet Archive.");
            flag("small-first",true,"Компактные версии выше","Сортировать варианты по размеру.");
            link("Мои загрузки","Открыть очередь, повторить или удалить загрузку",4,()->result("downloads"));
            add(body,t("Файлы сохраняются в папке приложения. При удалении «Кадра» они удалятся. Для части публикаций площадка разрешает офлайн только в своём приложении.",14,MUTED),16);break;
          case 5:
            head("ФОНОВЫЕ ЗАДАЧИ");
            toggle("Новые серии","Уведомления о выходе серий.",p.getBoolean("notify",false),b->{
                p.edit().putBoolean("notify",b).apply();
                if(b&&Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0)
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},98);
                Updates.schedule(this);
            });
            flag("refresh",false,"Обновлять каталог","Загружать новые сериалы TVmaze.");
            flag("prefetch",false,"Проверять «В планах»","На зарядке искать до четырёх фильмов в выбранных источниках при включённом автопоиске. Видео не скачивается.");
            flag("vk-refresh",false,"Обновлять VK Видео","Проверять пять ссылок и открытую ленту topfilm2020.");
            add(body,t("Android планирует проверки примерно дважды в сутки в безлимитной сети.",14,MUTED),18);break;
          case 6:
            head("БИБЛИОТЕКА");
            link("Импорт видео и списков","Файл, ссылка, JSON, M3U или TXT",1,()->result("import"));
            link("Перенос данных","Сохранить или восстановить списки и прогресс",6,()->result("data"));
            head("ПОДБОР ИСТОЧНИКОВ");
            link("Снять исключения","Вернуть скрытые вручную публикации",3,()->result("reset"));
            link("Забыть выбранные версии","Сохранит историю и загруженные файлы",2,()->{
                SharedPreferences.Editor e=p.edit();
                for(String k:p.getAll().keySet())if(k.startsWith("choice:")||k.startsWith("picked:")||k.startsWith("prefetch:")||k.startsWith("match:")||k.startsWith("matchtime:"))e.remove(k);
                e.apply();Toast.makeText(this,"Сохранённые варианты сброшены",Toast.LENGTH_SHORT).show();
            });
        }
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        if(code==98&&(results.length==0||results[0]!=0)){p.edit().putBoolean("notify",false).apply();show(5);}
    }
    @Override protected void onPause(){super.onPause();Updates.schedule(this);}
}
