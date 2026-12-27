package app.kadr;

import org.json.*;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;
import java.nio.charset.StandardCharsets;

/** Firebase Auth and Firestore REST transport. No administrative credentials or custom hosts. */
final class CloudApi {
    final String project,key,root,base;
    private static final String AUTH="https://identitytoolkit.googleapis.com/v1/accounts:";
    static final String REPO="https://github.com/Dizzelimon/Kadr-Android/releases";
    CloudApi(String project,String key){
        if(!project.matches("[a-z][a-z0-9-]{4,28}[a-z0-9]")||!key.matches("AIza[\\w-]{35}"))
            throw new IllegalArgumentException("Проверь Firebase Project ID и открытый API key");
        this.key=key;this.project=project;
        root="projects/"+project+"/databases/(default)/documents";
        base="https://firestore.googleapis.com/v1/"+root;
    }
    static final class Fault extends IOException {
        final int code;
        Fault(int c,String message){super(message);code=c;}
    }
    static String message(int code,String text){
        if(text.contains("EMAIL_EXISTS"))return "Такая почта уже зарегистрирована";
        if(text.contains("INVALID_LOGIN")||text.contains("INVALID_PASSWORD")||text.contains("EMAIL_NOT_FOUND"))return "Проверь почту и пароль";
        if(text.contains("INVALID_EMAIL"))return "Проверь адрес почты";
        if(text.contains("WEAK_PASSWORD"))return "Придумай более сложный пароль";
        if(text.contains("OPERATION_NOT_ALLOWED"))return "В Firebase выключен вход по почте";
        if(code==409||text.contains("FAILED_PRECONDITION"))return "Запись уже обновлена. Обнови данные и повтори";
        if(code==403)return "Нет доступа. Проверь права и подтверждение почты";
        if(code==401||text.contains("INVALID_REFRESH_TOKEN")||text.contains("TOKEN_EXPIRED"))return "Войди заново";
        if(code==429||text.contains("TOO_MANY"))return "Слишком много запросов. Повтори позже";
        return "Ошибка подключения к сервису ("+code+")";
    }
    static JSONObject http(String url,String token,String body,boolean form)throws Exception{
        HttpURLConnection h=(HttpURLConnection)new URL(url).openConnection();
        h.setConnectTimeout(8500);h.setReadTimeout(15000);h.setInstanceFollowRedirects(false);h.setUseCaches(false);
        h.setRequestProperty("Accept","application/json");
        if(!token.isEmpty())h.setRequestProperty("Authorization","Bearer "+token);
        try{
            if(body!=null){
                byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
                h.setDoOutput(true);h.setRequestMethod("POST");
                h.setRequestProperty("Content-Type",form?"application/x-www-form-urlencoded":"application/json; charset=utf-8");
                h.setFixedLengthStreamingMode(bytes.length);
                try(OutputStream s=h.getOutputStream()){s.write(bytes);}
            }
            int status=h.getResponseCode();
            if(status<200||status>=300){
                String raw="";
                try(InputStream s=h.getErrorStream()){if(s!=null)raw=new String(Library.readLimited(s,65536),"UTF-8");}catch(Exception ignored){}
                throw new Fault(status,message(status,raw));
            }
            try(InputStream s=h.getInputStream()){
                return new JSONObject(new String(Library.readLimited(s,3000000),"UTF-8"));
            }
        }finally{h.disconnect();}
    }
    JSONObject auth(String action,JSONObject input)throws Exception{return http(AUTH+action+"?key="+key,"",input.toString(),false);}
    JSONObject renew(String refresh)throws Exception{
        return http("https://securetoken.googleapis.com/v1/token?key="+key,"",
            "grant_type=refresh_token&refresh_token="+URLEncoder.encode(refresh,"UTF-8"),true);
    }
    JSONObject get(String path,String token)throws Exception{
        try{return http(base+"/"+path,token,null,false);}
        catch(Fault f){if(f.code==404){
            // Missing database is not a missing document.
            if(!path.matches("(admins|users|public)/[a-zA-Z0-9_-]+"))throw f;
            return null;
        }throw f;}
    }
    static String raw(JSONObject doc)throws Exception{
        return doc==null?"{}":doc.getJSONObject("fields").getJSONObject("payload").getString("stringValue");
    }
    static JSONObject str(String s)throws Exception{return new JSONObject().put("stringValue",s);}
    JSONObject update(String path,String raw,JSONObject previous)throws Exception{
        JSONObject fields=new JSONObject().put("payload",str(raw));
        JSONObject pre=previous==null?new JSONObject().put("exists",false):new JSONObject().put("updateTime",previous.getString("updateTime"));
        return new JSONObject().put("update",new JSONObject().put("name",root+"/"+path).put("fields",fields)).put("currentDocument",pre);
    }
    void commit(String token,JSONArray writes)throws Exception{
        http(base+":commit",token,new JSONObject().put("writes",writes).toString(),false);
    }
    static String digest(byte[] bytes)throws Exception{
        StringBuilder s=new StringBuilder();
        for(byte b:MessageDigest.getInstance("SHA-256").digest(bytes))s.append(String.format(Locale.ROOT,"%02x",b&255));
        return s.toString();
    }
    void report(String token,String uid,JSONObject item)throws Exception{
        String hash=digest((uid+"|"+item.getString("id")+"|"+item.getString("url")+"|"+item.optInt("season")+"|"+item.optInt("ep")).getBytes("UTF-8"));
        JSONObject request=update("reports/"+hash,item.toString(),null);
        request.getJSONObject("update").getJSONObject("fields").put("uid",str(uid));
        request.put("updateTransforms",new JSONArray().put(new JSONObject().put("fieldPath","at").put("setToServerValue","REQUEST_TIME")));
        commit(token,new JSONArray().put(request));
    }
    JSONObject removeReport(String path)throws Exception{
        if(!path.startsWith(root+"/reports/")||!path.substring((root+"/reports/").length()).matches("[0-9a-f]{64}"))throw new IllegalArgumentException();
        return new JSONObject().put("delete",path);
    }
    static String release()throws Exception{
        JSONObject info=http("https://api.github.com/repos/Dizzelimon/Kadr-Android/releases/latest","",null,false);
        String tag=info.getString("tag_name");if(!tag.matches("v\\d+\\.\\d+\\.\\d+"))throw new IOException();
        String[] v=tag.substring(1).split("\\.");
        int major=Integer.parseInt(v[0]);
        return major>7||major==7&&(Integer.parseInt(v[1])>0||Integer.parseInt(v[2])>0)?tag:"";
    }
}
