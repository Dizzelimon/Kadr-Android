package app.kadr;
import android.content.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;

final class Cloud {
    static final ExecutorService queue=Executors.newSingleThreadExecutor();
    final Context context;
    final SharedPreferences state;
    Cloud(Context c){context=c.getApplicationContext();state=Profiles.state(c);}
    static String explain(Exception x){
        if(x instanceof CloudApi.Fault||x instanceof IllegalArgumentException)return x.getMessage();
        return "Не удалось обновить данные. Проверь подключение и настройки проекта";
    }
    boolean configured(){return !state.getString("project","").isEmpty();}
    String uid(){return state.getString("uid","");}
    boolean active(){return !uid().isEmpty();}
    boolean admin(){return active()&&state.getBoolean("role",false);}
    CloudApi api(){return new CloudApi(state.getString("project",""),state.getString("api",""));}
    void configure(JSONObject input)throws Exception{
        if(active())throw new IllegalArgumentException("Сначала выйди из профиля");
        CloudApi api=new CloudApi(input.getString("projectId"),input.getString("apiKey"));
        JSONObject doc=api.get("public/feed","");
        String raw=CloudApi.raw(doc);
        new Feed(raw);
        state.edit().putString("project",api.project).putString("api",api.key).putString(Feed.KEY,raw)
            .putLong("checked",System.currentTimeMillis()).putBoolean("enabled",true).commit();
    }
    void auth(String email,String password,boolean register)throws Exception{
        if(active())throw new IllegalArgumentException("Профиль уже подключён");
        CloudApi api=api();
        JSONObject body=new JSONObject().put("email",email).put("password",password).put("returnSecureToken",true);
        JSONObject result=api.auth(register?"signUp":"signInWithPassword",body);
        String idToken=result.getString("idToken");
        JSONObject lookup=new JSONObject().put("idToken",idToken);
        JSONObject user=api.auth("lookup",lookup).getJSONArray("users").getJSONObject(0);
        if(!user.optBoolean("emailVerified")){
            api.auth("sendOobCode",lookup.put("requestType","VERIFY_EMAIL"));
            throw new IllegalArgumentException("Письмо отправлено. Подтверди адрес по ссылке из письма, затем нажми «Войти»");
        }
        String uid=result.getString("localId");
        if(!uid.matches("[A-Za-z0-9_-]{1,128}"))throw new IllegalArgumentException("Неверный ID профиля");
        boolean role=api.get("admins/"+uid,idToken)!=null;
        state.edit().putString("uid",uid).putString("mail",user.getString("email"))
            .putString("profile","."+api.project+"."+uid).putString("session",Vault.wrap(result.getString("refreshToken")))
            .putBoolean("role",role).putBoolean("sync",true).putBoolean("reports",false).remove("lastSync").commit();
    }
    void logout(){
        state.edit().remove("uid").remove("profile").remove("mail").remove("session").remove("role")
            .remove("sync").remove("lastSync").remove("reports").remove("syncError").commit();
    }
    String session()throws Exception{
        if(!active())throw new IllegalArgumentException("Сначала войди");
        JSONObject next=api().renew(Vault.unwrap(state.getString("session","")));
        if(!uid().equals(next.getString("user_id")))throw new IllegalArgumentException("Войди заново");
        state.edit().putString("session",Vault.wrap(next.getString("refresh_token"))).apply();
        return next.getString("id_token");
    }
    void importGuest()throws Exception{
        if(!active())throw new IllegalArgumentException("Сначала войди");
        SharedPreferences p=Profiles.prefs(context,"kadr-library"),w=Profiles.web(context);
        JSONObject now=Profiles.snapshot(p,w);
        JSONObject guest=Profiles.snapshot(context.getSharedPreferences("kadr-library",0),context.getSharedPreferences("streams",0));
        Profiles.apply(now,Profiles.merge(new JSONObject(),guest,now),p,w);
    }
    void sync()throws Exception{
        CloudApi api=api();String token=session();
        SharedPreferences p=Profiles.prefs(context,"kadr-library"),w=Profiles.web(context);
        JSONObject base=new JSONObject(p.getString("base6","{}"));
        String path="users/"+uid();
        for(int retry=0;retry<3;retry++){
            JSONObject before=api.get(path,token),there=new JSONObject(CloudApi.raw(before));
            JSONObject here=Profiles.snapshot(p,w);
            JSONObject next=Profiles.merge(base,here,there);
            String data=Profiles.canonical(next);
            if(data.getBytes("UTF-8").length>830000)throw new IllegalArgumentException("Библиотека слишком большая. Сохрани копию в JSON");
            try{
                if(before==null||!data.equals(Profiles.canonical(there)))
                    api.commit(token,new JSONArray().put(api.update(path,data,before)));
            }catch(CloudApi.Fault err){if(retry<2&&(err.code==409||err.code==400))continue;throw err;}
            JSONObject end=Profiles.snapshot(p,w);
            Profiles.apply(end,Profiles.merge(here,end,next),p,w);
            p.edit().putString("base6",data).apply();
            state.edit().putLong("lastSync",System.currentTimeMillis()).remove("syncError").apply();
            return;
        }
    }
    boolean refresh()throws Exception{
        String raw=CloudApi.raw(api().get("public/feed",""));
        new Feed(raw);
        boolean changed=!raw.equals(state.getString(Feed.KEY,""));
        state.edit().putString(Feed.KEY,raw).putLong("checked",System.currentTimeMillis()).remove("feedError").apply();
        return changed;
    }
    void auto(boolean leaving,Runnable complete){
        if(!configured())return;
        final String profile=Profiles.suffix(context);
        queue.execute(()->{
            if(!profile.equals(Profiles.suffix(context)))return;
            boolean changed=false;long now=System.currentTimeMillis();
            if(!leaving&&state.getBoolean("enabled",true)&&now-state.getLong("checked",0)>30*60000L)
                try{changed=refresh();}catch(Exception e){state.edit().putString("feedError",explain(e)).apply();}
            if(active()&&state.getBoolean("sync",false)&&(leaving||now-state.getLong("lastSync",0)>120000)){
                try{sync();changed=true;}catch(Exception e){state.edit().putString("syncError",explain(e)).apply();}
            }
            if(changed&&complete!=null)complete.run();
        });
    }
    void report(Library.Film film,Streams.Choice choice,int season,int ep,int reason)throws Exception{
        String link=Feed.canonical(choice);
        if(film.personal||link.isEmpty())throw new IllegalArgumentException("Личные ссылки остаются на телефоне");
        JSONObject item=new JSONObject().put("id",Feed.id(film.id)).put("season",season).put("ep",ep)
            .put("reason",reason).put("url",link);
        String token=session();
        api().report(token,uid(),item);
    }
    interface Edit{void change(JSONObject draft)throws Exception;}
    void publish(Edit action,String resolve)throws Exception{
        CloudApi api=api();String token=session();
        JSONObject doc=api.get("public/feed",token);
        JSONObject draft=new JSONObject(CloudApi.raw(doc));action.change(draft);
        draft.put("format",1).put("revision",draft.optLong("revision")+1);
        String raw=draft.toString();new Feed(raw);
        JSONArray changes=new JSONArray().put(api.update("public/feed",raw,doc));
        if(resolve!=null)changes.put(api.removeReport(resolve));
        api.commit(token,changes);
        state.edit().putString(Feed.KEY,raw).putLong("checked",System.currentTimeMillis()).apply();
    }
    static JSONArray list(JSONObject draft,String key)throws Exception{
        if(!draft.has(key))draft.put(key,new JSONArray());
        return draft.getJSONArray(key);
    }
    static void link(JSONObject draft,String id,int s,int ep,String url,boolean ru)throws Exception{
        String normalized=Feed.normalizeUrl(url);
        JSONArray links=list(draft,"links"),blocked=list(draft,"blocked");
        for(int i=blocked.length()-1;i>=0;i--)if(normalized.equals(blocked.optString(i)))blocked.remove(i);
        for(int i=links.length()-1;i>=0;i--){
            JSONObject old=links.getJSONObject(i);
            if(id.equals(old.optString("id"))&&s==old.optInt("season")&&ep==old.optInt("ep")&&normalized.equals(old.optString("url")))links.remove(i);
        }
        links.put(new JSONObject().put("id",id).put("season",s).put("ep",ep).put("url",normalized).put("ru",ru));
    }
}
