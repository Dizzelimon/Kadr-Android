package app.kadr;

import android.app.Activity;
import android.media.AudioAttributes;
import androidx.media3.exoplayer.ExoPlayer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.widget.Toast;
import java.util.Set;
import java.util.regex.Pattern;

/** User-initiated reading of Russian captions with an installed offline voice. */
final class Reader {
    private static final Pattern CYRILLIC=Pattern.compile("[А-Яа-яЁё]");
    private final Activity context;
    private TextToSpeech engine;
    private ExoPlayer muted;
    private int request,last=-1;
    private boolean ready;
    Reader(Activity owner){context=owner;}
    boolean enabled(){return engine!=null;}
    private void hint(String value){Toast.makeText(context,value,Toast.LENGTH_LONG).show();}
    void toggle(){
        if(enabled()){close();hint("Чтение выключено");return;}
        int token=++request;
        try {
            engine=new TextToSpeech(context.getApplicationContext(),status->
                context.getWindow().getDecorView().post(()->{
                    if(request!=token||engine==null||context.isDestroyed())return;
                    try{
                        if(status!=TextToSpeech.SUCCESS)throw new IllegalStateException();
                        Set<Voice> all=engine.getVoices();
                        Voice selected=null;
                        if(all!=null)for(Voice v:all){
                            if(v.isNetworkConnectionRequired()||!AudioChoice.russian(v.getLocale().getLanguage()))continue;
                            if(v.getFeatures()!=null&&v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))continue;
                            if(selected==null||v.getQuality()>selected.getQuality())selected=v;
                        }
                        if(selected==null||engine.setVoice(selected)!=TextToSpeech.SUCCESS)throw new IllegalStateException();
                        engine.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
                        ready=true;
                        hint("Чтение русских субтитров включено");
                    }catch(RuntimeException e){close();hint("Установи русский офлайн-голос в настройках синтеза речи Android");}
                }));
        }catch(RuntimeException error){close();hint("Синтез речи недоступен");}
    }
    void cue(ExoPlayer player,int start,int remaining,String words,float speed){
        if(!ready||last==start||player==null)return;
        clear();
        last=start;
        if(remaining<260||words.length()>600||!CYRILLIC.matcher(words).find())return;
        try{
            float rate=words.length()*1000f/(Math.max(500,remaining)*15f)*speed;
            engine.setSpeechRate(Math.max(.96f,Math.min(rate,1.85f)));
            if(engine.speak(words,TextToSpeech.QUEUE_FLUSH,null,"kadr"+start)!=TextToSpeech.SUCCESS){
                close();hint("Не удалось прочитать субтитры");return;
            }
            muted=player;
            muted.setVolume(.2f);
        }catch(RuntimeException e){close();}
    }
    void clear(){
        if(last>=0&&engine!=null)try{engine.stop();}catch(RuntimeException ignored){}
        if(muted!=null)try{muted.setVolume(1f);}catch(RuntimeException ignored){}
        last=-1;muted=null;
    }
    void close(){
        clear();request++;ready=false;
        if(engine!=null)try{engine.shutdown();}catch(RuntimeException ignored){}
        engine=null;
    }
}
