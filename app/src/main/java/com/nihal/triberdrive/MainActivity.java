package com.nihal.triberdrive;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.ComponentName;
import android.content.ClipData;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.*;
import android.location.*;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.util.AtomicFile;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

public final class MainActivity extends Activity implements LocationListener {
    private static final int LOC_REQUEST=501,FUEL_LOC_REQUEST=502,CSV_REQUEST=503,CURTAIN_PHOTO_REQUEST=504,WELCOME_AUDIO_REQUEST=505,BROWSE_FILE_REQUEST=506;
    private static final float W=DashboardGeometry.W,H=DashboardGeometry.H;
    private static final int BG=0xff080a0c,PANEL=0xc923292e,PANEL2=0xff242b31,BORDER=0xff626b73,WHITE=0xfffafafa,MUTED=0xffb8bfc5,DIM=0xff929da6,GOLD=0xffffc46a;
    private static final String METRO="com.metrolist.music",YOUTUBE="com.google.android.youtube",YTM="com.google.android.apps.youtube.music";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final ExecutorService network=Executors.newSingleThreadExecutor();
    private long lastDrawSecond=-1;
    private Dashboard root;private SharedPreferences pref;
    private AudioManager audio;private MediaSessionManager sessions;private MediaController controller;
    private LocationManager loc;private Location gps;
    private FuelStore fuelStore;private FuelStore.Entry lastFill;private FuelMath.Result mileage;
    private boolean visible,locationSubscribed,sessionRegistered,mediaAccess,playing,weatherBusy,previewing,pendingFuelForm;
    private String title="Connect your music",artist="Play audio in any app",sourceLabel="Media source";
    private PlaybackState playback;private long duration,positionAtUpdate,positionUpdateElapsed;private float playbackSpeed;
    private Bitmap albumArt;
    private QuickControls controls;
    private DriveMusic music;
    private boolean audioOnly,internal;
    private boolean systemPlaying(){
        try{return audio!=null && !welcome.running() && audio.isMusicActive();}
        catch(RuntimeException e){return false;}
    }
    // Some units hide other apps' sessions. Check the media output only while visible.
    private final Runnable playbackCheck=new Runnable(){
        @Override public void run(){
            if(!visible)return;
            if(!previewing&&curtain==null){
                boolean live=playback!=null&&playback.getState()==PlaybackState.STATE_PLAYING;
                if(!live){
                    boolean audible=systemPlaying();
                    if(audible&&!audioOnly)refreshSessions();
                    live=playback!=null&&playback.getState()==PlaybackState.STATE_PLAYING;
                    if(!live && audible!=audioOnly){
                        audioOnly=audible;
                        playing=audible;
                        if(!audible)rotation.frame(0,false);
                        scheduleDraw();refresh();
                    }
                }
            }
            handler.postDelayed(this,playing&&!audioOnly?3500:1000);
        }
    };
    private final DashboardPolicy.Rotation rotation = new DashboardPolicy.Rotation();
    private ComponentName preferredPlayer;
    private Ambient ambient;
    private Integer weatherTemp;private long weatherUpdated,lastWeatherAttempt;
    private View splash;private WelcomeAudio welcome;private static boolean firstLaunchShown;
    private final WakeGate wake=new WakeGate();
    private boolean watchingScreen;
    private final Runnable introTimeout=()->{if(previewing)stopStartup();};
    private boolean cuePending,cuePreview;
    private final Runnable startWelcome=()->{
        if(!cuePending)return;
        cuePending=false;
        if(visible&&interactive()&&!knownMoving())welcome.play(cuePreview);
    };
    private final Runnable videoCue=new Runnable(){
        @Override public void run(){
            if(!cuePending||!(splash instanceof VideoView))return;
            VideoView v=(VideoView)splash;
            try{
                int position=v.getCurrentPosition();
                if(position<IntroTiming.ARRIVE){handler.postDelayed(this,55);return;}
                int wait=welcome.waitMs();
                long extra=IntroTiming.extraHold(wait);
                if(extra>0){
                    v.pause();
                    handler.postDelayed(resumeVideo,extra);
                }
                handler.postDelayed(startWelcome,wait);
            }catch(RuntimeException e){stopStartup();}
        }
    };
    private final Runnable resumeVideo=()->{
        if(splash instanceof VideoView)try{((VideoView)splash).start();}catch(RuntimeException ignored){stopStartup();}
    };
    private final android.content.BroadcastReceiver screenEvents=new android.content.BroadcastReceiver(){
        @Override public void onReceive(Context context, Intent intent){
            if(Intent.ACTION_SCREEN_OFF.equals(intent.getAction())){
                wake.sleep();
                handler.removeCallbacks(startWelcome);
                stopStartup();cuePending=false;welcome.stop();
            }else if(Intent.ACTION_SCREEN_ON.equals(intent.getAction())){
                wake.interactive(SystemClock.elapsedRealtime());
                maybeStart();
            }
        }
    };
    private boolean interactive(){
        PowerManager pm=(PowerManager)getSystemService(POWER_SERVICE);
        return pm==null||pm.isInteractive();
    }
    private void maybeStart(){
        if(!visible||!interactive())return;
        long now=SystemClock.elapsedRealtime();
        wake.interactive(now);
        if(!wake.consume(now)||knownMoving()||curtain!=null||ambient!=null)return;
        boolean video=pref.getBoolean("startup_video",true);
        handler.removeCallbacks(startWelcome);
        if(video)showStartup(false,true);
        else if(welcome.due()){
            cuePending=true;cuePreview=false;
            handler.postDelayed(startWelcome,IntroTiming.ARRIVE+welcome.waitMs());
        }
    }
    private ImageView curtain;private boolean importingCurtain,importingAudio,curtainKeepAwake;
    private final Runnable drawTick=new Runnable(){@Override public void run(){
        if(!visible||curtain!=null||previewing||ambient!=null)return;
        if(playing){
            if(root!=null)root.vinyl.invalidate();long sec=SystemClock.elapsedRealtime()/1000;if(sec!=lastDrawSecond){lastDrawSecond=sec;if(root!=null)root.art.invalidate();}
            handler.postDelayed(this,pref.getBoolean("low_power",true)?50:33);
        }else{refresh();handler.postDelayed(this,locationSubscribed?5000:Math.max(1000,60000-System.currentTimeMillis()%60000));}
    }};
    private final MediaSessionManager.OnActiveSessionsChangedListener sessionListener=list->selectSession(list);
    private final MediaController.Callback mediaCallback=new MediaController.Callback(){
        @Override public void onMetadataChanged(MediaMetadata m){applyMetadata(m);}
        @Override public void onPlaybackStateChanged(PlaybackState s){applyPlayback(s);}
        @Override public void onSessionDestroyed(){bindController(null);refreshSessions();}
    };

