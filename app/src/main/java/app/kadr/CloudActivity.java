package app.kadr;
import android.app.*;
import android.content.*;
import android.view.*;
import android.widget.*;
import android.os.Bundle;
import android.text.InputType;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import java.util.*;
import java.io.*;
import org.json.*;
import static app.kadr.Ui.*;

public final class CloudActivity extends Activity {
    private Cloud cloud;
    private LinearLayout body;
    private TextView status;
    private boolean busy;
    private boolean panel;
    private String editId="";
    private Library catalog;
    private JSONObject local;
    private int d(int x){return dp(this,x);}
    private static String str(EditText t){return t.getText().toString().trim();}
    private int number(EditText t){try{return Integer.parseInt(str(t));}catch(Exception e){return 0;}}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);cloud=new Cloud(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        editId=getIntent().getStringExtra("edit");if(editId==null)editId="";
        panel=!editId.isEmpty()&&(cloud.admin()||!cloud.configured());
        setResult(RESULT_OK);
        try {local=new JSONObject(cloud.state.getString("local6","{}"));}catch(Exception e){local=new JSONObject();}
        if(panel)admin();else home();
    }
    private void add(LinearLayout into,View view,int gap,int height){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,height<0?-2:d(height));p.topMargin=d(gap);into.addView(view,p);
    }
    private void layout(String title,String eyebrow){
        ScrollView scroll=new ScrollView(this);
        scroll.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xff111a29,0xff030407,0xff000000}));
        scroll.setFillViewport(true);body=column(this);body.setPadding(d(18),d(10),d(18),d(42));scroll.addView(body);
        scroll.setFitsSystemWindows(true);setContentView(scroll);
        scroll.setOnApplyWindowInsetsListener((v,i)->{
            if(android.os.Build.VERSION.SDK_INT>=30){
                android.graphics.Insets pad=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.ime()|WindowInsets.Type.displayCutout());
                v.setPadding(pad.left,pad.top,pad.right,pad.bottom);
            }return i;
        });
        scroll.requestApplyInsets();body.setFocusableInTouchMode(true);body.requestFocus();
        TextView back=text(this,"‹   "+(panel?"К облаку":"В библиотеку"),16,ACCENT,"sans-serif-medium");
        back.setOnClickListener(v->onBackPressed());back.setGravity(Gravity.CENTER_VERTICAL);add(body,back,0,46);
        TextView name=text(this,title,34,PAPER,"sans-serif-black");name.setLetterSpacing(-.035f);add(body,name,4,-1);
        status=text(this,eyebrow,14,0xffadccfa,"sans-serif");status.setLineSpacing(d(3),1);add(body,status,7,-1);
    }
    private LinearLayout box(String title,String note){
        LinearLayout b=column(this);b.setBackground(glass(this,22));b.setPadding(d(16),d(15),d(16),d(16));add(body,b,16,-1);
        add(b,text(this,title,19,PAPER,"sans-serif-medium"),0,-1);
        if(!note.isEmpty())note(b,note);return b;
    }
    private void note(LinearLayout b,String msg){
        TextView n=text(this,msg,14,MUTED,"sans-serif");n.setLineSpacing(d(3),1);add(b,n,7,-1);
    }
    private void action(LinearLayout b,String title,boolean main,Runnable call){
        add(b,button(this,title,main?INK:PAPER,main?ACCENT:PANEL,v->{if(!busy)call.run();}),10,50);
    }
    private void check(LinearLayout b,String label,String key,boolean def){
        CheckBox t=new CheckBox(this);t.setTextColor(PAPER);t.setText(label);t.setChecked(cloud.state.getBoolean(key,def));
        t.setOnCheckedChangeListener((v,c)->{cloud.state.edit().putBoolean(key,c).apply();Updates.schedule(this);});add(b,t,6,-1);
    }
    private EditText field(LinearLayout b,String hint,String value,boolean number){
        EditText e=new EditText(this);e.setSingleLine();e.setHint(hint);e.setContentDescription(hint);e.setText(value);e.setTextColor(PAPER);
        e.setTextSize(15);e.setHintTextColor(MUTED);e.setPadding(d(13),0,d(13),0);e.setBackground(bg(0x8c050911,13,this));
        e.setInputType(number?InputType.TYPE_CLASS_NUMBER:InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        add(b,e,9,50);return e;
    }
    private void say(String text){if(!isDestroyed()&&!isFinishing()){status.setText(text);Toast.makeText(this,text,Toast.LENGTH_LONG).show();}}
    interface Work{String run()throws Exception;}
    private void run(Work work,Runnable success){
        if(busy)return;busy=true;status.setText("Подключение…");
        Cloud.queue.execute(()->{
            try{
                String reply=work.run();
                runOnUiThread(()->{busy=false;if(isDestroyed()||isFinishing())return;if(success!=null)success.run();say(reply);});
            }catch(Exception e){runOnUiThread(()->{busy=false;say(Cloud.explain(e));});}
        });
    }
    private void confirm(String title,String message,Runnable on){
        new AlertDialog.Builder(this).setTitle(title).setMessage(message).setNegativeButton("Отмена",null).setPositiveButton("Продолжить",(d,i)->on.run()).show();
    }
    private String date(String key){
        long n=cloud.state.getLong(key,0);return n==0?"ещё не было":new java.text.SimpleDateFormat("dd.MM · HH:mm",Locale.ROOT).format(new Date(n));
    }
    private void home(){
        panel=false;
        layout("Кадр Облако",cloud.active()?cloud.state.getString("mail",""):cloud.configured()?"Гостевой режим  ·  "+cloud.api().project:"Гостевой режим  ·  данные на телефоне");
        if(!cloud.configured()){
            LinearLayout b=box("Подключение","Каталог и скачанные файлы доступны без входа. Для синхронизации нужен проект Firebase. Используй только свой проект или конфигурацию от владельца «Кадра».");
            EditText project=field(b,"ID проекта Firebase","",false);
            action(b,"Подключить проект",true,()->{
                String id=str(project);
                if(!id.matches("[a-z][a-z0-9-]{4,28}[a-z0-9]")){say("Проверь ID проекта");return;}
                run(()->{JSONObject input=CloudApi.http("https://"+id+".web.app/__/firebase/init.json","",null,false);
                    if(!id.equals(input.optString("projectId")))throw new IllegalArgumentException("Проект не совпал");
                    cloud.configure(input);return "Проект подключён";},this::home);
            });
            action(b,"Выбрать файл конфигурации",false,()->openDoc(601));
            LinearLayout draft=box("Локальная редакция","Добавляй фильмы, проверенные видео и подборки на своём устройстве. В сеть изменения не отправляются.");
            action(draft,"Открыть Кадр Admin",false,this::admin);
        }else if(!cloud.active()){
            LinearLayout b=box("Войти в «Кадр»","Профиль приложения хранит в Firebase списки, оценки и прогресс. Используй отдельный пароль для «Кадра». Вход в Google здесь не требуется.");
            EditText email=field(b,"Электронная почта","",false);email.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
            EditText password=field(b,"Пароль «Кадра»","",false);password.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);password.setSaveEnabled(false);
            action(b,"Войти",true,()->login(email,password,false));
            action(b,"Зарегистрироваться",false,()->login(email,password,true));
            action(b,"Сбросить пароль",false,()->{String mail=str(email);if(mail.isEmpty()){say("Укажи почту");return;}
                run(()->{cloud.api().auth("sendOobCode",new JSONObject().put("requestType","PASSWORD_RESET").put("email",mail));return "Проверь почту";},null);});
        }else{
            LinearLayout b=box("Моя библиотека","Последняя синхронизация — "+date("lastSync")+". Видео, личные ссылки и загрузки остаются на телефоне.");
            String err=cloud.state.getString("syncError","");if(!err.isEmpty())note(b,err);
            action(b,"Синхронизировать",true,()->run(()->{cloud.sync();return "Списки и прогресс синхронизированы";},this::home));
            check(b,"Синхронизировать автоматически","sync",true);
            check(b,"Отправлять мои жалобы редактору","reports",false);
            note(b,"При жалобе отправляются ID профиля, карточки, ссылка на видео, номер серии и причина.");
            action(b,"Добавить гостевые списки",false,()->confirm("Объединить списки?","В профиль попадут оценки, статусы и прогресс гостя на этом устройстве. Текущие записи профиля сохранятся.",()->run(()->{cloud.importGuest();cloud.sync();return "Гостевые записи добавлены";},this::home)));
            action(b,"Выйти из профиля",false,()->confirm("Выйти?","На экране снова появится гостевая библиотека. Данные аккаунта сохранятся для следующего входа.",()->run(()->{cloud.logout();return "Гостевой режим";},this::home)));
            if(cloud.admin())action(body,"Кадр Admin   ›",true,this::admin);
            else {note(body,"ID профиля для выдачи прав редактора");TextView uid=text(this,cloud.uid(),14,ACCENT,"monospace");uid.setTextIsSelectable(true);add(body,uid,4,-1);}
        }
        if(cloud.configured()){
            LinearLayout b=box("Каталог","Обновление — "+date("checked")+". При сбое останется последняя рабочая версия.");
            check(b,"Проверять правки при запуске","enabled",true);
            action(b,"Обновить каталог",false,()->run(()->cloud.refresh()?"Изменения приняты":"Каталог актуален",this::home));
            check(b,"Обновлять базу по Wi-Fi","packs",false);
            action(b,"Проверить базу · "+CatalogPack.version(this),false,()->confirm("Обновить базу?","При наличии новой версии загрузится до 64 МБ. Она появится после перезапуска приложения.",()->run(()->CatalogPack.check(this,cloud.api())?"Новая база проверена. Перезапусти приложение":"База актуальна",this::home)));
            if(!cloud.active())action(b,"Отключить проект",false,()->confirm("Отключить проект?","После перезапуска останется встроенный каталог и локальная редакция.",()->{
                cloud.state.edit().remove("project").remove("packProject").remove("packVersion").remove("packs").remove("api").remove(Feed.KEY).remove("checked").commit();home();
            }));
        }
        LinearLayout version=box("Версия 8.0.0 · Alpha 10","Обновления приложения публикуются в GitHub Releases.");
        action(version,"Проверить обновления",false,()->run(()->{String tag=CloudApi.release();return tag.isEmpty()?"Новых версий нет":"Доступна "+tag;},null));
        action(version,"Открыть GitHub Releases",false,()->open(CloudApi.REPO+"/latest"));
    }
    private void login(EditText email,EditText password,boolean register){
        String mail=str(email),pass=password.getText().toString();
        if(!android.util.Patterns.EMAIL_ADDRESS.matcher(mail).matches()||pass.length()<(register?8:1)){say("Укажи почту и пароль. Для регистрации нужно от 8 символов");return;}
        password.setText("");
        run(()->{cloud.auth(mail,pass,register);try{cloud.sync();return "Профиль подключён";}catch(Exception e){return "Вход выполнен. "+Cloud.explain(e);}},this::home);
    }
    private void open(String url){try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(Exception e){say("Нет подходящего приложения");}}
    private void openDoc(int n){try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),n);}catch(Exception e){say("Не удалось открыть файлы");}}
    private void saveDoc(){
        try{startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json").putExtra(Intent.EXTRA_TITLE,"Kadr-feed.json").addCategory(Intent.CATEGORY_OPENABLE),603);}catch(Exception e){say("Не удалось выбрать папку");}
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(result!=RESULT_OK||data==null||data.getData()==null)return;
        Uri u=data.getData();if(!"content".equals(u.getScheme()))return;
        if(code==603){
            String raw=current();
            run(()->{try(OutputStream out=getContentResolver().openOutputStream(u,"wt")){out.write(raw.getBytes("UTF-8"));}return "Копия сохранена";},null);
        }else if(code==601||code==602){
            final JSONObject[] parsed=new JSONObject[1];
            run(()->{try(InputStream s=getContentResolver().openInputStream(u)){
                parsed[0]=new JSONObject(new String(Library.readLimited(s,code==601?32768:680000),"UTF-8"));
                if(code==601)new CloudApi(parsed[0].getString("projectId"),parsed[0].getString("apiKey"));
                else new Feed(parsed[0].toString());
                return "Файл прочитан";
            }},()->{
                if(code==601)confirm("Подключить проект "+parsed[0].optString("projectId")+"?","В этом проекте будет храниться библиотека после входа.",()->run(()->{cloud.configure(parsed[0]);return "Проект подключён";},this::home));
                else confirm("Заменить правки каталога?",cloud.configured()?"Изменения будут видны всем. Сначала сохрани копию.":"Локальная редакция будет заменена.",()->publish(doc->{
                    for(String k:Profiles.keys(doc))doc.remove(k);for(String k:Profiles.keys(parsed[0]))doc.put(k,parsed[0].get(k));
                },null));
            });
        }
    }
    @Override public void onBackPressed(){if(busy){say("Дождись завершения");return;}if(panel)home();else super.onBackPressed();}
    private String current(){return cloud.configured()?cloud.state.getString(Feed.KEY,"{}"):local.toString();}
    private void publish(Cloud.Edit action,String resolve){
        boolean online=cloud.configured();
        run(()->{
            if(online){if(!cloud.admin())throw new IllegalArgumentException("Нет прав редактора");cloud.publish(action,resolve);}
            else {
                JSONObject copy=new JSONObject(local.toString());action.change(copy);new Feed(copy.toString());
                cloud.state.edit().putString("local6",copy.toString()).commit();local=copy;
            }
            return online?"Изменения опубликованы":"Сохранено на телефоне";
        },()->{catalog=null;admin();});
    }
    private void edit(Cloud.Edit action){
        if(cloud.configured())confirm("Опубликовать изменения?","Правки получат пользователи подключённого проекта.",()->publish(action,null));
        else publish(action,null);
    }
    private String join(JSONArray a){
        StringBuilder b=new StringBuilder();if(a!=null)for(int i=0;i<a.length();i++){if(i>0)b.append(", ");b.append(a.optString(i));}return b.toString();
    }
    private void admin(){
        if(cloud.configured()&&!cloud.admin()){home();return;}
        panel=true;layout("Кадр Admin",cloud.configured()?"Общий каталог  ·  "+cloud.api().project:"Черновик  ·  только на устройстве");
        if(catalog==null){run(()->{catalog=new Library(this);return "Редакция готова";},this::admin);return;}
        JSONObject feed;
        try{feed=new JSONObject(current());}catch(Exception err){say("Повреждён выпуск");return;}
        LinearLayout intro=box("Редакция","Карточек в каталоге  ·  "+catalog.films.size()+"\nИсточников добавлено  ·  "+size(feed,"links")+"     Скрыто  ·  "+size(feed,"blocked"));
        if(cloud.admin())action(intro,"Разобрать жалобы и предложения",true,()->inbox(""));
        LinearLayout lookup=box("Найти карточку","Начни с названия, затем выбери фильм или сериал.");
        EditText search=field(lookup,"Название или ID","",false);
        action(lookup,"Найти",false,()->search(str(search)));
        Library.Film film=editId.isEmpty()?null:catalog.find(editId);
        LinearLayout b=box(film==null?"Новая карточка":film.title,film==null?"После сохранения можно добавить видео.":"ID  ·  "+film.id);
        EditText title=field(b,"Название",film==null?"":film.title,false);
        EditText year=field(b,"Год",film==null?"":""+film.year,true);
        EditText min=field(b,"Длительность в минутах",film==null||film.minutes==0?"":""+film.minutes,true);
        EditText genre=field(b,"Жанр",film==null||film.genres.isEmpty()?"":film.genres.get(0),false);
        EditText description=field(b,"Краткое описание",film==null?"":film.description,false);
        CheckBox series=new CheckBox(this);series.setText("Сериал");series.setTextColor(PAPER);series.setChecked(film!=null&&film.series);series.setEnabled(film==null);add(b,series,4,-1);
        action(b,"Сохранить карточку",true,()->{
            String id=film==null?"cloud-"+UUID.randomUUID():film.id,name=str(title),tag=str(genre),about=str(description);int y=number(year),minutes=number(min);boolean show=series.isChecked();
            if(y<1880||y>2100||name.isEmpty()){say("Укажи название и год");return;}
            edit(doc->{
                JSONArray rows=Cloud.list(doc,"cards");for(int i=rows.length()-1;i>=0;i--)if(rows.getJSONObject(i).optString("id").equals(id))rows.remove(i);
                rows.put(new JSONObject().put("title",name).put("id",id).put("series",show).put("year",y).put("description",about).put("minutes",minutes).put("genre",tag.isEmpty()?"Новинки":tag));
                editId=id;
            });
        });
        if(film!=null){
            action(b,"Создать другую карточку",false,()->{editId="";admin();});
            if(film.episodes.isEmpty())sourceEditor(film);
        }
        LinearLayout picks=box("Подборка на главной","До 40 ID через запятую. Очисти список, чтобы убрать подборку.");
        EditText label=field(picks,"Заголовок",feed.optString("headline","Выбор редакции"),false);
        EditText ids=field(picks,"ID карточек",join(feed.optJSONArray("featured")),false);
        if(film!=null)action(picks,"Добавить выбранную карточку",false,()->ids.setText((str(ids).isEmpty()?"":str(ids)+", ")+film.id));
        action(picks,"Сохранить подборку",true,()->{
            Set<String> selected=new LinkedHashSet<>();String heading=str(label);
            for(String id:str(ids).split("[,\\s]+"))if(!id.isEmpty()){
                Library.Film f=catalog.find(id);if(f==null||f.personal){say("Не найден ID "+id);return;}selected.add(id);
            }
            edit(doc->doc.put("headline",heading).put("featured",new JSONArray(selected)));
        });
        LinearLayout backup=box("Копия правок","В системном окне можно выбрать Google Диск. В файл попадают только правки каталога и подборка.");
        action(backup,"Сохранить JSON",false,this::saveDoc);
        action(backup,"Импортировать JSON",false,()->openDoc(602));
    }
    private int size(JSONObject doc,String key){JSONArray a=doc.optJSONArray(key);return a==null?0:a.length();}
    private void search(String term){
        if(term.isEmpty())return;
        final List<Library.Film> hits=new ArrayList<>();
        run(()->{
            Library.Search search=new Library.Search(term);
            for(Library.Film f:catalog.films)if(!f.personal&&(f.id.equals(term)||search.rank(f)>=0)){hits.add(f);if(hits.size()>=30)break;}
            return hits.isEmpty()?"Совпадений нет":"Выбери карточку";
        },()->{
            if(hits.isEmpty())return;
            String[] names=new String[hits.size()];
            for(int i=0;i<names.length;i++){Library.Film f=hits.get(i);names[i]=f.title+" · "+f.year+" · "+f.id;}
            new AlertDialog.Builder(this).setTitle("Карточки").setItems(names,(d,i)->{editId=hits.get(i).id;admin();}).show();
        });
    }
    private void sourceEditor(Library.Film f){
        LinearLayout b=box("Источники","Только открытые видео YouTube, RUTUBE, VK, OK или Internet Archive. Подтверждай звук после просмотра.");
        EditText url=field(b,"Ссылка на видео","",false);
        EditText s=f.series?field(b,"Сезон","1",true):null,e=f.series?field(b,"Серия","1",true):null;
        CheckBox ru=new CheckBox(this);ru.setText("Проверил русский звук");ru.setTextColor(PAPER);add(b,ru,6,-1);
        action(b,"Подтвердить видео",true,()->{
            int season=f.series?number(s):0,ep=f.series?number(e):0;boolean russian=ru.isChecked();String link=str(url);
            if(f.series&&(season<1||ep<1)){say("Укажи сезон и серию");return;}
            edit(doc->Cloud.link(doc,f.id,season,ep,link,russian));
        });
        action(b,"Скрыть видео во всём каталоге",false,()->{String link=str(url);edit(doc->block(doc,link));});
        if(!f.parts.isEmpty())action(b,"Выбрать текущий источник",false,()->{
            List<String> lines=new ArrayList<>(),links=new ArrayList<>();List<JSONObject> eps=new ArrayList<>();
            for(int i=0;i<f.parts.size();i++)for(Streams.Choice c:Streams.get(f,i)){
                String ref=Feed.canonical(c);if(ref.isEmpty())continue;
                lines.add(Streams.label(f,i)+"  ·  "+c.label);links.add(ref);eps.add(f.parts.get(i));
            }
            if(links.isEmpty()){say("Нет доступных ссылок");return;}
            new AlertDialog.Builder(this).setItems(lines.toArray(new String[0]),(d,i)->{
                url.setText(links.get(i));if(f.series){s.setText(""+Streams.season(eps.get(i)));e.setText(""+Streams.episode(eps.get(i)));}
            }).show();
        });
    }
    private void block(JSONObject doc,String url)throws Exception{
        String link=Feed.normalizeUrl(url);JSONArray a=Cloud.list(doc,"blocked");
        for(int i=0;i<a.length();i++)if(link.equals(a.getString(i)))return;
        a.put(link);
    }
    private void inbox(String page){
        final JSONObject[] result=new JSONObject[1];
        run(()->{result[0]=cloud.api().get("reports?pageSize=25"+(page.isEmpty()?"":"&pageToken="+Finder.encode(page)),cloud.session());return "Очередь редактора";},()->{
            layout("Модерация","Заявки пользователей");action(body,"Вернуться в редакцию",false,this::admin);
            JSONArray all=result[0].optJSONArray("documents");if(all==null||all.length()==0){note(body,"Нет новых сообщений");return;}
            for(int i=0;i<all.length();i++)review(all.optJSONObject(i));
            String next=result[0].optString("nextPageToken","");if(!next.isEmpty())action(body,"Следующие сообщения",false,()->inbox(next));
        });
    }
    private void review(JSONObject row){
        String path=row.optString("name","");
        try{
            JSONObject item=new JSONObject(CloudApi.raw(row));
            String link=Feed.normalizeUrl(item.getString("url")),id=Feed.id(item.getString("id"));
            Library.Film f=catalog.find(id);if(f==null||f.personal)throw new IllegalArgumentException();
            int s=item.optInt("season"),e=item.optInt("ep"),n=item.getInt("reason");
            String reason=new String[]{"Реакция или обзор","Трейлер","Не то видео","Звук","Качество","Предложено видео","Нет доступа"}[n];
            LinearLayout b=box(f.title,reason+(s>0?" · Сезон "+s+" · Серия "+e:"")+"\n"+link);
            action(b,"Проверить видео",false,()->open(link));
            if(n==5&&f.series==(s>0)){
                action(b,"Одобрить с русским звуком",true,()->confirm("Подтвердить RU?","Видео будет показано в общей подборке источников.",()->publish(doc->Cloud.link(doc,id,s,e,link,true),path)));
                action(b,"Одобрить без метки RU",false,()->confirm("Подтвердить видео?","Ссылка появится в каталоге.",()->publish(doc->Cloud.link(doc,id,s,e,link,false),path)));
            }
            action(b,"Скрыть источник у всех",false,()->confirm("Скрыть видео?","Изменение затронет все карточки с этим видео.",()->publish(doc->block(doc,link),path)));
            action(b,"Отклонить сообщение",false,()->dismiss(path));
        }catch(Exception invalid){action(body,"Отклонить некорректную заявку",false,()->dismiss(path));}
    }
    private void dismiss(String path){
        run(()->{CloudApi api=cloud.api();api.commit(cloud.session(),new JSONArray().put(api.removeReport(path)));return "Сообщение закрыто";},()->inbox(""));
    }
}
