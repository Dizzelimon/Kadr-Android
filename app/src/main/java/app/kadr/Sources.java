package app.kadr;
import android.app.*;
import android.content.*;
import android.widget.*;
import java.util.*;
import java.net.URI;
import org.json.*;
import app.kadr.Library.Film;
import static app.kadr.V7.*;

/** Per-profile sources. Remote lists can only contain supported media, never WebView domains or executable code. */
final class Sources {
    static void providers(Activity a,Runnable after){
        SharedPreferences prefs=settings(a);
        EditText box=new EditText(a);
        box.setMinLines(4);
        box.setHint("https://example.org/videos.json");
        box.setText(prefs.getString(ProviderHub.KEY,""));
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle("Провайдеры видео")
            .setMessage("До четырёх HTTPS-адресов JSON, каждый с новой строки. При запуске видео провайдер получит указанные в адресе параметры {kp}, {imdb}, {type}, {season}, {ep}. Чтобы отключить, очистите список.")
            .setView(box).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            List<String> list;
            try{list=ProviderHub.addresses(box.getText().toString());}
            catch(IllegalArgumentException ex){box.setError("Проверьте адреса HTTPS и число строк");return;}
            prefs.edit().putString(ProviderHub.KEY,android.text.TextUtils.join("\n",list)).apply();
            dialog.dismiss();
            if(after!=null)after.run();
        });
    }
    static String key(Film f,int s,int e){return f.id+":"+s+":"+e;}
    static String saved(Activity a,Film f,int s,int e){
        SharedPreferences p=settings(a);
        String value=p.getString("manual7:"+key(f,s,e),p.getString("feed7:"+key(f,s,e),""));
        if(!value.isEmpty())return value;
        String pin=p.getString("pinned:copy:"+f.id+(s>0?":"+s+":"+e:""),"");
        return !pin.isEmpty()&&Rules.validate(pin)?pin:"";
    }
    static void play(Activity a,Film f,int s,int e,String url){
        
        if(!Rules.validate(url)){toast(a,"Источник не поддерживается");return;}
        if(a instanceof PlayerActivity)((PlayerActivity)a).attach(url);else WatchUi.launch(a,f,PlayPlan.pair(s,e),url);
    }
    static void edit(Activity a,Film f,int s,int e){
        EditText edit=new EditText(a);edit.setHint("https://…");edit.setSingleLine(true);edit.setText(saved(a,f,s,e));edit.setInputType(17);
        AlertDialog.Builder builder=new AlertDialog.Builder(a).setTitle(f.title+(s>0?" · "+s+"×"+e:"")).setMessage("Вставь HTTPS-ссылку на MP4, HLS или DASH. Для публикаций нужен открытый видеофайл.").setView(edit)
                .setPositiveButton("Смотреть",null).setNegativeButton("Назад",null)
                .setNeutralButton("Забыть",(d,k)->settings(a).edit().remove("manual7:"+key(f,s,e)).apply());
        AlertDialog dlg=builder.create();dlg.show();
        dlg.getButton(-1).setOnClickListener(v->{
            String url=edit.getText().toString().trim();
            if(!Rules.validate(url)){edit.setError("Нужна HTTPS-ссылка на поддерживаемую запись");return;}
            int code=PlayPlan.episodeTag(url);
            if(f.series&&code!=0&&code!=PlayPlan.pair(s,e)){edit.setError("В ссылке указана другая серия");return;}
            settings(a).edit().putString("manual7:"+key(f,s,e),url).apply();
            dlg.dismiss();play(a,f,s,e,url);
        });
    }
    static void manage(Activity a,Film f){
        SharedPreferences sp=settings(a);
        EditText field=new EditText(a);field.setSingleLine(true);field.setHint("https://…/sources.json");field.setInputType(17);field.setText(sp.getString("feed7address",""));
        AlertDialog d=new AlertDialog.Builder(a).setTitle("Список источников").setView(field)
            .setMessage("Введи адрес своего JSON-списка. «Кадр» проверит записи и заменит предыдущий список в этом профиле. Личные ссылки сохранятся. Подключай только доверенные списки.")
            .setPositiveButton("Обновить",null).setNegativeButton("Отмена",null)
            .setNeutralButton("Удалить список",(z,w)->replace(sp,"",Collections.emptyMap(),Collections.emptyMap())).create();
        d.show();d.getButton(-1).setOnClickListener(v->{
            
            String url=field.getText().toString().trim();
            try{URI u=new URI(url);if(!Offline.publicAddress(url)||!"https".equals(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||u.getPort()!=-1||url.length()>1500)throw new Exception();}
            catch(Exception err){field.setError("Укажи публичный адрес HTTPS");return;}
            v.setEnabled(false);field.setEnabled(false);
            io.execute(()->{
                try{
                    JSONArray links=SourceCatalog.read(new JSONObject(Finder.fetch(url,2000000)));
                    if(links.length()>5000||links.length()==0)throw new Exception();
                    Map<String,JSONArray> groups=new HashMap<>();Map<String,String> out=new HashMap<>();Map<String,Integer> scores=new HashMap<>();
                    for(int i=0;i<links.length();i++){
                        JSONObject l=links.getJSONObject(i);
                        String id=l.getString("id"),src=l.getString("url");int s=l.optInt("season",0),e=l.optInt("ep",0);
                        if(!id.matches("[A-Za-z0-9_-]{1,115}")||s<0||s>999||e<0||e>9999||(s==0)!=(e==0)||!Rules.validate(src))throw new Exception();
                        String k=id+":"+s+":"+e;
                        if(Program.promoUrl(src)||Trust.reject(l,"")||Program.extra(l.optString("title"))||
                            l.has("expiresAt")&&l.optLong("expiresAt",0)<=System.currentTimeMillis()/1000+5)continue;
                        groups.computeIfAbsent(k,unused->new JSONArray()).put(l);
                        int score=(l.optBoolean("ru")?10000:0)+Rules.studioScore(l.optString("studio"),sp.getString("studio",""));
                        if(!scores.containsKey(k)||score>scores.get(k)){out.put(k,src);scores.put(k,score);}
                    }
                    if(out.isEmpty())throw new Exception();
                    a.runOnUiThread(()->{
                        if(!alive(a)||!d.isShowing())return;
                        replace(sp,url,out,groups);d.dismiss();
                        toast(a,"Обновлено записей: "+out.size());
                        if(f!=null&&!f.series&&!saved(a,f,0,0).isEmpty())edit(a,f,0,0);
                    });
                }catch(Exception ex){a.runOnUiThread(()->{if(!alive(a))return;v.setEnabled(true);field.setEnabled(true);field.setError("Не удалось проверить список. Старые данные сохранены.");});}
            });
        });
    }
    static void replace(SharedPreferences p,String url,Map<String,String> map,Map<String,JSONArray> groups){
        SharedPreferences.Editor e=p.edit();for(String old:p.getAll().keySet())if(old.startsWith("feed7:")||old.startsWith("variants72:"))e.remove(old);
        for(Map.Entry<String,JSONArray> g:groups.entrySet())e.putString("variants72:"+g.getKey(),g.getValue().toString());
        for(Map.Entry<String,String> src:map.entrySet())e.putString("feed7:"+src.getKey(),src.getValue());
        e.putString("feed7address",url).apply();
    }
}
