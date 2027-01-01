package com.nihal.triberdrive;

import android.app.*;
import android.content.*;
import android.media.*;
import android.media.session.*;
import android.net.Uri;
import android.os.*;
import android.widget.Toast;
import java.util.*;
import java.util.concurrent.*;
import static android.media.session.PlaybackState.*;

/** Local playback belongs to this foreground service. Activity and task lifetimes are independent. */
public final class DriveMusicService extends Service implements AudioManager.OnAudioFocusChangeListener {
    static final String CHANNEL="drive.music";
    static final int ID=82;
    private static DriveMusicService active; // Main looper only. Never retain the Activity.
    final DriveQueue queue=new DriveQueue();
    final Handler main=new Handler(Looper.getMainLooper());
    final ExecutorService loader=Executors.newSingleThreadExecutor();
    private final AudioAttributes attrs=new AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).setUsage(AudioAttributes.USAGE_MEDIA).build();
    private AudioManager audio;
    private AudioFocusRequest request;
    private MediaSession session;
    private MediaPlayer player;
    private ArrayList<String> tracks;
    private boolean prepared,playWhenReady,transientLoss,hasFocus,closed;
    private String song="Opening music…",artist="USB & local music";
    private int generation,state=STATE_NONE;
    PlaybackState snapshot;
    MediaMetadata tags;
    static DriveMusicService current(){return active==null||active.closed?null:active;}
    void control(int button){
        if(button==0){if(playWhenReady)pause(false);else play();}
        else advance(button<0,false,false);
    }
    void seek(long ms){commands.onSeekTo(ms);}
    private final Runnable idle=()->{if(state==STATE_PAUSED)finishPlayback();};
    private final Runnable timeout=()->{if(!prepared && !closed)failed();};
    private final MediaSession.Callback commands=new MediaSession.Callback(){
        @Override public void onPlay(){play();}
        @Override public void onPause(){pause(false);}
        @Override public void onStop(){finishPlayback();}
        @Override public void onSkipToNext(){advance(false,false,false);}
        @Override public void onSkipToPrevious(){advance(true,false,false);}
        @Override public void onSeekTo(long ms){
            if(!prepared)return;
            try{player.seekTo((int)Math.max(0,Math.min(ms,player.getDuration())));}
            catch(RuntimeException ignored){}
        }
    };

    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onCreate(){
        super.onCreate();
        audio=getSystemService(AudioManager.class);
        if(Build.VERSION.SDK_INT>=26){
            NotificationChannel c=new NotificationChannel(CHANNEL,"Music playback",NotificationManager.IMPORTANCE_LOW);
            c.setSound(null,null);
            getSystemService(NotificationManager.class).createNotificationChannel(c);
            request=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attrs).setOnAudioFocusChangeListener(this,main).build();
        }
        session=new MediaSession(this,"Drive Music");
        session.setCallback(commands,main);
        session.setSessionActivity(home());
        session.setPlaybackToLocal(attrs);
        session.setActive(true);
        active=this;
        registerReceiver(unplugged,new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
    }
    private final BroadcastReceiver unplugged=new BroadcastReceiver(){
        public void onReceive(Context c,Intent i){if(AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(i.getAction()))pause(false);}
    };
    @Override public int onStartCommand(Intent i,int flags,int startId){
        if(i==null||closed){stopSelf(startId);return START_NOT_STICKY;}
        String action=i.getAction();
        if("queue".equals(action)){
            ArrayList<String> items=i.getStringArrayListExtra("tracks");
            if(items==null||items.isEmpty()||items.size()>200){finishPlayback();return START_NOT_STICKY;}
            tracks=items;
            queue.setQueue(items.size(),Math.max(0,i.getIntExtra("index",0)));
            load();
        }else if(player==null){finishPlayback();}
        else if("stop".equals(action))finishPlayback();
        else if("toggle".equals(action)){if(playWhenReady)pause(false);else play();}
        else if("next".equals(action))advance(false,false,false);
        else if("prev".equals(action))advance(true,false,false);
        return START_NOT_STICKY;
    }
    private PendingIntent home(){
        return PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE);
    }
    private PendingIntent command(String action){
        return PendingIntent.getService(this,0,new Intent(this,DriveMusicService.class)
                .setAction(action),PendingIntent.FLAG_IMMUTABLE);
    }
    private Notification notification(){
        Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CHANNEL):new Notification.Builder(this);
        return b.setSmallIcon(android.R.drawable.ic_media_play).setContentTitle(song).setContentText(artist)
                .setShowWhen(false).setOnlyAlertOnce(true).setContentIntent(home()).setOngoing(playWhenReady)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .addAction(android.R.drawable.ic_media_previous,"Previous",command("prev"))
                .addAction(playWhenReady?android.R.drawable.ic_media_pause:android.R.drawable.ic_media_play,playWhenReady?"Pause":"Play",command("toggle"))
                .addAction(android.R.drawable.ic_media_next,"Next",command("next"))
                .addAction(android.R.drawable.ic_menu_close_clear_cancel,"Stop",command("stop"))
                .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0,1,2)).build();
    }
    private void publish(int next){
        if(closed)return;
        state=next;
        long position=0;
        if(prepared)try{position=player.getCurrentPosition();}catch(RuntimeException ignored){}
        snapshot=new PlaybackState.Builder().setActions(ACTION_PLAY|ACTION_PAUSE|ACTION_PLAY_PAUSE|
                ACTION_SKIP_TO_PREVIOUS|ACTION_SKIP_TO_NEXT|ACTION_STOP|(prepared?ACTION_SEEK_TO:0))
                .setState(next,position,next==STATE_PLAYING?1f:0f,SystemClock.elapsedRealtime()).build();
        session.setPlaybackState(snapshot);
        if(next==STATE_PAUSED){
            stopForeground(false);
            getSystemService(NotificationManager.class).notify(ID,notification());
            main.removeCallbacks(idle);main.postDelayed(idle,300000);
        }else startForeground(ID,notification());
        signal();
    }
    private void signal(){
        sendBroadcast(new Intent(CHANNEL).setPackage(getPackageName()));
    }
    private void metadata(){
        MediaMetadata.Builder b=new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,song)
                .putString(MediaMetadata.METADATA_KEY_ARTIST,artist);
        if(prepared)b.putLong(MediaMetadata.METADATA_KEY_DURATION,player.getDuration());
        tags=b.build();session.setMetadata(tags);
    }
    private void releaseTrack(){
        generation++;prepared=false;
        main.removeCallbacks(idle);main.removeCallbacks(timeout);
        if(player!=null){player.release();player=null;}
    }
    private void load(){
        if(closed)return;
        releaseTrack();
        playWhenReady=true;transientLoss=false;
        final int token=generation;
        final Uri uri=Uri.parse(tracks.get(queue.index()));
        song=DriveMusic.label(uri);artist="USB & local music";
        metadata();publish(STATE_BUFFERING);
        getSharedPreferences("drive_v2",0).edit().putInt("music_index",queue.index()).apply();
        main.postDelayed(timeout,18000);
        // File-provider I/O and tags can block for a slow USB drive.
        loader.execute(()->{
            String title=null,by=null;
            MediaMetadataRetriever info=new MediaMetadataRetriever();
            try{
                info.setDataSource(this,uri);
                title=info.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
                by=info.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);
            }catch(Exception ignored){}finally{try{info.release();}catch(Exception ignored){}}
            final String t=title,a=by;
            main.post(()->{
                if(closed||token!=generation)return;
                if(t!=null&&!t.trim().isEmpty())song=t.substring(0,Math.min(t.length(),160));
                if(a!=null&&!a.trim().isEmpty())artist=a.substring(0,Math.min(a.length(),100));
                if(prepared){metadata();publish(state);}
            });
        });
        try{
            MediaPlayer p=new MediaPlayer();player=p;
            p.setAudioAttributes(attrs);p.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK);
            p.setOnErrorListener((mp,what,extra)->{if(mp==player)failed();return true;});
            p.setOnCompletionListener(mp->{if(mp==player)advance(false,true,false);});
            p.setOnSeekCompleteListener(mp->{if(mp==player&&prepared)publish(state);});
            p.setOnPreparedListener(mp->{
                if(mp!=player||closed)return;
                main.removeCallbacks(timeout);
                prepared=true;metadata();
                if(playWhenReady)play();else publish(STATE_PAUSED);
            });
            p.setDataSource(this,uri);
            p.prepareAsync();
        }catch(Exception e){failed();}
    }
    private void failed(){
        releaseTrack();
        main.postDelayed(()->{if(!closed&&player==null)advance(false,true,true);},150);
    }
    private void advance(boolean back,boolean automatic,boolean failed){
        if(closed||tracks==null)return;
        if(queue.advance(back,automatic,failed)<0){
            if(failed)Toast.makeText(this,"Cannot play file. Reconnect USB or select audio again.",Toast.LENGTH_SHORT).show();
            finishPlayback();
        }else load();
    }
    void applyGain(){
        if(player!=null&&prepared)try{
            float level=QuickControls.playerGain(getSharedPreferences("drive_v2",0));
            player.setVolume(level,level);
        }catch(RuntimeException ignored){}
    }
    private void play(){
        if(closed)return;
        transientLoss=false;playWhenReady=true;
        if(!prepared)return;
        main.removeCallbacks(idle);
        try{
            if(!hasFocus){
                int result=Build.VERSION.SDK_INT>=26?audio.requestAudioFocus(request):
                        audio.requestAudioFocus(this,AudioManager.STREAM_MUSIC,AudioManager.AUDIOFOCUS_GAIN);
                hasFocus=result==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
                if(!hasFocus){pause(false);return;}
            }
            applyGain();player.start();publish(STATE_PLAYING);
        }catch(RuntimeException e){failed();}
    }
    private void abandon(){
        if(!hasFocus)return;
        hasFocus=false;
        if(Build.VERSION.SDK_INT>=26)audio.abandonAudioFocusRequest(request);
        else audio.abandonAudioFocus(this);
    }
    private void pause(boolean temporary){
        if(closed)return;
        transientLoss=temporary&&(playWhenReady||transientLoss);playWhenReady=false;
        if(!temporary)abandon();
        if(prepared){
            try{if(player.isPlaying())player.pause();}catch(RuntimeException ignored){}
            publish(STATE_PAUSED);
        }
    }
    @Override public void onAudioFocusChange(int change){
        if(change==AudioManager.AUDIOFOCUS_GAIN){if(transientLoss)play();}
        else pause(change!=AudioManager.AUDIOFOCUS_LOSS);
    }
    void finishPlayback(){
        if(closed)return;
        closed=true;releaseTrack();abandon();
        session.setActive(false);stopForeground(true);
        getSystemService(NotificationManager.class).cancel(ID);
        signal();stopSelf();
    }
    @Override public void onTaskRemoved(Intent root){
        // Metrolist PlaybackServiceLifetime policy, with stop-on-task-clear disabled.
        if(!playWhenReady && !transientLoss)main.postDelayed(idle,60000);
    }
    @Override public void onDestroy(){
        if(active==this)active=null;
        closed=true;main.removeCallbacksAndMessages(null);loader.shutdownNow();
        unregisterReceiver(unplugged);releaseTrack();abandon();session.release();
        getSystemService(NotificationManager.class).cancel(ID);
        super.onDestroy();
    }
}
