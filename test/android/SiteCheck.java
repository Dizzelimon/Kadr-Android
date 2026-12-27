package app.kadr;
import android.app.*;
import android.os.*;
import java.net.*;
import java.io.*;
public final class SiteCheck extends Instrumentation {
    public void onCreate(Bundle b){super.onCreate(b);start();}
    public void onStart(){
        Bundle out=new Bundle();
        for(String path:new String[]{"api/video/ee5e91ee90377d6029163fce6d3574ea/","play/embed/8826689d8ac37b03eefaa5cedcf7904a"}){
            try{
                HttpURLConnection con=(HttpURLConnection)new URL("https://rutube.ru/"+path).openConnection();
                con.setConnectTimeout(12000);con.setReadTimeout(12000);
                out.putString(path,"HTTP "+con.getResponseCode()+" "+con.getContentType());
                con.disconnect();
            }catch(Exception e){out.putString(path,e.toString());}
        }
        finish(Activity.RESULT_OK,out);
    }
}