    @Override protected void onCreate(Bundle b){
        super.onCreate(b);pref=getSharedPreferences("drive_v2",MODE_PRIVATE);welcome=new WelcomeAudio(this,pref);music=new DriveMusic(this,pref);
        audio=(AudioManager)getSystemService(AUDIO_SERVICE);sessions=(MediaSessionManager)getSystemService(MEDIA_SESSION_SERVICE);loc=(LocationManager)getSystemService(LOCATION_SERVICE);
        fuelStore=new FuelStore(this);controls=new QuickControls(this,pref,this::refresh);
        preferredPlayer=ComponentName.unflattenFromString(pref.getString("preferred_player",""));
        if(pref.contains("weather_temp")){weatherTemp=pref.getInt("weather_temp",0);weatherUpdated=pref.getLong("weather_time",0);}
        root=new Dashboard(this);setContentView(root);immersive();loadFuel();
        if(!firstLaunchShown){firstLaunchShown=true;wake.launch();}
        android.content.IntentFilter f=new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        try{
            if(Build.VERSION.SDK_INT>=33)registerReceiver(screenEvents,f,Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(screenEvents,f);
            watchingScreen=true;
        }catch(RuntimeException ignored){}
        if(!interactive())wake.sleep();
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
    }
    private void immersive(){getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);}
    @Override public void onWindowFocusChanged(boolean has){super.onWindowFocusChanged(has);if(has){immersive();maybeStart();}}
    @Override protected void onResume(){
        super.onResume();visible=true;
        wake.resume(SystemClock.elapsedRealtime(),SystemClock.uptimeMillis());
        controls.resume();subscribeLocation();maybeStart();music.resume();attachSessions();scheduleDraw();
        handler.removeCallbacks(playbackCheck);handler.post(playbackCheck);
        if(pendingFuelForm){pendingFuelForm=false;handler.post(()->fuelForm());}
    }
    @Override protected void onPause(){
        wake.pause(SystemClock.elapsedRealtime(),SystemClock.uptimeMillis());
        if(!interactive())wake.sleep();
        root.cancelQuick();visible=false;handler.removeCallbacks(playbackCheck);music.pause();handler.removeCallbacks(startWelcome);controls.pause();hideAmbient();
        handler.removeCallbacks(drawTick);detachSessions();unsubscribeLocation();stopStartup();
        hideCurtain();cuePending=false;welcome.stop();super.onPause();
    }
    @Override protected void onDestroy(){
        if(watchingScreen)unregisterReceiver(screenEvents);
        hideAmbient();handler.removeCallbacksAndMessages(null);detachSessions();unsubscribeLocation();
        stopStartup();hideCurtain();cuePending=false;welcome.stop();network.shutdown();io.execute(()->fuelStore.close());io.shutdown();super.onDestroy();
    }
    private void refresh(){if(ambient!=null){ambient.invalidate();return;}if(root!=null&&curtain==null&&!previewing&&!isFinishing()&&!isDestroyed()){root.invalidate();root.art.invalidate();root.vinyl.invalidate();}}
    private void scheduleDraw(){handler.removeCallbacks(drawTick);if(visible&&curtain==null&&!previewing&&ambient==null)handler.post(drawTick);}
    private void message(String s){if(!isFinishing())Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    private boolean tryOpen(Intent intent){
        try{startActivity(intent);return true;}catch(RuntimeException e){return false;}
    }
    private void open(Intent i){if(!tryOpen(i))message("Not supported by this head unit.");}
    private void settings(String action){
        if(knownMoving()){message("Change system settings while safely parked.");return;}
        if(tryOpen(new Intent(action)))return;
        if(!Settings.ACTION_SETTINGS.equals(action)&&tryOpen(new Intent(Settings.ACTION_SETTINGS))){
            message("Specific settings unavailable; opened system settings.");return;
        }
        message("System settings unavailable on this head unit.");
    }
    private boolean openPackage(String name){
        try{Intent i=getPackageManager().getLaunchIntentForPackage(name);return i!=null&&tryOpen(i);}
        catch(RuntimeException e){return false;}
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        boolean handled=super.dispatchKeyEvent(e);
        int key=e.getKeyCode();
        if(key==KeyEvent.KEYCODE_VOLUME_UP||key==KeyEvent.KEYCODE_VOLUME_DOWN||key==KeyEvent.KEYCODE_VOLUME_MUTE)controls.queueRefresh();
        return handled;
    }
    boolean greetingPlaying(){return welcome.running();}
    void refreshGreetingGain(){welcome.gain();}
    boolean adjustRemote(int direction){
        if(controller==null||internal||audioOnly||!playing)return false;
        MediaController.PlaybackInfo info=controller.getPlaybackInfo();
        if(info==null||info.getPlaybackType()!=MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE||
                info.getVolumeControl()==android.media.VolumeProvider.VOLUME_CONTROL_FIXED)return false;
        controller.adjustVolume(direction,AudioManager.FLAG_SHOW_UI);
        return true;
    }
    private void volume(int direction){controls.volume(direction);}
    private void mute(){volume(AudioManager.ADJUST_TOGGLE_MUTE);}
    private void maps(String destination){
        if(destination!=null&&!destination.trim().isEmpty()){
            Intent direct=new Intent(Intent.ACTION_VIEW,Uri.parse("google.navigation:q="+Uri.encode(destination)));direct.setPackage("com.google.android.apps.maps");
            if(tryOpen(direct)||tryOpen(new Intent(Intent.ACTION_VIEW,Uri.parse("geo:0,0?q="+Uri.encode(destination)))))return;
        }else if(openPackage("com.google.android.apps.maps")||tryOpen(new Intent(Intent.ACTION_VIEW,Uri.parse("geo:0,0"))))return;
        message("No compatible navigation app found. Install or select one from Apps.");
    }
    private void goHome(){
        // Android exposes a navigation query, not the user's private saved address.
        Intent home = new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=Home&mode=d"))
            .setPackage("com.google.android.apps.maps");
        if(!tryOpen(home) && !openPackage("com.google.android.apps.maps"))
            message("Install Google Maps and save Home in your Maps account.");
    }
    boolean knownMoving(){return freshGps(5000)&&gps.hasSpeed()&&gps.getSpeed()>1.4f;}
    private void youtube(){
        if(knownMoving()){message("YouTube is for parked use only.");return;}
        if(!openPackage(YOUTUBE))message("YouTube not installed or unavailable.");
    }
    private void files(){
        if(knownMoving()){message("Browse files only while safely parked.");return;}
        if(openPackage("com.google.android.documentsui")||openPackage("com.android.documentsui"))return;
        pickFile("*/*",BROWSE_FILE_REQUEST);
    }
    private void viewPickedFile(Uri uri){
        if(knownMoving()){message("Open files only while safely parked.");return;}
        try{
            if(!"content".equals(uri.getScheme())){message("Unsupported file location.");return;}
            String mime=getContentResolver().getType(uri);
            Intent view=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,mime==null?"*/*":mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            view.setClipData(ClipData.newRawUri("Selected file",uri));
            if(!tryOpen(view))message("No compatible app can open this file.");
        }catch(RuntimeException e){message("Cannot open the selected file.");}
    }
    private void phone(){
        if(knownMoving()){message("Open the dialer only while safely parked.");return;}
        if(tryOpen(new Intent(Intent.ACTION_DIAL,Uri.parse("tel:")))||tryOpen(new Intent(Intent.ACTION_DIAL)))return;
        new AlertDialog.Builder(this).setTitle("Phone").setMessage("No Android dialer was found. If the head unit has a vendor Bluetooth Phone app, select it from Apps.")
            .setNegativeButton("Close",null).setPositiveButton("Open Apps",(d,w)->apps()).show();
    }
    private void apps(){ showApps(false); }
    private void showApps(boolean pickPlayer){
        if(knownMoving()){message("Open apps while parked.");return;}
        new AppShelf(this,pref,pickPlayer,new AppShelf.Listener(){
            public void preferences(){launcherSettings();}
            public void open(ComponentName app){
                if(knownMoving())return;
                if(pickPlayer){
                    preferredPlayer=app;
                    pref.edit().putString("preferred_player",app.flattenToString()).apply();
                    refreshSessions();
                }
                launchComponent(app);
            }
        });
    }
    private void launchComponent(ComponentName app){
        if(knownMoving()){message("Open apps while parked.");return;}
        if(app.getPackageName().equals(YOUTUBE)){youtube();return;}
        if(!tryOpen(Intent.makeMainActivity(app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|
                Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)))message("App unavailable. Choose another app.");
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private void launcherSettings(){
        if(knownMoving()){message("Change launcher settings while parked.");return;}
        String[] options={"Display brightness","Media source & access","GPS speed permission","Weather consent & refresh","Low-power animation: "+(pref.getBoolean("low_power",true)?"ON":"OFF"),"Startup video & welcome","Screen curtain / screensaver","Phone screen mirroring","Choose default Home app","System settings","Volume controls"};
        new AlertDialog.Builder(this).setTitle("Triber Drive V2").setItems(options,(d,i)->{
            switch(i){case 0:controls.brightness();break;case 1:chooseSource();break;case 2:requestSpeed();break;case 3:weatherSettings();break;case 4:boolean low=!pref.getBoolean("low_power",true);pref.edit().putBoolean("low_power",low).apply();scheduleDraw();message("Low-power mode "+(low?"enabled":"disabled"));launcherSettings();break;case 5:startupSettings();break;case 6:curtainSettings();break;case 7:mirroringSettings();break;case 8:settings(Settings.ACTION_HOME_SETTINGS);break;case 9:settings(Settings.ACTION_SETTINGS);break;case 10:controls.volumeOptions();break;}
        }).setNegativeButton("Close",null).show();
    }
    private void mediaSettings(){
        if(knownMoving()){message("Grant media access while safely parked.");return;}
        new AlertDialog.Builder(this).setTitle("Media controls").setMessage("Basic playback keys work with the system's active player without notification access. Optional notification access enables live track information and seeking in compatible media sessions. Notification contents are not stored or transmitted.")
            .setNegativeButton("Cancel",null).setNeutralButton("Open player",(d,w)->openMusic()).setPositiveButton("Open settings",(d,w)->settings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)).show();
    }
    private void chooseSource(){
        if(knownMoving()){message("Choose your media source while safely parked.");return;}
        String[] choices={"Auto · follow active player","Choose installed player","Open music app","Media access & track details","Drive Music Lite · Metrolist & USB"};
        new AlertDialog.Builder(this).setTitle("Media source").setItems(choices,(d,i)->{
            switch(i){
                case 0: preferredPlayer=null;pref.edit().remove("preferred_player").apply();
                    refreshSessions();message("Following the active player");break;
                case 1: showApps(true);break;
                case 2: openMusic();break;
                case 3: mediaSettings();break;
                case 4: music.menu();break;
            }
        }).setNegativeButton("Close",null).show();
    }
    private String friendly(String pkg){
        if(pkg.equals(getPackageName()))return "Drive Music";
        if(pkg.startsWith(METRO))return "Metrolist";
        if(pkg.equals(YOUTUBE))return "YouTube";if(pkg.equals(YTM))return "YouTube Music";
        try{return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg,0)).toString();}catch(Exception e){return "Media";}
    }
    private void openMusic(){
        if(knownMoving()){message("Open the music app while parked.");return;}
        if(internal){music.menu();return;}
        if(preferredPlayer!=null){launchComponent(preferredPlayer);return;}
        if(controller!=null){
            String pkg=controller.getPackageName();
            if(pkg.equals(getPackageName())){music.menu();return;}
            if(pkg.equals(YOUTUBE)){youtube();return;}
            if(openPackage(pkg))return;
        }
        showApps(true);
    }
    private void attachSessions(){
        if(sessions==null){selectSession(null);return;}
        ComponentName listener=new ComponentName(this,SessionAccessService.class);
        try{sessions.addOnActiveSessionsChangedListener(sessionListener,listener,handler);sessionRegistered=true;mediaAccess=true;}catch(Exception e){sessionRegistered=false;mediaAccess=false;}
        refreshSessions();
    }
    private void detachSessions(){
        if(sessions!=null&&sessionRegistered){try{sessions.removeOnActiveSessionsChangedListener(sessionListener);}catch(Exception ignored){}sessionRegistered=false;}
        bindController(null);
    }
    void refreshSessions(){
        if(!visible)return;
        List<MediaController> list=null;
        try{
            if(sessions!=null)list=sessions.getActiveSessions(new ComponentName(this,SessionAccessService.class));
            mediaAccess=list!=null;
        }catch(RuntimeException e){mediaAccess=false;}
        selectSession(list);
    }
    private void selectSession(List<MediaController> list){
        if(!visible)return;
        MediaController pick=null;
        int best=-1;
        ArrayList<MediaController> available=new ArrayList<>();
        DriveMusicService local=DriveMusicService.current();
        if(music.remote()!=null)available.add(music.remote());
        if(list!=null)available.addAll(list);
        for(MediaController m:available){
            try{
                if(m==null||getPackageName().equals(m.getPackageName()))continue;
                PlaybackState state=m.getPlaybackState();
                int code=state==null?PlaybackState.STATE_NONE:state.getState();
                boolean active=code==PlaybackState.STATE_PLAYING;
                boolean preferred=preferredPlayer!=null && preferredPlayer.getPackageName().equals(m.getPackageName());
                int rank=DashboardPolicy.rank(active,preferred)*3+(code==PlaybackState.STATE_BUFFERING?2:code==PlaybackState.STATE_PAUSED?1:0);
                if(rank>best){best=rank;pick=m;}
            }catch(RuntimeException ignored){}
        }
        if(local!=null&&local.snapshot!=null){
            int code=local.snapshot.getState();
            if(code==PlaybackState.STATE_PLAYING||code==PlaybackState.STATE_BUFFERING||best<6){
                if(!internal)bindController(null);
                internal=true;sourceLabel="USB / local";
                applyMetadata(local.tags);
                applyPlayback(local.snapshot);
                return;
            }
        }
        if(controller!=null&&pick!=null&&controller.getSessionToken().equals(pick.getSessionToken())){
            try{applyPlayback(pick.getPlaybackState());}catch(RuntimeException ignored){}
            return;
        }
        bindController(pick);
    }
    private void bindController(MediaController m){
        if(controller!=null){try{controller.unregisterCallback(mediaCallback);}catch(Exception ignored){}}
        internal=false;rotation.frame(0,false);controller=m;playback=null;playing=false;audioOnly=false;duration=0;positionAtUpdate=0;albumArt=null;
        if(m==null){sourceLabel=preferredPlayer==null?"Media source":friendly(preferredPlayer.getPackageName());title=mediaAccess?"No active media":"Connect your music";artist=mediaAccess?"Play audio in any app":"Basic controls · enable live info in Media source";scheduleDraw();refresh();return;}
        try{sourceLabel=friendly(m.getPackageName());m.registerCallback(mediaCallback,handler);applyMetadata(m.getMetadata());applyPlayback(m.getPlaybackState());}catch(Exception e){bindController(null);}
    }
    private void applyMetadata(MediaMetadata m){
        String t=m==null?null:m.getString(MediaMetadata.METADATA_KEY_TITLE),a=m==null?null:m.getString(MediaMetadata.METADATA_KEY_ARTIST);
        title=t==null||t.isEmpty()?"Media":t;artist=a==null?"Media session":a;duration=m==null?0:Math.max(0,m.getLong(MediaMetadata.METADATA_KEY_DURATION));
        albumArt=null;
        if(m!=null){
            Bitmap raw=m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);if(raw==null)raw=m.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if(raw==null)raw=m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
            if(raw!=null){try{albumArt=Bitmap.createScaledBitmap(raw,160,160,true);}catch(Exception ignored){}}
        }refresh();
    }
    private void applyPlayback(PlaybackState s){
        playback=s;audioOnly=false;playing=s!=null&&s.getState()==PlaybackState.STATE_PLAYING;if(!playing)rotation.frame(0,false);positionAtUpdate=s==null?0:Math.max(0,s.getPosition());positionUpdateElapsed=s==null?0:s.getLastPositionUpdateTime();playbackSpeed=s==null?0:s.getPlaybackSpeed();scheduleDraw();refresh();
    }
    private long position(){if(audioOnly)return 0;long pos=positionAtUpdate;if(playing&&positionUpdateElapsed>0)pos+=Math.max(0,Math.round((SystemClock.elapsedRealtime()-positionUpdateElapsed)*playbackSpeed));return duration>0?Math.min(pos,duration):pos;}
    private void media(int command){
        if(internal&&!audioOnly&&DriveMusicService.current()!=null){
            DriveMusicService.current().control(command);return;
        }
        if(controller==null||audioOnly){sendBasicMediaKey(command);return;}
        try{
            long supported=playback==null?0:playback.getActions();
            long needed=command<0?PlaybackState.ACTION_SKIP_TO_PREVIOUS:command>0?PlaybackState.ACTION_SKIP_TO_NEXT:playing?PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY_PAUSE:PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PLAY_PAUSE;
            if(supported!=0&&(supported&needed)==0){message("This player does not expose that media action.");return;}
            MediaController.TransportControls c=controller.getTransportControls();
            if(command==0){if(playing)c.pause();else c.play();}else if(command<0)c.skipToPrevious();else c.skipToNext();
            message("Media command sent.");
        }catch(RuntimeException e){message("Media action unavailable.");}
    }
    private void sendBasicMediaKey(int command){
        if(audio==null){message("Media controls unavailable.");return;}
        int key=command==0?KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:command<0?KeyEvent.KEYCODE_MEDIA_PREVIOUS:KeyEvent.KEYCODE_MEDIA_NEXT;
        try{
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,key));
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key));
            message("Media key sent to the system player. Start compatible music if there is no response.");
        }catch(RuntimeException e){message("Media action unavailable. Open the music player.");}
    }
    private void seek(float f){
        if((!internal&&controller==null)||audioOnly||duration<=0){message("Seeking needs a compatible active session and optional media access.");return;}
        if(playback!=null&&playback.getActions()!=0&&(playback.getActions()&PlaybackState.ACTION_SEEK_TO)==0){message("Seeking is not supported by this player.");return;}
        try{long target=(long)(Math.max(0,Math.min(1,f))*duration);if(internal&&DriveMusicService.current()!=null)DriveMusicService.current().seek(target);else controller.getTransportControls().seekTo(target);message("Seek requested: "+time(target));}
        catch(RuntimeException e){message("Seeking not supported.");}
    }
    private void showSeekDialog(){
        if((!internal&&controller==null)||audioOnly||duration<=0){seek(0);return;}
        SeekBar slider=new SeekBar(this);slider.setMax(1000);slider.setProgress((int)Math.min(1000,Math.round(1000.0*position()/duration)));
        new AlertDialog.Builder(this).setTitle("Seek in current track").setView(slider).setNegativeButton("Cancel",null).setPositiveButton("Seek",(d,w)->seek(slider.getProgress()/1000f)).show();
    }

    private boolean hasGpsPermission(){return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED||checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED;}
    private void requestSpeed(){
        if(knownMoving()){message("GPS speed is approximate: "+speed()+" km/h");return;}
        if(!hasGpsPermission()){requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},LOC_REQUEST);return;}
        showGpsStatus();
    }
    private void showGpsStatus(){
        subscribeLocation();
        String status=loc==null?"No Android location service is available on this head unit.":!locationSubscribed?"No enabled location provider. Enable location in Android settings.":freshGps(6000)&&gps.hasSpeed()?"Approximate GPS speed: "+speed()+" km/h.":"Waiting for a fresh speed-capable location fix. Move to an open area when safe; network-only fixes may not include speed.";
        new AlertDialog.Builder(this).setTitle("GPS speed").setMessage(status).setNegativeButton("Close",null).setPositiveButton("Location settings",(d,w)->settings(Settings.ACTION_LOCATION_SOURCE_SETTINGS)).show();
    }
    private void subscribeLocation(){
        if(locationSubscribed||loc==null||!hasGpsPermission())return;
        try{if(loc.isProviderEnabled(LocationManager.GPS_PROVIDER)){loc.requestLocationUpdates(LocationManager.GPS_PROVIDER,2000,0,this);locationSubscribed=true;Location last=loc.getLastKnownLocation(LocationManager.GPS_PROVIDER);if(last!=null)gps=last;}}catch(Exception ignored){}
        if(!locationSubscribed)try{if(loc.isProviderEnabled(LocationManager.NETWORK_PROVIDER)){loc.requestLocationUpdates(LocationManager.NETWORK_PROVIDER,10000,10,this);locationSubscribed=true;Location last=loc.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);if(last!=null)gps=last;}}catch(Exception ignored){}
        maybeWeather(false);
    }
    private void unsubscribeLocation(){if(loc!=null&&locationSubscribed){try{loc.removeUpdates(this);}catch(Exception ignored){}}locationSubscribed=false;}
    @Override public void onRequestPermissionsResult(int req,String[] p,int[] results){
        super.onRequestPermissionsResult(req,p,results);
        if(req==QuickControls.REQUEST_BT){controls.permissionResult(visible);return;}
        if(visible&&(req==LOC_REQUEST||req==FUEL_LOC_REQUEST))subscribeLocation();
        if(req==LOC_REQUEST&&visible&&!knownMoving()){
            if(hasGpsPermission())showGpsStatus();
            else new AlertDialog.Builder(this).setTitle("GPS speed").setMessage("Location permission is not granted. Speed and location-based weather cannot be read. Fuel logging is still available without location.").setNegativeButton("Close",null).setPositiveButton("App settings",(d,w)->open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())))).show();
        }
        if(req==FUEL_LOC_REQUEST){if(visible)handler.post(()->fuelForm());else pendingFuelForm=true;}
    }
    @Override public void onLocationChanged(Location l){gps=l;if(curtain!=null&&knownMoving())hideCurtain();if(ambient!=null&&knownMoving())hideAmbient();if(previewing&&knownMoving()){stopStartup();cuePending=false;welcome.stop();}refresh();maybeWeather(false);}
    @Override public void onProviderEnabled(String p){if(visible){unsubscribeLocation();subscribeLocation();}}
    @Override public void onProviderDisabled(String p){gps=null;if(visible){unsubscribeLocation();subscribeLocation();}refresh();}
    @Override public void onStatusChanged(String p,int s,Bundle b){}
    private boolean freshGps(long ms){if(gps==null)return false;long age=(SystemClock.elapsedRealtimeNanos()-gps.getElapsedRealtimeNanos())/1000000;return age>=0&&age<=ms;}
    private String speed(){return freshGps(6000)&&gps.hasSpeed()?String.valueOf(Math.round(gps.getSpeed()*3.6f)):"—";}

    private void weatherSettings(){
        if(knownMoving()){message("Change weather settings while safely parked.");return;}
        String message=pref.getBoolean("weather_consent",false)?"Weather is enabled. Approximately rounded coordinates are sent to Open-Meteo only when the foreground cache needs refreshing.":"Enable weather? Approximate GPS coordinates (rounded to ~1 km) will be sent to Open-Meteo. Results are cached for 45 minutes. No background request.";
        new AlertDialog.Builder(this).setTitle("Weather").setMessage(message).setNegativeButton("Close",null).setNeutralButton("Disable",(d,w)->{pref.edit().putBoolean("weather_consent",false).remove("weather_temp").remove("weather_time").apply();weatherTemp=null;weatherUpdated=0;refresh();message("Weather disabled.");}).setPositiveButton("Enable / refresh",(d,w)->{pref.edit().putBoolean("weather_consent",true).apply();refresh();if(!hasGpsPermission()){requestSpeed();return;}subscribeLocation();if(!freshGps(120000)){message("Weather enabled; waiting for location.");return;}if(weatherBusy){message("Weather refresh already running.");return;}message("Refreshing weather…");maybeWeather(true);}).show();
    }
    private void maybeWeather(boolean force){
        if(!visible||curtain!=null||network.isShutdown()||!pref.getBoolean("weather_consent",false)||weatherBusy||!freshGps(120000))return;
        long now=System.currentTimeMillis();if(!force&&(now-weatherUpdated<45*60000L||now-lastWeatherAttempt<10*60000L))return;
        lastWeatherAttempt=now;weatherBusy=true;
        final double lat=Math.round(gps.getLatitude()*100)/100.0,lon=Math.round(gps.getLongitude()*100)/100.0;
        network.execute(()->{
            Integer temp=null;HttpURLConnection connection=null;
            try{
                URL url=new URL(String.format(Locale.US,"https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current=temperature_2m&temperature_unit=celsius",lat,lon));
                connection=(HttpURLConnection)url.openConnection();connection.setConnectTimeout(7000);connection.setReadTimeout(7000);connection.setInstanceFollowRedirects(false);
                try(InputStream in=connection.getInputStream();ByteArrayOutputStream buffer=new ByteArrayOutputStream()){
                    byte[] b=new byte[2048];int n;while((n=in.read(b))!=-1){buffer.write(b,0,n);if(buffer.size()>65536)throw new IOException("response too large");}
                    double value=new JSONObject(buffer.toString("UTF-8")).getJSONObject("current").getDouble("temperature_2m");if(value>=-100&&value<=100)temp=(int)Math.round(value);
                }
            }catch(Exception ignored){}finally{if(connection!=null)connection.disconnect();}
            final Integer result=temp;handler.post(()->{weatherBusy=false;if(result!=null&&pref.getBoolean("weather_consent",false)){weatherTemp=result;weatherUpdated=System.currentTimeMillis();pref.edit().putInt("weather_temp",result).putLong("weather_time",weatherUpdated).apply();if(force&&visible)message("Weather updated.");}else if(force&&visible&&pref.getBoolean("weather_consent",false))message("Weather unavailable. Check internet or try again later.");refresh();});
        });
    }
    private String weatherValue(){return weatherTemp==null||!pref.getBoolean("weather_consent",false)?"—":weatherTemp+"°";}
    private String weatherCaption(){if(!pref.getBoolean("weather_consent",false))return "Tap to enable weather";if(weatherTemp==null)return "Waiting for weather";return System.currentTimeMillis()-weatherUpdated>2*3600000L?"Weather · cached / stale":"Weather · Open-Meteo";}

    private void loadFuel(){if(io.isShutdown()||isDestroyed())return;io.execute(()->{try{FuelStore.Entry f=fuelStore.latest();FuelMath.Result m=fuelStore.mileage();handler.post(()->{lastFill=f;mileage=m;refresh();});}catch(Exception e){handler.post(()->message("Fuel history unavailable"));}});}
    private EditText numberField(LinearLayout box,String hint,String initial){
        EditText field=new EditText(this);field.setSingleLine(true);field.setHint(hint);field.setText(initial);field.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);box.addView(field,new LinearLayout.LayoutParams(-1,-2));return field;
    }
    private LinearLayout formBox(){LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(20),dp(8),dp(20),dp(8));return box;}
    private double read(EditText e){return Double.parseDouble(e.getText().toString().trim());}
    private String num(double d,int precision){return String.format(Locale.US,"%."+precision+"f",d);}
    private void fuelMenu(){if(knownMoving()){message("Fuel log can be edited while parked.");return;}new AlertDialog.Builder(this).setTitle("Fuel & mileage").setItems(new String[]{"Log new refill","Fuel history & mileage","Set reported fuel level","Export CSV to phone / share"},(d,i)->{switch(i){case 0:startFuel();break;case 1:history();break;case 2:manualGauge();break;case 3:export();break;}}).setNegativeButton("Close",null).show();}
    private void startFuel(){if(knownMoving()){message("Log fuel while parked.");return;}if(hasGpsPermission())subscribeLocation();fuelForm();}
    private void manualGauge(){
        if(knownMoving()){message("Edit fuel level while parked.");return;}
        LinearLayout b=formBox();EditText n=numberField(b,"Reported fuel level (0–100%)",pref.contains("fuel_percent")?String.valueOf(pref.getInt("fuel_percent",0)):"");
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Manual fuel level").setMessage("This does not read the vehicle sensor. The last manually entered value is labelled 'reported'.").setView(b).setNeutralButton("Clear",(d,w)->{pref.edit().remove("fuel_percent").apply();refresh();}).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create();
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w->{try{double a=read(n);if(a<0||a>100||Double.isNaN(a))throw new IllegalArgumentException();pref.edit().putInt("fuel_percent",(int)Math.round(a)).apply();refresh();dialog.dismiss();}catch(Exception e){n.setError("Enter 0 to 100");}}));dialog.show();
    }
    private void fuelForm(){
        if(isFinishing()||!visible||knownMoving())return;LinearLayout b=formBox();TextView info=new TextView(this);info.setText("Fill in the actual pump receipt and odometer. GPS coordinates are saved locally if a fresh fix is available. When no pump name is entered, the Android location-name service may use the network to look up a nearby address.");b.addView(info);
        EditText litres=numberField(b,"Fuel filled (litres)",""),rupees=numberField(b,"Amount paid (₹)",""),odo=numberField(b,"Current odometer (km)",lastFill==null?"":num(lastFill.odometer,1));
        EditText place=new EditText(this);place.setHint("Place / petrol pump name (optional)");place.setSingleLine(true);b.addView(place);TextView gpsHint=new TextView(this);gpsHint.setText(hasGpsPermission()?"GPS: will attach a recent fix on Save if available":"GPS: optional; enable location from the GPS tile before logging if desired.");b.addView(gpsHint);
        CheckBox full=new CheckBox(this);full.setText("Filled tank completely (full-to-full calculation)");b.addView(full);
        ScrollView scroll=new ScrollView(this);scroll.addView(b);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Log fuel refill").setView(scroll).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create();
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w->{
            FuelStore.Entry e=new FuelStore.Entry();try{e.litres=read(litres);e.rupees=read(rupees);e.odometer=read(odo);if(!FuelMath.valid(e.odometer,e.litres,e.rupees)||lastFill!=null&&e.odometer<lastFill.odometer)throw new IllegalArgumentException();}
            catch(Exception ex){odo.setError("Check values and use a nondecreasing odometer");return;}
            e.time=System.currentTimeMillis();e.full=full.isChecked();e.place=place.getText().toString().trim();
            if(freshGps(120000)&&gps.hasAccuracy()&&gps.getAccuracy()<=200){e.lat=gps.getLatitude();e.lon=gps.getLongitude();}
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            io.execute(()->{
                try{long id=fuelStore.insert(e);handler.post(()->{if(!isFinishing())dialog.dismiss();message(e.lat==null?"Fuel saved · GPS unavailable":"Fuel saved with GPS");if(e.full)pref.edit().putInt("fuel_percent",100).apply();loadFuel();});
                    if(e.lat!=null&&e.place.isEmpty()&&Geocoder.isPresent()&&!network.isShutdown())network.execute(()->{try{List<Address> list=new Geocoder(MainActivity.this,Locale.getDefault()).getFromLocation(e.lat,e.lon,1);if(list!=null&&!list.isEmpty()){String label=list.get(0).getAddressLine(0);if(label!=null&&!label.isEmpty()&&!io.isShutdown())io.execute(()->fuelStore.setPlace(id,label));}}catch(Exception ignored){}});
                }catch(Exception ex){handler.post(()->{dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);message("Save failed. Check odometer and values.");});}
            });
        }));dialog.show();
    }
    private String entryLine(FuelStore.Entry e){String date=new SimpleDateFormat("dd MMM yyyy, HH:mm",Locale.getDefault()).format(new Date(e.time));return date+" · "+num(e.litres,2)+" L · ₹"+num(e.rupees,0)+(e.full?" · Full":" · Partial");}
    private void history(){
        if(knownMoving()){message("View history while parked.");return;}
        if(io.isShutdown())return;
        io.execute(()->{
            final List<FuelStore.Entry> entries;
            final FuelMath.Result m;
            try{entries=fuelStore.recent(200);m=fuelStore.mileage();}
            catch(RuntimeException ex){handler.post(()->message("Fuel history unavailable"));return;}
            handler.post(()->{
            if(isFinishing()||!visible)return;
            String[] labels=new String[entries.size()];for(int i=0;i<labels.length;i++)labels[i]=entryLine(entries.get(i));
            String summary=m==null?"No mileage estimate yet. Mark two full tanks and log every refill in between.":num(m.kmPerLitre,1)+" km/L · "+num(m.distanceKm,1)+" km · "+num(m.litresConsumed,2)+" L consumed (full-to-full estimate) · ₹"+num(m.rupeesPerKm,2)+"/km";
            LinearLayout body=formBox();TextView titleView=new TextView(this);titleView.setText(summary+(labels.length==0?"\nNo refills logged yet.":""));titleView.setPadding(0,0,0,dp(12));body.addView(titleView);ListView list=new ListView(this);list.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,labels));if(labels.length>0)body.addView(list,new LinearLayout.LayoutParams(-1,dp(240)));AlertDialog dlg=new AlertDialog.Builder(this).setTitle("Fuel history (latest 200)").setView(body).setPositiveButton("Export all CSV",(d,w)->export()).setNeutralButton("Log fill",(d,w)->startFuel()).setNegativeButton("Close",null).create();list.setOnItemClickListener((parent,v,i,id)->{dlg.dismiss();entryDetail(entries.get(i));});dlg.show();
        });});
    }
    private void entryDetail(FuelStore.Entry e){
        String location=e.place==null||e.place.isEmpty()?"":e.place;
        if(e.lat!=null&&e.lon!=null)location+=(location.isEmpty()?"":"\n")+num(e.lat,6)+", "+num(e.lon,6);
        AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle("Refill details").setMessage(entryLine(e)+"\nOdometer: "+num(e.odometer,1)+" km\nLocation: "+(location.isEmpty()?"Not recorded":location))
            .setNegativeButton("Close",null).setNeutralButton("Delete",(d,w)->new AlertDialog.Builder(this).setTitle("Delete this refill?").setMessage("Mileage will be recalculated.").setNegativeButton("Cancel",null).setPositiveButton("Delete",(a,z)->io.execute(()->{fuelStore.delete(e.id);handler.post(()->{loadFuel();history();});})).show());
        if(e.lat!=null&&e.lon!=null)b.setPositiveButton("Map",(d,w)->open(new Intent(Intent.ACTION_VIEW,Uri.parse("geo:"+e.lat+","+e.lon+"?q="+e.lat+","+e.lon))));
        b.show();
    }
    private void export(){if(knownMoving()){message("Export only while parked.");return;}Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/csv").putExtra(Intent.EXTRA_TITLE,"Triber_Fuel_History.csv");try{startActivityForResult(i,CSV_REQUEST);}catch(Exception e){message("File export unavailable");}}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK||data==null)return;
        if(request==DriveMusic.PICK){music.picked(data);return;}
        if(data.getData()==null)return;Uri uri=data.getData();
        if(request==BROWSE_FILE_REQUEST){viewPickedFile(uri);return;}
        if(request==CURTAIN_PHOTO_REQUEST){importCurtainPhoto(uri);return;}
        if(request==WELCOME_AUDIO_REQUEST){importWelcomeAudio(uri);return;}
        if(request!=CSV_REQUEST)return;
        io.execute(()->{try(OutputStream stream=getContentResolver().openOutputStream(uri,"wt")){
            if(stream==null)throw new IOException("No output");try(Writer writer=new OutputStreamWriter(stream,StandardCharsets.UTF_8)){writer.write('\uFEFF');fuelStore.exportCsv(writer);}
            handler.post(()->{if(isFinishing())return;new AlertDialog.Builder(this).setTitle("Fuel history exported").setMessage("CSV saved to the location you selected. You can share it with your phone.").setNegativeButton("Done",null).setPositiveButton("Share CSV",(d,w)->{Intent share=new Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);share.setClipData(ClipData.newRawUri("Fuel history",uri));open(Intent.createChooser(share,"Share fuel history"));}).show();});
        }catch(Exception e){handler.post(()->message("CSV export failed"));}});
    }
    private void startupSettings(){
        boolean enabled=pref.getBoolean("startup_video",true);
        String[] opts={"Startup animation: "+(enabled?"ON":"OFF"),"Welcome voice settings","Preview silent animation","Test animation + welcome",
            "Animation mode · "+(pref.getBoolean("video_fallback",false)?"720p video":"Smooth ribbons")};
        new AlertDialog.Builder(this).setTitle("Startup experience").setItems(opts,(d,i)->{
            if(knownMoving()){message("Change startup settings while parked.");return;}
            if(i==0){pref.edit().putBoolean("startup_video",!enabled).apply();startupSettings();}
            else if(i==1)voiceSettings();
            else if(i==4){
                pref.edit().putBoolean("video_fallback",!pref.getBoolean("video_fallback",false)).apply();
                startupSettings();
            }else {showStartup(true,i==3);}
        }).setNegativeButton("Close",null).show();
    }
    private String voiceSourceName(){int n=welcome.source();return n==WelcomeAudio.CUSTOM?"Custom audio":(n==1?"Seat belts":"Welcome back");}
    private void voiceSettings(){
        final boolean enabled=welcome.enabled();
        final int minutes=welcome.minutes();
        String cooldown=minutes==0?"Off":minutes+" min";
        String[] options={"Welcome voice: "+(enabled?"ON":"OFF"),"Cooldown: "+cooldown,"Select voice: "+voiceSourceName(),
            "Import custom voice (audio file)","Preview voice now (manual)","Stop voice / close","Voice timing · "+waitName(welcome.waitMs())};
        new AlertDialog.Builder(this).setTitle("Welcome voice").setItems(options,(d,i)->{
            if(knownMoving()){message("Change voice settings while parked.");return;}
            switch(i){
                case 0:pref.edit().putBoolean("voice_enabled",!enabled).apply();if(enabled)welcome.stop();voiceSettings();break;
                case 1:chooseCooldown();break;
                case 2:chooseVoice();break;
                case 3:pickFile("audio/*",WELCOME_AUDIO_REQUEST);break;
                case 4:message("Starting voice preview…");welcome.play(true);break;
                case 5:cuePending=false;welcome.stop();message("Welcome audio stopped.");break;
                case 6:
                    int[] waits={0,1000,2000,3500,5000,7000};
                    String[] labels=new String[waits.length];int selected=0;
                    for(int j=0;j<waits.length;j++){
                        labels[j]=waitName(waits[j]);
                        if(waits[j]==welcome.waitMs())selected=j;
                    }
                    new AlertDialog.Builder(this).setTitle("Start voice while logo is visible")
                        .setSingleChoiceItems(labels,selected,(dlg,index)->{
                            pref.edit().putInt("intro_wait",waits[index]).apply();dlg.dismiss();voiceSettings();
                        }).setNegativeButton("Cancel",null).show();break;
            }
        }).setNegativeButton("Close",null).show();
    }
    private String waitName(int ms){
        return ms==0?"At logo":"Logo + "+(ms/1000f)+" s";
    }
    private void chooseCooldown(){
        int[] values={0,1,3,5,10,15,20,30,60};String[] labels=new String[values.length];int selected=-1;
        for(int i=0;i<values.length;i++){labels[i]=values[i]==0?"No cooldown":values[i]+" minutes";if(values[i]==welcome.minutes())selected=i;}
        new AlertDialog.Builder(this).setTitle("Minimum interval between automatic welcomes")
            .setSingleChoiceItems(labels,selected,(d,i)->{pref.edit().putInt("voice_cooldown",values[i]).apply();d.dismiss();voiceSettings();})
            .setNegativeButton("Cancel",null).show();
    }
    private void chooseVoice(){
        String[] choices={WelcomeAudio.PHRASES[0],WelcomeAudio.PHRASES[1],"Custom audio file"+(welcome.customFile().isFile()?" (ready)":" (not imported)")};
        new AlertDialog.Builder(this).setTitle("Select welcome audio").setSingleChoiceItems(choices,welcome.source()-1,(d,i)->{
            d.dismiss();
            if(i==2&&!welcome.customFile().isFile()){pickFile("audio/*",WELCOME_AUDIO_REQUEST);return;}
            welcome.stop();pref.edit().putInt("voice",i+1).apply();voiceSettings();
        }).setNegativeButton("Cancel",null).show();
    }
    private void pickFile(String mime,int request){
        if(knownMoving()){message("Choose files only when safely parked.");return;}
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime);
        try{startActivityForResult(i,request);}catch(Exception e){message("This head unit has no compatible file picker.");}
    }
    private void importWelcomeAudio(Uri uri){
        if(importingAudio||io.isShutdown()){message("An import is already running.");return;}
        importingAudio=true;
        io.execute(()->{
            File temp=null;boolean saved=false;
            try {
                temp=File.createTempFile("welcome_",".tmp",getFilesDir());
                try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(temp)){
                    if(in==null)throw new IOException("No file");
                    byte[] buf=new byte[8192];int n;long total=0;
                    while((n=in.read(buf))!=-1){total+=n;if(total>5L*1024*1024)throw new IOException("Too large");out.write(buf,0,n);}
                    if(total==0)throw new IOException("Empty file");
                }
                MediaMetadataRetriever retriever=new MediaMetadataRetriever();
                try{
                    retriever.setDataSource(temp.getAbsolutePath());
                    String audio= retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO);
                    long length=Long.parseLong(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                    if(!"yes".equalsIgnoreCase(audio)||length<=0||length>30000)throw new IOException("Not short audio");
                }finally{try{retriever.release();}catch(Exception ignored){}}
                if(!temp.renameTo(welcome.customFile()))throw new IOException("Could not replace audio");
                saved=true;
            }catch(Exception ignored){}finally{if(temp!=null&&temp.exists())temp.delete();}
            final boolean ok=saved;
            handler.post(()->{
                importingAudio=false;if(isFinishing()||isDestroyed())return;
                if(ok){welcome.stop();pref.edit().putInt("voice",WelcomeAudio.CUSTOM).apply();message("Custom voice saved. Enable welcome voice in settings to use it.");}
                else message("Import failed. Choose audio up to 5 MB and 30 seconds.");
            });
        });
    }
    private void showStartup(boolean preview,boolean sound){
        if(previewing||curtain!=null||root==null||!visible||knownMoving())return;
        handler.removeCallbacks(startWelcome);welcome.stop();
        cuePending=sound&&(preview||welcome.due());
        cuePreview=preview;
        int wait=cuePending?welcome.waitMs():0;
        long extra=IntroTiming.extraHold(wait);
        previewing=true;handler.removeCallbacks(drawTick);root.hideForIntro(true);
        if(!pref.getBoolean("video_fallback",false)){
            final RibbonIntro intro=new RibbonIntro(this,wait,startWelcome,()->{
                if(splash instanceof RibbonIntro)stopStartup();
            });
            splash=intro;
            intro.setOnClickListener(view->{handler.removeCallbacks(startWelcome);welcome.stop();stopStartup();});
            root.addView(intro,new FrameLayout.LayoutParams(-1,-1));
            handler.postDelayed(introTimeout,IntroTiming.DURATION+extra+1600);
            return;
        }
        final VideoView v=new VideoView(this);
        splash=v;
        v.setContentDescription("Startup animation. Tap to skip.");
        if(Build.VERSION.SDK_INT>=26)v.setAudioFocusRequest(AudioManager.AUDIOFOCUS_NONE);
        root.addView(v,new FrameLayout.LayoutParams(-1,-1));
        v.setOnCompletionListener(mp->{if(splash==v)stopStartup();});
        v.setOnErrorListener((mp,what,errorCode)->{if(splash==v){stopStartup();message("Startup animation unavailable.");}return true;});
        v.setOnClickListener(view->{handler.removeCallbacks(startWelcome);welcome.stop();stopStartup();});
        v.setOnTouchListener((view,e)->{if(e.getActionMasked()==MotionEvent.ACTION_UP)view.performClick();return true;});
        v.setOnPreparedListener(mp->{
            if(splash!=v)return;
            mp.setVolume(0,0);
            handler.removeCallbacks(introTimeout);
            handler.postDelayed(introTimeout,7500L+extra);
            if(cuePending)handler.postDelayed(videoCue,1500);
        });
        handler.postDelayed(introTimeout,9000L);
        try{
            v.setVideoURI(Uri.parse("android.resource://"+getPackageName()+"/"+R.raw.boot_animation));
            v.start();
        }catch(RuntimeException e){stopStartup();message("Startup video unavailable.");}
    }
    private void stopStartup(){
        handler.removeCallbacks(introTimeout);
        handler.removeCallbacks(videoCue);handler.removeCallbacks(resumeVideo);
        if(previewing){handler.removeCallbacks(startWelcome);cuePending=false;}
        if(splash==null&&!previewing)return;
        previewing=false;
        if(splash!=null){
            View old=splash;splash=null;
            try{if(old instanceof VideoView)((VideoView)old).stopPlayback();}catch(RuntimeException ignored){}
            root.removeView(old);
        }
        if(root!=null&&curtain==null)root.hideForIntro(false);
        scheduleDraw();refresh();
    }
    private File curtainPhoto(){return new File(getFilesDir(),"curtain_photo.jpg");}
    private void curtainSettings(){
        if(knownMoving()){message("Use screen curtain while safely parked.");return;}
        boolean photo=pref.getBoolean("curtain_photo_mode",false);
        String[] options={"Activate curtain now","Mode: "+(photo?"Custom photo":"Black screen"),"Choose photo from files",
            "Remove saved photo","How to use"};
        new AlertDialog.Builder(this).setTitle("Screen curtain / screensaver").setItems(options,(d,i)->{
            if(knownMoving()){message("Use screen curtain while safely parked.");return;}
            switch(i){
                case 0:showCurtain();break;
                case 1:new AlertDialog.Builder(this).setTitle("Curtain mode").setSingleChoiceItems(new String[]{"Black screen","Custom photo"},photo?1:0,(dlg,index)->{
                    dlg.dismiss();
                    if(index==1&&!curtainPhoto().isFile()){pickFile("image/*",CURTAIN_PHOTO_REQUEST);return;}
                    pref.edit().putBoolean("curtain_photo_mode",index==1).apply();curtainSettings();
                }).setNegativeButton("Cancel",null).show();break;
                case 2:pickFile("image/*",CURTAIN_PHOTO_REQUEST);break;
                case 3:if(importingCurtain){message("Wait for photo import.");break;}new AtomicFile(curtainPhoto()).delete();pref.edit().putBoolean("curtain_photo_mode",false).apply();message("Saved photo removed.");break;
                case 4:new AlertDialog.Builder(this).setTitle("Screen curtain").setMessage("While safely parked, long-press the clock or Display control, or activate here. Tap anywhere or press Back to restore the dashboard. Your music player keeps playing according to its own background playback support. This is an in-app screen, not system screen-off.").setPositiveButton("OK",null).show();break;
            }
        }).setNegativeButton("Close",null).show();
    }
    private void importCurtainPhoto(Uri uri){
        if(importingCurtain||io.isShutdown()){message("A photo import is already running.");return;}
        importingCurtain=true;
        io.execute(()->{
            Bitmap bitmap=null;boolean saved=false;AtomicFile target=new AtomicFile(curtainPhoto());FileOutputStream out=null;
            try{
                BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;
                try(InputStream in=getContentResolver().openInputStream(uri)){if(in==null)throw new IOException("No photo");BitmapFactory.decodeStream(in,null,opts);}
                if(opts.outWidth<=0||opts.outHeight<=0)throw new IOException("Invalid photo");
                int sample=1;while(Math.max(opts.outWidth,opts.outHeight)/sample>1280&&sample<65536)sample*=2;
                opts.inJustDecodeBounds=false;opts.inSampleSize=sample;opts.inPreferredConfig=Bitmap.Config.RGB_565;
                try(InputStream in=getContentResolver().openInputStream(uri)){if(in==null)throw new IOException("No photo");bitmap=BitmapFactory.decodeStream(in,null,opts);}
                if(bitmap==null)throw new IOException("Decode failed");
                if(Build.VERSION.SDK_INT>=24)try(InputStream in=getContentResolver().openInputStream(uri)){
                    if(in!=null){
                        android.media.ExifInterface exif=new android.media.ExifInterface(in);
                        int orientation=exif.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION,1);
                        Matrix m=new Matrix();
                        switch(orientation){case 2:m.setScale(-1,1);break;case 3:m.setRotate(180);break;case 4:m.setScale(1,-1);break;case 5:m.setRotate(90);m.postScale(-1,1);break;case 6:m.setRotate(90);break;case 7:m.setRotate(-90);m.postScale(-1,1);break;case 8:m.setRotate(-90);break;}
                        if(!m.isIdentity()){Bitmap rotated=Bitmap.createBitmap(bitmap,0,0,bitmap.getWidth(),bitmap.getHeight(),m,true);if(rotated!=bitmap){bitmap.recycle();bitmap=rotated;}}
                    }
                }catch(Exception ignored){}
                out=target.startWrite();if(!bitmap.compress(Bitmap.CompressFormat.JPEG,83,out))throw new IOException("Encode failed");
                target.finishWrite(out);out=null;saved=true;
            }catch(Exception|OutOfMemoryError e){if(out!=null)target.failWrite(out);}
            finally{if(bitmap!=null)bitmap.recycle();}
            final boolean ok=saved;
            handler.post(()->{importingCurtain=false;if(isFinishing()||isDestroyed())return;if(ok){pref.edit().putBoolean("curtain_photo_mode",true).apply();message("Photo saved. Long-press clock to activate.");}else message("Cannot import this photo.");});
        });
    }
    private void showAmbient(){
        if(knownMoving()){message("Use Ambient mode while parked.");return;}
        if(ambient!=null||curtain!=null||previewing||!visible)return;
        handler.removeCallbacks(drawTick);
        root.hideForIntro(true);
        ambient=new Ambient();
        root.addView(ambient,new FrameLayout.LayoutParams(-1,-1));
        ambient.run();
    }
    private void hideAmbient(){
        if(ambient==null)return;
        handler.removeCallbacks(ambient);
        root.removeView(ambient);
        ambient=null;
        root.hideForIntro(false);
        refresh();
        scheduleDraw();
    }
    private final class Ambient extends View implements Runnable {
        private final Paint brush=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        private final SimpleDateFormat clock=new SimpleDateFormat("HH:mm",Locale.getDefault());
        private final SimpleDateFormat date=new SimpleDateFormat("EEEE, d MMMM",Locale.getDefault());
        private final RectF sleeve=new RectF(840,524,1080,764);
        Ambient(){
            super(MainActivity.this);
            setContentDescription("Ambient mode. Tap to restore dashboard.");
            setKeepScreenOn(true);
            setFocusable(true);
            setOnClickListener(v->hideAmbient());
            brush.setTextAlign(Paint.Align.CENTER);
        }
        public void run(){
            if(ambient!=this||!visible)return;
            invalidate();
            handler.postDelayed(this,60000-System.currentTimeMillis()%60000);
        }
        private void line(Canvas canvas,String text,float baseline,float size,int color){
            brush.setTextSize(size);brush.setColor(color);
            canvas.drawText(root.art.fitted(text,size,1560,false),960,baseline,brush);
        }
        protected void onDraw(Canvas canvas){
            canvas.drawColor(Color.BLACK);
            float scale=Math.min(getWidth()/W,getHeight()/H);
            canvas.save();
            canvas.translate((getWidth()-W*scale)/2,(getHeight()-H*scale)/2);
            canvas.scale(scale,scale);
            Date now=new Date();
            boolean art=!audioOnly && albumArt!=null && !albumArt.isRecycled();
            canvas.translate(0,art?0:126);
            line(canvas,clock.format(now),372,234,WHITE);
            line(canvas,date.format(now),461,49,GOLD);
            if(art){brush.setColor(WHITE);canvas.drawBitmap(albumArt,null,sleeve,brush);}
            if(controller!=null||internal||audioOnly){
                line(canvas,audioOnly?"Music playing":title,art?854:602,52,WHITE);
                line(canvas,audioOnly?"":artist,art?918:670,36,MUTED);
            }
            canvas.restore();
        }
    }
    private void showCurtain(){
        if(knownMoving()){message("Use screen curtain only while safely parked.");return;}
        if(curtain!=null||root==null||!visible)return;
        stopStartup();handler.removeCallbacks(drawTick);root.hideForIntro(true);
        final ImageView cover=new ImageView(this);curtain=cover;
        cover.setBackgroundColor(Color.BLACK);cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
        cover.setContentDescription("Screen curtain. Tap to restore dashboard.");cover.setFocusable(true);
        cover.setOnClickListener(v->hideCurtain());
        curtainKeepAwake=(getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)!=0;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root.addView(cover,new FrameLayout.LayoutParams(-1,-1));
        if(pref.getBoolean("curtain_photo_mode",false)&&curtainPhoto().isFile()&&!io.isShutdown())io.execute(()->{
            BitmapFactory.Options o=new BitmapFactory.Options();o.inPreferredConfig=Bitmap.Config.RGB_565;
            Bitmap picture=null;try{picture=BitmapFactory.decodeFile(curtainPhoto().getAbsolutePath(),o);}catch(Exception|OutOfMemoryError ignored){}
            final Bitmap loaded=picture;
            handler.post(()->{if(curtain==cover&&loaded!=null)cover.setImageBitmap(loaded);else if(loaded!=null)loaded.recycle();});
        });
    }
    private void hideCurtain(){
        if(curtain==null)return;
        ImageView old=curtain;curtain=null;old.setImageDrawable(null);
        if(root!=null){root.removeView(old);if(!previewing)root.hideForIntro(false);}
        if(!curtainKeepAwake)getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        scheduleDraw();refresh();
    }
    @Override public void onBackPressed(){
        if(ambient!=null){hideAmbient();return;}if(curtain!=null){hideCurtain();return;}
        if(previewing){handler.removeCallbacks(startWelcome);stopStartup();cuePending=false;welcome.stop();return;}
        // On the Home dashboard Back must not tear down the task or a playback client.
        if(isTaskRoot()&&getIntent()!=null&&getIntent().hasCategory(Intent.CATEGORY_HOME))return;
        if(playing||DriveMusicService.current()!=null){moveTaskToBack(true);return;}
        super.onBackPressed();
    }
    private void mirroringSettings(){
        if(knownMoving()){message("Screen mirroring is for parked use only.");return;}
        String selected=pref.getString("mirror_name","Not selected");
        String[] options={"Open mirroring receiver: "+selected,"Choose installed receiver app","Connection help"};
        new AlertDialog.Builder(this).setTitle("Phone screen mirroring (parked)").setItems(options,(d,i)->{
            if(knownMoving()){message("Screen mirroring is for parked use only.");return;}
            if(i==0)launchMirror();else if(i==1)chooseMirror();
            else new AlertDialog.Builder(this).setTitle("Connect your phone").setMessage("Your head unit needs a compatible receiving app or built-in receiver. Choose that app, then open it. For a Galaxy phone, open Smart View and select the receiver if supported; follow the receiver's own network or USB connection instructions. Screen casting and protected video availability depend on the receiver and app. Do not watch video while driving.").setPositiveButton("OK",null).show();
        }).setNegativeButton("Close",null).show();
    }
    private boolean likelyMirror(ResolveInfo r){
        String name=(r.loadLabel(getPackageManager()).toString()+" "+r.activityInfo.packageName).toLowerCase(Locale.ROOT);
        for(String token:new String[]{"mirror","cast","miracast","zlink","tlink","carbit","autolink","easyconnection","airscreen","carletter","phonelink","carplay"})if(name.contains(token))return true;
        return false;
    }
    private void chooseMirror(){
        if(knownMoving())return;
        Intent q=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        ArrayList<ResolveInfo> all=new ArrayList<>();
        for(ResolveInfo r:getPackageManager().queryIntentActivities(q,0))if(!r.activityInfo.packageName.equals(getPackageName()))all.add(r);
        Collections.sort(all,(a,b)->{int preferred=Boolean.compare(likelyMirror(b),likelyMirror(a));return preferred!=0?preferred:a.loadLabel(getPackageManager()).toString().compareToIgnoreCase(b.loadLabel(getPackageManager()).toString());});
        if(all.isEmpty()){message("No launchable receiver apps found.");return;}
        String[] labels=new String[all.size()];for(int i=0;i<all.size();i++)labels[i]=all.get(i).loadLabel(getPackageManager()).toString()+(likelyMirror(all.get(i))?" (possible receiver)":"");
        new AlertDialog.Builder(this).setTitle("Select a compatible installed receiver").setItems(labels,(d,i)->{
            ResolveInfo r=all.get(i);ComponentName c=new ComponentName(r.activityInfo.packageName,r.activityInfo.name);
            pref.edit().putString("mirror_component",c.flattenToString()).putString("mirror_name",r.loadLabel(getPackageManager()).toString()).apply();mirroringSettings();
        }).setNegativeButton("Cancel",null).show();
    }
    private void launchMirror(){
        if(knownMoving())return;
        final ComponentName c=ComponentName.unflattenFromString(pref.getString("mirror_component",""));
        if(c==null){chooseMirror();return;}
        new AlertDialog.Builder(this).setTitle("Parked use only").setMessage("Confirm the car is safely parked before opening the receiver. The launcher cannot manage or enforce the receiver's playback after it opens.").setNegativeButton("Cancel",null).setPositiveButton("I'm parked",(d,w)->{
            if(knownMoving()){message("Screen mirroring is unavailable while moving.");return;}
            try{startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(c));}catch(Exception e){message("Receiver unavailable. Select another installed app.");}
        }).show();
    }
    private String time(long ms){long s=Math.max(0,ms/1000);return String.format(Locale.US,"%d:%02d",s/60,s%60);}
    /** Native touch targets over a cached, low-overhead Canvas dashboard. */
    private final class Dashboard extends FrameLayout {
        final Artwork art;final View vinyl;final ArrayList<Hotspot> spots=new ArrayList<>();
        Dashboard(Context ctx){super(ctx);setBackgroundColor(BG);art=new Artwork(ctx);addView(art,new LayoutParams(-1,-1));vinyl=new View(ctx){@Override protected void onDraw(Canvas c){super.onDraw(c);art.drawRecordLayer(c,getWidth(),getHeight());}};addView(vinyl,new LayoutParams(1,1));buildSpots();}
        private class Hotspot{View v;float x,y,w,h;Hotspot(View view,float a,float b,float c,float d){v=view;x=a;y=b;w=c;h=d;}}
        private void spot(float x,float y,float w,float h,String label,Runnable click){
            Button b=new Button(MainActivity.this);b.setText("");b.setContentDescription(label);android.graphics.drawable.StateListDrawable feedback=new android.graphics.drawable.StateListDrawable();feedback.addState(new int[]{android.R.attr.state_pressed},new android.graphics.drawable.ColorDrawable(0x22FFFFFF));feedback.addState(new int[]{},new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));b.setBackground(feedback);b.setStateListAnimator(null);b.setElevation(0);b.setPadding(0,0,0,0);b.setMinWidth(0);b.setMinHeight(0);b.setMinimumWidth(0);b.setMinimumHeight(0);b.setOnClickListener(v->runAction("clicked",label,click));spots.add(new Hotspot(b,x,y,w,h));addView(b,new LayoutParams(1,1));
        }
        private void runAction(String kind,String label,Runnable action){
            if(debugTouch)android.util.Log.d("TriberTouch",kind+" "+label);
            try{action.run();}catch(RuntimeException e){
                if(debugTouch)android.util.Log.w("TriberTouch","action failed "+label+" "+e.getClass().getSimpleName());
                message("Action unavailable: "+label);
            }
        }
        private void longClick(View view,String label,Runnable action){view.setOnLongClickListener(v->{runAction("long-clicked",label,action);return true;});}
        private float seekTapFraction=-1f;
        void hideForIntro(boolean hide){art.setVisibility(hide?INVISIBLE:VISIBLE);vinyl.setVisibility(hide?INVISIBLE:VISIBLE);for(Hotspot h:spots)h.v.setVisibility(hide?INVISIBLE:VISIBLE);}
        private void buildSpots(){
            spot(24,516,352,122,"GPS speed, enable location",()->requestSpeed());spot(396,516,352,122,"Weather settings",()->weatherSettings());
            spot(24,654,724,218,"Fuel and mileage options",()->fuelMenu());
            spot(398,672,161,48,"Log fuel refill",()->startFuel());spot(573,672,151,48,"Fuel history",()->history());
            spot(54,945,116,92,"Bluetooth",controls::toggleBluetooth);spot(190,945,116,92,"Wi-Fi",controls::toggleWifi);spot(326,945,116,92,"Brightness; long-press for screen curtain",controls::brightness);longClick(spots.get(spots.size()-1).v,"Brightness; long-press for screen curtain",()->showCurtain());spot(462,945,116,92,"Volume down",()->volume(AudioManager.ADJUST_LOWER));spot(598,945,116,92,"Volume up",()->volume(AudioManager.ADJUST_RAISE));
            spot(800,50,286,80,"Navigate home",()->goHome());
            spot(1140,50,540,80,"Clock and date; long-press for screen curtain",()->settings(Settings.ACTION_DATE_SETTINGS));longClick(spots.get(spots.size()-1).v,"Clock and date; long-press for screen curtain",()->showCurtain());
            spot(1712,50,160,80,"Ambient mode",()->showAmbient());
            spot(1550,196,302,66,"Drive Music Lite",music::menu);
            spot(800,198,278,62,"Choose media source",()->chooseSource());spot(950,460,110,110,"Previous track",()->media(-1));spot(1600,460,110,110,"Next track",()->media(1));
            spot(1273,710,114,80,"Play or pause",()->media(0));spot(1744,712,112,76,"Mute",()->mute());
            View progress=new View(MainActivity.this);progress.setContentDescription("Music timeline");progress.setFocusable(true);
            progress.setOnTouchListener((v,event)->{
                int action=event.getActionMasked();
                if(action==MotionEvent.ACTION_DOWN){v.setPressed(true);return true;}
                if(action==MotionEvent.ACTION_CANCEL){seekTapFraction=-1f;v.setPressed(false);return true;}
                if(action==MotionEvent.ACTION_UP){seekTapFraction=Math.max(0f,Math.min(1f,event.getX()/Math.max(1,v.getWidth())));v.setPressed(false);v.performClick();}
                return true;
            });
            progress.setOnClickListener(v->{final float fraction=seekTapFraction;seekTapFraction=-1f;runAction("clicked","Music timeline",()->{if(fraction>=0)seek(fraction);else showSeekDialog();});});
            spots.add(new Hotspot(progress,852,814,948,50));addView(progress,new LayoutParams(1,1));
            spot(792,928,190,106,"Maps",()->maps(null));spot(1009,928,190,106,"YouTube (parked)",()->youtube());spot(1226,928,190,106,"Apps",()->apps());longClick(spots.get(spots.size()-1).v,"Apps",()->launcherSettings());spot(1443,928,190,106,"Files",()->files());spot(1660,928,190,106,"Phone",()->phone());
        }

        private DashboardGeometry geometry;
        private final boolean debugTouch=(MainActivity.this.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0;
        private void measureExact(View view,int w,int h){
            view.measure(MeasureSpec.makeMeasureSpec(w,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(h,MeasureSpec.EXACTLY));
        }
        private void measureAt(View view,DashboardGeometry.Bounds p){measureExact(view,p.width(),p.height());}
        private void layoutAt(View view,DashboardGeometry.Bounds p){view.layout(p.left,p.top,p.right,p.bottom);}
        @Override protected void onMeasure(int widthSpec,int heightSpec){
            // Measure real pixel-size children during the measurement pass, before layout.
            // Never request new layout parameters from onSizeChanged: the first layout
            // could otherwise use the old 1 x 1 measurements.
            int width=MeasureSpec.getMode(widthSpec)==MeasureSpec.UNSPECIFIED?1920:MeasureSpec.getSize(widthSpec);
            int height=MeasureSpec.getMode(heightSpec)==MeasureSpec.UNSPECIFIED?1080:MeasureSpec.getSize(heightSpec);
            geometry=new DashboardGeometry(width,height);
            setMeasuredDimension(width,height);
            measureExact(art,width,height);
            measureAt(vinyl,geometry.recordBounds());
            for(Hotspot p:spots)measureAt(p.v,geometry.bounds(p.x,p.y,p.w,p.h));
            // Startup video and screen curtain are appended above the dashboard.
            for(int i=2+spots.size();i<getChildCount();i++)measureExact(getChildAt(i),width,height);
        }
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
            DashboardGeometry g=geometry;
            if(g==null||g.width!=r-l||g.height!=b-t)g=new DashboardGeometry(r-l,b-t);
            art.layout(0,0,g.width,g.height);
            layoutAt(vinyl,g.recordBounds());
            for(Hotspot p:spots)layoutAt(p.v,g.bounds(p.x,p.y,p.w,p.h));
            for(int i=2+spots.size();i<getChildCount();i++)getChildAt(i).layout(0,0,g.width,g.height);
            if(debugTouch&&changed)android.util.Log.d("TriberTouch","dashboard layout "+g.width+"x"+g.height+" hotspots="+spots.size());
        }
        private View captured;
        private boolean cancelled,held;
        private final Runnable longDisplay=()->{
            if(captured!=null&&!cancelled&&captured.isLongClickable()){
                held=captured.performLongClick();
                if(captured!=null)captured.setPressed(false);
            }
        };
        // Route a single tap in the quick-control strip. The status bar and
        // letterbox offsets use exactly the same transform as the painted buttons.
        private View quickTarget(MotionEvent event){
            if(geometry==null||geometry.scale<=0||previewing||curtain!=null||ambient!=null)return null;
            float x=(event.getX()-geometry.dx)/geometry.scale;
            float y=(event.getY()-geometry.dy)/geometry.scale;
            if(y<921||y>1056)return null;
            for(Hotspot h:spots){
                if(h.y!=945||h.x<326||!h.v.isShown())continue;
                if(x>=h.x-10&&x<h.x+h.w+10)return h.v;
            }
            return null;
        }
        @Override public boolean dispatchTouchEvent(MotionEvent event){
            int action=event.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){
                cancelQuick();
                captured=quickTarget(event);
                if(captured!=null){
                    held=false;cancelled=false;captured.setPressed(true);
                    if(captured.isLongClickable())postDelayed(longDisplay,750);
                    return true;
                }
            }else if(captured!=null){
                if(action==MotionEvent.ACTION_CANCEL){cancelQuick();return true;}
                if(event.getPointerCount()>1||quickTarget(event)!=captured){
                    cancelled=true;captured.setPressed(false);removeCallbacks(longDisplay);
                }
                if(action==MotionEvent.ACTION_UP){
                    View target=captured;
                    boolean click=!held&&!cancelled;
                    cancelQuick();
                    if(click)target.performClick();
                }
                return true;
            }
            return super.dispatchTouchEvent(event);
        }
        void cancelQuick(){
            removeCallbacks(longDisplay);
            if(captured!=null)captured.setPressed(false);
            captured=null;
        }
        @Override protected void dispatchDraw(Canvas canvas){
            super.dispatchDraw(canvas);
            if(controls.shadeAlpha>0)canvas.drawColor(controls.shadeAlpha<<24);
        }

    }
    private final class Artwork extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        private final Bitmap car=BitmapFactory.decodeResource(getResources(),R.drawable.triber);
        private final Typeface normal=Typeface.create("sans-serif",Typeface.NORMAL),bold=Typeface.create("sans-serif",Typeface.BOLD);
        private Canvas c;
        private Bitmap glass,disc;
        private final Path labelClip=new Path();
        private final RectF fullRect=new RectF(0,0,W,H),carRect=new RectF(110,126,662,494),discRect=new RectF(1148,333,1512,697),albumRect=new RectF(1265,450,1395,580);
        private final SimpleDateFormat clockFmt=new SimpleDateFormat("HH:mm",Locale.getDefault()),dateFmt=new SimpleDateFormat("EEE, d MMM",Locale.getDefault());
        private long clockMinute=-1,displayedSecond=-1,displayedDuration=-1;
        private String clockText="",dateText="",positionText="0:00",durationText="—";
        Artwork(Context ctx){super(ctx);setLayerType(View.LAYER_TYPE_NONE,null);makeGlass();makeDisc();labelClip.addCircle(1330,515,64,Path.Direction.CW);}
        private void rect(float x,float y,float w,float h,float r,int fill,int border){p.setStyle(Paint.Style.FILL);p.setColor(fill);if(fill!=0)c.drawRoundRect(x,y,x+w,y+h,r,r,p);if(border!=0){p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.6f);p.setColor(border);c.drawRoundRect(x,y,x+w,y+h,r,r,p);p.setStyle(Paint.Style.FILL);}}
        private void txt(String s,float x,float y,float size,int color,boolean strong,Paint.Align align){p.setTypeface(strong?bold:normal);p.setTextSize(size);p.setStyle(Paint.Style.FILL);p.setColor(color);p.setTextAlign(align);c.drawText(s,x,y-(p.ascent()+p.descent())/2,p);}
        private void txt(String s,float x,float y,float size,int color,boolean strong){txt(s,x,y,size,color,strong,Paint.Align.LEFT);}
        private void center(String s,float x,float y,float size,int color,boolean bold){txt(s,x,y,size,color,bold,Paint.Align.CENTER);}
        private String trim(String s,int count){return s.length()>count?s.substring(0,count-1)+"…":s;}
        private void circle(float x,float y,float radius,int fill,int stroke,float width){p.setStyle(Paint.Style.FILL);p.setColor(fill);if(fill!=0)c.drawCircle(x,y,radius,p);if(stroke!=0){p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(width);p.setColor(stroke);c.drawCircle(x,y,radius,p);p.setStyle(Paint.Style.FILL);}}
        private void path(int color,float width,boolean close,boolean fill,float... xy){Path path=new Path();path.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);if(close)path.close();p.setColor(color);p.setStrokeWidth(width);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);p.setStyle(fill?Paint.Style.FILL:Paint.Style.STROKE);c.drawPath(path,p);p.setStyle(Paint.Style.FILL);}
        private void icon(String type,float x,float y,float size,int col){
            c.save();c.translate(x,y);c.scale(size/24,size/24);p.setStrokeWidth(1.65f);
            switch(type){
                case "home":path(col,1.65f,false,false,3,11,12,3,21,11);path(col,1.65f,false,false,5,10,5,21,10,21,10,15,14,15,14,21,19,21,19,10);break;
                case "play":path(col,1.5f,true,true,8,4,20,12,8,20);break;
                case "pause":path(col,4,false,false,8,5,8,19);path(col,4,false,false,16,5,16,19);break;
                case "prev":path(col,1,true,true,17,5,7,12,17,19);path(col,1.8f,false,false,5,5,5,19);break;
                case "next":path(col,1,true,true,7,5,17,12,7,19);path(col,1.8f,false,false,19,5,19,19);break;
                case "apps":for(int i=0;i<3;i++)for(int j=0;j<3;j++)circle(5+i*7,5+j*7,1.5f,col,0,1);break;
                case "bt":path(col,1.65f,false,false,7,6,17,16,12,21,12,3,17,8,7,18);break;
                case "wifi":p.setColor(col);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.7f);for(int r=5;r<=15;r+=5)c.drawArc(12-r,18-r,12+r,18+r,225,90,false,p);p.setStyle(Paint.Style.FILL);circle(12,19,1.4f,col,0,1);break;
                case "sun":circle(12,12,4,0,col,1.65f);for(int i=0;i<8;i++){double a=i*Math.PI/4;path(col,1.6f,false,false,12+7*(float)Math.cos(a),12+7*(float)Math.sin(a),12+10*(float)Math.cos(a),12+10*(float)Math.sin(a));}break;
                case "vol":case "minus":case "plus":case "mute":path(col,1.65f,true,false,3,9,7,9,12,5,12,19,7,15,3,15);if(type.equals("mute")){path(col,1.65f,false,false,16,9,22,15);path(col,1.65f,false,false,22,9,16,15);}else{path(col,1.65f,false,false,16,12,22,12);if(type.equals("plus"))path(col,1.65f,false,false,19,9,19,15);}break;
                case "pin":path(col,1.6f,true,false,12,22,5,13,5,7,9,3,15,3,19,7,19,13);circle(12,9,3,0,col,1.5f);break;
                case "youtube":rect(2,5,20,14,3,0,col);path(col,1,true,true,10,9,16,12,10,15);break;
                case "files":path(col,1.65f,true,false,2,6,9,6,11,9,22,9,22,20,2,20);break;
                case "phone":path(col,1.6f,true,false,6,3,3,6,5,12,12,19,18,21,21,18,16,14,13,16,8,11,10,8);break;
                case "fuel":path(col,1.5f,true,false,4,3,14,3,14,21,4,21);path(col,1.5f,false,false,2,21,16,21);path(col,1.5f,true,false,6,6,12,6,12,11,6,11);path(col,1.5f,false,false,14,14,17,14,17,18,19,20,21,18,21,8,18,5);break;
                case "speed":p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.65f);p.setColor(col);c.drawArc(3,4,21,22,180,180,false,p);p.setStyle(Paint.Style.FILL);path(col,1.65f,false,false,3,13,3,19,21,19,21,13);path(col,1.65f,false,false,12,15,17,10);break;
                case "cloud":circle(9,12,5,0,col,1.5f);circle(15,13,6,0,col,1.5f);path(col,1.5f,false,false,4,18,20,18);break;
                case "music":path(col,1.8f,false,false,8,17,8,5,20,3,20,15);circle(5.5f,18,3,col,0,1);circle(17.5f,16,3,col,0,1);break;
            }
            c.restore();
        }
        // The glass effect is precomposed once at 960x540 (about 2 MiB).
        // No real-time blur, wallpaper capture, shaders allocated per frame, or WebView.
        private void makeGlass(){
            try{glass=Bitmap.createBitmap(960,540,Bitmap.Config.ARGB_8888);c=new Canvas(glass);c.scale(.5f,.5f);c.drawColor(BG);
                p.setStyle(Paint.Style.FILL);p.setShader(new LinearGradient(0,0,W,H,new int[]{0xff202d36,0xff10151b,0xff35291d},null,Shader.TileMode.CLAMP));c.drawRect(0,0,W,H,p);p.setShader(null);
                p.setShader(new RadialGradient(600,80,750,new int[]{0xff514534,0x00302818},null,Shader.TileMode.CLAMP));c.drawRect(0,0,W,H,p);p.setShader(null);
                rect(24,24,724,474,26,PANEL,BORDER);rect(24,516,352,122,26,PANEL,BORDER);rect(396,516,352,122,26,PANEL,BORDER);rect(24,654,724,218,26,PANEL,BORDER);rect(24,889,724,167,26,PANEL,BORDER);
                rect(768,24,1128,132,26,PANEL,BORDER);rect(768,174,1128,706,26,PANEL,BORDER);rect(768,906,1128,150,26,PANEL,BORDER);
            }catch(OutOfMemoryError e){glass=null;}finally{c=null;p.setShader(null);}
        }
        private void makeDisc(){
            try{disc=Bitmap.createBitmap(368,368,Bitmap.Config.ARGB_8888);c=new Canvas(disc);circle(184,184,182,0xff080b0e,0xff72787c,2);p.setStyle(Paint.Style.FILL);p.setShader(new LinearGradient(0,0,368,368,new int[]{0xff090b0e,0xff343b40,0xff0b0d0e,0xff272e33},null,Shader.TileMode.CLAMP));c.drawCircle(184,184,179,p);p.setShader(null);for(int r=174;r>64;r-=4)circle(184,184,r,0,r%3==0?0xff4a5055:0xff292f32,1.2f);circle(184,184,66,0xffbc8749,0xffffdca1,2);}
            catch(OutOfMemoryError e){disc=null;}finally{c=null;p.setShader(null);}
        }
        private void quick(float x,String ic,String label,boolean highlighted){rect(x,945,116,92,18,highlighted?0xffffd84e:PANEL2,highlighted?0xffffe480:BORDER);icon(ic,x+38,958,40,highlighted?BG:MUTED);center(label,x+58,1018,19,highlighted?BG:MUTED,false);}
        private void dock(float x,String ic,String label,boolean highlighted){rect(x,928,190,106,20,highlighted?0xff393027:PANEL2,highlighted?0xffa47f43:BORDER);icon(ic,x+74,942,42,highlighted?GOLD:WHITE);center(label,x+95,1011,24,highlighted?GOLD:WHITE,false);}
        private void line(float x,float y,float x2,float y2){p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.7f);p.setColor(0xff747c82);c.drawLine(x,y,x2,y2,p);p.setStyle(Paint.Style.FILL);}
        private String fitted(String value,float size,float width,boolean strong){p.setTypeface(strong?bold:normal);p.setTextSize(size);if(p.measureText(value)<=width)return value;int end=p.breakText(value,true,width-p.measureText("…"),null);return value.substring(0,Math.max(0,end))+"…";}
        private void drawPanelsFallback(){rect(24,24,724,474,26,PANEL2,BORDER);rect(24,516,352,122,26,PANEL2,BORDER);rect(396,516,352,122,26,PANEL2,BORDER);rect(24,654,724,218,26,PANEL2,BORDER);rect(24,889,724,167,26,PANEL2,BORDER);rect(768,24,1128,132,26,PANEL2,BORDER);rect(768,174,1128,706,26,PANEL2,BORDER);rect(768,906,1128,150,26,PANEL2,BORDER);}
        void drawRecordLayer(Canvas cv,int w,int h){if(w<=1||h<=1)return;c=cv;c.save();c.scale(w/475f,h/407f);c.translate(-1138,-300);
            c.save();c.rotate(rotation.frame(SystemClock.uptimeMillis(),playing),1330,515);
            if(disc!=null){p.setColor(Color.WHITE);p.setStyle(Paint.Style.FILL);c.drawBitmap(disc,null,discRect,p);}else{circle(1330,515,182,0xff171b20,0xff7b8186,2);circle(1330,515,65,0xffbc8749,GOLD,2);}
            // An asymmetrical marker stays visible even with a rotationally symmetric cover.
            circle(1330,357,8,GOLD,0,1);circle(1352,359,4,0xffffe4b1,0,1);
            if(albumArt!=null&&!audioOnly){c.save();c.clipPath(labelClip);p.setColor(Color.WHITE);p.setStyle(Paint.Style.FILL);c.drawBitmap(albumArt,null,albumRect,p);c.restore();circle(1330,515,65,0,GOLD,2);}else{icon("music",1309,489,42,0xff231d13);circle(1330,515,4,BG,0,1);}
            c.restore();circle(1570,334,26,0xff30383e,0xff8b959e,2);circle(1570,334,10,0xffa3adb6,0,1);path(0xff89929b,12,false,false,1570,334,1496,408,1445,470);path(0xffe2e4e6,5,false,false,1570,334,1496,408,1445,470);rect(1434,461,22,32,4,0xff30363c,0xff9199a2);
            c.restore();
        }
        @Override protected void onDraw(Canvas cv){
            super.onDraw(cv);c=cv;cv.drawColor(BG);float scale=Math.min(getWidth()/W,getHeight()/H);if(scale<=0)return;c.save();c.translate((getWidth()-W*scale)/2,(getHeight()-H*scale)/2);c.scale(scale,scale);
            p.setStyle(Paint.Style.FILL);p.setColor(Color.WHITE);if(glass!=null)c.drawBitmap(glass,null,fullRect,p);else drawPanelsFallback();
            txt("TRIBER",58,68,39,WHITE,true);txt("2026 · Renault",60,108,25,MUTED,false);
            if(car!=null){p.setStyle(Paint.Style.FILL);p.setColor(Color.WHITE);c.drawBitmap(car,null,carRect,p);}
            icon("speed",48,549,44,MUTED);txt(speed(),112,567,55,WHITE,true);txt("km/h",210,578,23,MUTED,false);txt("GPS speed · approx.",48,615,21,MUTED,false);
            icon("cloud",420,549,45,GOLD);txt(weatherValue(),481,567,51,WHITE,true);txt(fitted(weatherCaption(),19,300,false),420,615,19,MUTED,false);
            icon("fuel",49,672,39,MUTED);txt("Fuel & mileage",100,696,29,WHITE,true);
            rect(398,672,161,48,14,0xff33302c,0xff9b8051);center("Log fill +",478,696,22,WHITE,true);rect(573,672,151,48,14,PANEL2,BORDER);center("History",648,696,22,WHITE,false);
            txt("Fuel level",60,748,23,MUTED,false);String gauge=pref.contains("fuel_percent")?pref.getInt("fuel_percent",0)+"%":"—";txt(gauge,60,792,38,WHITE,true);
            rect(174,785,243,11,5,0xff424b53,0);if(pref.contains("fuel_percent"))rect(174,785,243*pref.getInt("fuel_percent",0)/100f,11,5,GOLD,0);
            line(442,743,442,815);txt("Mileage (full-to-full)",466,747,21,MUTED,false);txt(mileage==null?"—":num(mileage.kmPerLitre,1)+" km/L",466,790,35,WHITE,true);
            String fill=lastFill==null?"Last fill: none recorded":"Last fill: "+num(lastFill.litres,2)+" L · ₹"+num(lastFill.rupees,0);
            txt(fill,60,846,23,MUTED,false);if(pref.contains("fuel_percent"))txt("Last reported",716,846,18,MUTED,false,Paint.Align.RIGHT);
            txt("Quick controls",56,914,22,MUTED,false);txt(controls.volumeLabel,716,914,20,MUTED,false,Paint.Align.RIGHT);quick(54,"bt","Bluetooth",controls.bluetoothOn);quick(190,"wifi","Wi-Fi",controls.wifiOn);quick(326,"sun","Display",false);quick(462,"minus","Volume −",false);quick(598,"plus","Volume +",false);
            rect(800,50,286,80,20,0xff383127,0xffb08c50);icon("home",824,67,48,GOLD);txt("Go home",888,91,31,WHITE,true);
            line(1122,60,1122,119);long minute=System.currentTimeMillis()/60000;if(clockMinute!=minute){clockMinute=minute;Date now=new Date();clockText=clockFmt.format(now);dateText=dateFmt.format(now);}
            txt(clockText,1162,90,60,WHITE,true);txt(fitted(dateText,31,275,false),1403,90,31,WHITE,false);line(1692,60,1692,119);rect(1712,50,160,80,20,PANEL2,BORDER);center("Ambient",1792,90,28,GOLD,true);
            rect(800,198,278,62,22,0xff30373c,BORDER);icon("music",821,210,38,GOLD);txt(fitted(sourceLabel,27,169,true),872,229,27,WHITE,true);path(MUTED,2.5f,false,false,1050,223,1061,234,1072,223);
            rect(1550,196,302,66,23,0xff393027,0xffa47f43);
            center("Drive Music",1701,229,29,GOLD,true);
            txt(fitted(audioOnly?"Music playing":title,46,1040,true),800,294,46,WHITE,true);txt(fitted(audioOnly?"Enable media access for track details":artist,27,1040,false),802,340,27,MUTED,false);
            long pos=position();
            rect(950,460,110,110,55,PANEL2,BORDER);icon("prev",981,493,48,WHITE);rect(1600,460,110,110,55,PANEL2,BORDER);icon("next",1631,493,48,WHITE);
            rect(1273,710,114,80,40,GOLD,0);icon(playing?"pause":"play",1311,732,38,0xff18130a);
            boolean muted=controls.muted;rect(1744,712,112,76,18,PANEL2,BORDER);icon(muted?"mute":"vol",1780,729,40,muted?GOLD:MUTED);
            if(pos/1000!=displayedSecond){displayedSecond=pos/1000;positionText=time(pos);}long total=audioOnly?0:duration;if(total!=displayedDuration){displayedDuration=total;durationText=total>0?time(total):"—";}
            txt(positionText,800,819,22,MUTED,false);txt(durationText,1860,819,22,MUTED,false,Paint.Align.RIGHT);rect(852,839,948,8,4,0xff52595f,0);if(duration>0){float done=948*Math.min(1f,(float)pos/duration);if(done>0)rect(852,839,done,8,4,GOLD,0);circle(852+done,843,8,GOLD,0,1);}
            if(!controls.notice.isEmpty()){
                rect(795,50,1070,80,24,0xff1f282f,GOLD);
                center(fitted(controls.notice,31,1000,true),1330,90,31,GOLD,true);
            }
            dock(792,"pin","Maps",false);dock(1009,"youtube","YouTube",false);dock(1226,"apps","Apps",true);dock(1443,"files","Files",false);dock(1660,"phone","Phone",false);
            c.restore();
        }
    }
}
