package com.nihal.triberdrive;

import android.app.Activity;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.widget.Toast;
import java.io.File;

/** One cue per intro. Never advance the recording while waiting for a usable output. */
final class WelcomeAudio {
    static final String[] PHRASES = {
        "Assalamualaikum, Captain Nihal. Systems ready. Passengers, please fasten your seat belts.",
        "Assalamualaikum, Captain Nihal. Welcome back. All systems ready for takeoff."
    };
    static final int CUSTOM = 3;
    private final Activity activity;
    private final SharedPreferences pref;
    private MediaPlayer player;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final AudioManager audio;
    private AudioFocusRequest focus;
    private AudioManager.OnAudioFocusChangeListener focusListener;
    private boolean started,preview;
    private int generation;
    private long deadline;
    private final Runnable retry=this::tryStart;
    int waitMs(){return Math.min(7000,Math.max(0,pref.getInt("intro_wait",IntroTiming.DEFAULT_WAIT)));}
    boolean due(){return enabled()&&remaining()==0;}
    void gain(){
        if(player!=null)try{
            float value=QuickControls.playerGain(pref);
            player.setVolume(value,value);
        }catch(RuntimeException ignored){}
    }
    private void later(){
        main.removeCallbacks(retry);
        if(SystemClock.uptimeMillis()<deadline)main.postDelayed(retry,200);
        else {stop();if(preview)message("Check media volume and the active audio output.");}
    }
    private void tryStart(){
        if(player==null||started)return;
        try{
            if(audio!=null){
                if(audio.getMode()==AudioManager.MODE_IN_CALL||audio.getMode()==AudioManager.MODE_IN_COMMUNICATION){
                    stop();return;
                }
                if((!audio.isVolumeFixed()&&(audio.getStreamVolume(AudioManager.STREAM_MUSIC)==0||
                        audio.isStreamMute(AudioManager.STREAM_MUSIC)))||QuickControls.playerGain(pref)<=0){
                    later();return;
                }
                int result=Build.VERSION.SDK_INT>=26?audio.requestAudioFocus(focus):
                    audio.requestAudioFocus(focusListener,AudioManager.STREAM_MUSIC,AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
                if(result!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){later();return;}
            }
            gain();
            player.start();started=true;
            main.removeCallbacks(retry);
        }catch(RuntimeException e){stop();message("Welcome audio unavailable.");}
    }
    WelcomeAudio(Activity a, SharedPreferences p) { activity=a; pref=p;audio=a.getSystemService(AudioManager.class); }
    File customFile() { return new File(activity.getFilesDir(), "welcome_audio"); }
    boolean running(){return player!=null;}
    boolean enabled() { return pref.getBoolean("voice_enabled", true); }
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
        // Avoid blocking ribbon frames on flash writes during startup.
        pref.edit().putLong("welcome_last_wall",wall).putLong("welcome_last_elapsed",elapsed)
            .putInt("welcome_last_boot",boot).apply();
    }
    private AudioAttributes attributes() {
        return new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    }
    private void message(String text){if(!activity.isFinishing()&&!activity.isDestroyed())Toast.makeText(activity,text,Toast.LENGTH_SHORT).show();}
    void play(boolean preview) {
        if(!preview&&!due())return;
        stop();
        this.preview=preview;
        final int token=generation, selected=source();
        focusListener=change->{
            if(token!=generation||player==null)return;
            if(change<0)stop();
        };
        if(selected==CUSTOM&&!customFile().isFile()){message("Import a welcome audio file first.");return;}
        try{
            MediaPlayer p=new MediaPlayer();
            player=p;
            p.setAudioAttributes(attributes());
            if(Build.VERSION.SDK_INT>=26)focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attributes()).setOnAudioFocusChangeListener(focusListener,main).build();
            if(selected==CUSTOM)p.setDataSource(customFile().getAbsolutePath());
            else {
                int id=selected==1?R.raw.welcome_seatbelts:R.raw.welcome_takeoff;
                try(android.content.res.AssetFileDescriptor fd=activity.getResources().openRawResourceFd(id)){
                    if(fd==null)throw new java.io.IOException("Missing recording");
                    p.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getLength());
                }
            }
            p.setOnPreparedListener(mp->{
                if(token!=generation||player!=mp)return;
                try{
                    if(mp.getDuration()<=0||mp.getDuration()>30000){stop();message("Check the welcome recording length.");return;}
                    deadline=SystemClock.uptimeMillis()+3000;
                    tryStart();
                }catch(RuntimeException e){stop();message("Welcome audio unavailable.");}
            });
            p.setOnCompletionListener(mp->{
                if(player!=mp||token!=generation)return;
                if(started&&!preview)mark(System.currentTimeMillis(),SystemClock.elapsedRealtime(),boot());
                stop();
            });
            p.setOnErrorListener((mp,what,extra)->{if(player==mp){stop();message("Cannot play welcome recording.");}return true;});
            p.prepareAsync();
        }catch(Exception e){stop();message("Could not open welcome recording.");}
    }
    void stop(){
        generation++;main.removeCallbacks(retry);
        if(audio!=null&&focusListener!=null)try{
            if(Build.VERSION.SDK_INT>=26){if(focus!=null)audio.abandonAudioFocusRequest(focus);}
            else audio.abandonAudioFocus(focusListener);
        }catch(RuntimeException ignored){}
        started=false;focus=null;focusListener=null;
        if(player!=null){try{player.release();}catch(RuntimeException ignored){}player=null;}
    }
}
