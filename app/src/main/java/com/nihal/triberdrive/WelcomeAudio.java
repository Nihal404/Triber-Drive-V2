package com.nihal.triberdrive;

import android.app.Activity;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.widget.Toast;
import java.io.File;
import java.util.Locale;
import java.util.Set;

/** No background service or audio focus takeover. Owns only the startup announcement. */
final class WelcomeAudio {
    static final String[] PHRASES = {
        "Assalamualaikum, Captain Nihal. Systems ready. Passengers, please fasten your seat belts.",
        "Assalamualaikum, Captain Nihal. Welcome back. All systems ready for takeoff."
    };
    static final int CUSTOM = 3;
    private final Activity activity;
    private final SharedPreferences pref;
    private final Handler handler;
    private MediaPlayer player;
    private TextToSpeech tts;
    private int generation;
    WelcomeAudio(Activity a, SharedPreferences p, Handler h) { activity=a; pref=p; handler=h; if(!pref.contains("voice_enabled"))pref.edit().putBoolean("voice_enabled",pref.getInt("voice",0)>0).apply(); }
    File customFile() { return new File(activity.getFilesDir(), "welcome_audio"); }
    boolean enabled() { return pref.getBoolean("voice_enabled", pref.getInt("voice",0)>0); }
    int source() { return Math.max(1, Math.min(CUSTOM,pref.getInt("voice",1))); }
    int minutes() { return Math.max(0, Math.min(60,pref.getInt("voice_cooldown",10))); }
    private int boot() {
        if(Build.VERSION.SDK_INT>=24) {
            try { return Settings.Global.getInt(activity.getContentResolver(), Settings.Global.BOOT_COUNT, -1); }
            catch(Exception ignored){}
        }
        return -1;
    }
    long remaining() {
        long now=System.currentTimeMillis(), elapsed=SystemClock.elapsedRealtime();
        int b=boot(), previousBoot=pref.getInt("welcome_last_boot",-1);
        long previousWall=pref.getLong("welcome_last_wall",0);
        long previousElapsed=pref.getLong("welcome_last_elapsed",-1);
        // A head unit without a valid RTC can jump backwards on another boot.
        // Start a conservative cooldown at the new observed time instead of replaying.
        boolean sameBoot=b>=0&&b==previousBoot&&previousElapsed>=0&&elapsed>=previousElapsed;
        if(!sameBoot&&previousWall>now&&minutes()>0){
            mark(now,elapsed,b);
            return minutes()*60000L;
        }
        return WelcomeCooldown.remaining(now,elapsed,b,previousWall,previousElapsed,previousBoot,minutes());
    }
    private void mark(long wall,long elapsed,int boot) {
        // Synchronous only for a tiny, rare rate-limit record, to survive immediate power loss.
        pref.edit().putLong("welcome_last_wall",wall).putLong("welcome_last_elapsed",elapsed)
            .putInt("welcome_last_boot",boot).commit();
    }
    private void markPlayed(boolean preview) {
        if(!preview) mark(System.currentTimeMillis(),SystemClock.elapsedRealtime(),boot());
    }
    private AudioAttributes attributes() {
        return new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    }
    private void message(String text){if(!activity.isFinishing()&&!activity.isDestroyed())Toast.makeText(activity,text,Toast.LENGTH_SHORT).show();}
    void play(boolean preview) {
        if(!preview&&(!enabled()||remaining()>0))return;
        stop();
        final int token=generation, selected=source();
        if(selected==CUSTOM) {
            if(!customFile().isFile()){if(preview)message("Import a welcome audio file first.");return;}
            try{
                MediaPlayer p=new MediaPlayer();player=p;
                p.setAudioAttributes(attributes());
                p.setDataSource(customFile().getAbsolutePath());
                p.setOnPreparedListener(mp->{
                    if(token!=generation||player!=mp)return;
                    if(mp.getDuration()<=0||mp.getDuration()>30000){stop();message("Welcome audio must be 30 seconds or shorter.");return;}
                    try{mp.start();markPlayed(preview);}catch(Exception e){stop();message("Welcome audio unavailable.");}
                });
                p.setOnCompletionListener(mp->{if(player==mp)stop();});
                p.setOnErrorListener((mp,what,extra)->{if(player==mp){stop();if(preview)message("Cannot play this file.");}return true;});
                p.prepareAsync();
            }catch(Exception e){stop();if(preview)message("Cannot play this file.");}
            return;
        }
        tts=new TextToSpeech(activity,status->handler.post(()->{
            if(token!=generation||tts==null)return;
            if(status!=TextToSpeech.SUCCESS){stop();if(preview)message("Offline speech unavailable.");return;}
            try {
                boolean local=false;
                Set<Voice> voices=tts.getVoices();
                if(voices!=null)for(Voice voice:voices){
                    if(Locale.ENGLISH.getLanguage().equals(voice.getLocale().getLanguage())&&!voice.isNetworkConnectionRequired()
                        &&tts.setVoice(voice)==TextToSpeech.SUCCESS){local=true;break;}
                }
                if(!local){stop();if(preview)message("Install an offline English TTS voice.");return;}
                tts.setAudioAttributes(attributes());
                tts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener(){
                    @Override public void onStart(String id){}
                    @Override public void onDone(String id){handler.post(()->{if(token==generation)stop();});}
                    @Override public void onError(String id){handler.post(()->{if(token==generation){stop();if(preview)message("Offline speech playback failed.");}});}
                });
                if(tts.speak(PHRASES[selected-1],TextToSpeech.QUEUE_FLUSH,null,"triber-welcome")==TextToSpeech.SUCCESS)markPlayed(preview);
                else {stop();if(preview)message("Offline speech could not start.");}
            }catch(Exception e){stop();if(preview)message("Offline speech unavailable.");}
        }));
    }
    void stop(){
        generation++;
        if(player!=null){try{player.release();}catch(Exception ignored){}player=null;}
        if(tts!=null){try{tts.stop();tts.shutdown();}catch(Exception ignored){}tts=null;}
    }
}
