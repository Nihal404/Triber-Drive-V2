package com.nihal.triberdrive;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.media.AudioManager;
import android.database.ContentObserver;
import android.net.Uri;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.Window;
import android.view.WindowManager;
import android.widget.*;

/** Foreground-only observers. A successful request is not proof that a radio turned on. */
final class QuickControls {
    static final int REQUEST_BT = 507;
    private final Activity host;
    private final SharedPreferences prefs;
    private final Runnable redraw;
    private final WifiManager wifi;
    private final BluetoothAdapter bt;
    private boolean registered, pendingBluetooth;
    boolean wifiOn, bluetoothOn;
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        public void onReceive(Context context, Intent intent) { refresh(); }
    };

    QuickControls(Activity host, SharedPreferences prefs, Runnable redraw) {
        this.host = host;
        this.prefs = prefs;
        this.redraw = redraw;
        WifiManager w = null;
        BluetoothAdapter b = null;
        try { w = host.getApplicationContext().getSystemService(WifiManager.class); }
        catch (RuntimeException ignored) {}
        try {
            BluetoothManager m = host.getSystemService(BluetoothManager.class);
            if (m != null) b = m.getAdapter();
        } catch (RuntimeException ignored) {}
        wifi = w;
        bt = b;
        audio=host.getSystemService(AudioManager.class);
    }

    void resume() {
        active=true;
        setLevel(host.getWindow(),-1);
        shade(syncDisplay()?100:prefs.getInt("local_level",100));
        readAudio();
        if(!watching){
            try{
                host.getContentResolver().registerContentObserver(Settings.System.CONTENT_URI,true,changes);
                watching=true;
            }catch(RuntimeException ignored){}
        }
        if(returnToDisplay){
            returnToDisplay=false;
            if(canSync()){prefs.edit().remove("local_level").putBoolean("dashboard_only",false).apply();shade(100);}
            handler.post(()->{if(active&&!host.isFinishing())brightness();});
        }
        if (!registered) {
            IntentFilter filter = new IntentFilter(WifiManager.WIFI_STATE_CHANGED_ACTION);
            filter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
            try {
                // System radio broadcasts can come from privileged non-system UIDs.
                // Never trust their extras. Re-read both managers instead.
                if (Build.VERSION.SDK_INT >= 33) host.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
                else host.registerReceiver(receiver, filter);
                registered = true;
            } catch (RuntimeException ignored) {}
        }
        refresh();
        if (pendingBluetooth) {
            pendingBluetooth = false;
            if (authorized()) toggleBluetooth();
        }
    }

    void pause() {
        active=false;handler.removeCallbacks(checkVolume);handler.removeCallbacks(clearNotice);notice="";
        handler.removeCallbacks(readBack);
        if(watching){
            host.getContentResolver().unregisterContentObserver(changes);
            watching=false;
        }
        if (registered) {
            host.unregisterReceiver(receiver);
            registered = false;
        }
    }

    private boolean authorized() {
        return Build.VERSION.SDK_INT < 31 ||
            host.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }

    private void refresh() {
        boolean w = false, b = false;
        try { w = wifi != null && wifi.isWifiEnabled(); } catch (RuntimeException ignored) {}
        try { b = bt != null && authorized() && bt.isEnabled(); } catch (RuntimeException ignored) {}
        if (wifiOn != w || bluetoothOn != b) {
            wifiOn = w;
            bluetoothOn = b;
            redraw.run();
        }
    }

    private void tell(String message) { Toast.makeText(host, message, Toast.LENGTH_SHORT).show(); }

    @SuppressWarnings("deprecation")
    void toggleWifi() {
        if (wifi == null) { tell("Wi-Fi is unavailable on this unit."); return; }
        try {
            int state = wifi.getWifiState();
            if (state != WifiManager.WIFI_STATE_ENABLED && state != WifiManager.WIFI_STATE_DISABLED) {
                tell("Wi-Fi is changing or unavailable."); return;
            }
            if (wifi.setWifiEnabled(state == WifiManager.WIFI_STATE_DISABLED)) { refresh(); return; }
        } catch (RuntimeException ignored) {}
        if (Build.VERSION.SDK_INT >= 29) {
            try { host.startActivity(new Intent(Settings.Panel.ACTION_WIFI)); return; }
            catch (RuntimeException ignored) {}
        }
        tell("Use the Wi-Fi tile in Android Quick Settings.");
    }

    @SuppressWarnings("deprecation")
    void toggleBluetooth() {
        if (bt == null) { tell("No Android Bluetooth adapter found."); return; }
        if (!authorized()) {
            host.requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQUEST_BT);
            return;
        }
        try {
            int state = bt.getState();
            if (state != BluetoothAdapter.STATE_ON && state != BluetoothAdapter.STATE_OFF) {
                tell("Bluetooth is changing. Please wait."); return;
            }
            if (state == BluetoothAdapter.STATE_ON ? bt.disable() : bt.enable()) { refresh(); return; }
            if (state == BluetoothAdapter.STATE_OFF) {
                host.startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)); return;
            }
        } catch (RuntimeException ignored) {}
        tell("Use the Bluetooth tile in Android Quick Settings.");
    }

    void permissionResult(boolean resumed) {
        if (!authorized()) { tell("Nearby devices permission is needed for Bluetooth."); return; }
        if (resumed) { refresh(); toggleBluetooth(); }
        else pendingBluetooth = true;
    }

    private void setLevel(Window window, int value) {
        if (window == null) return;
        WindowManager.LayoutParams attr = window.getAttributes();
        attr.screenBrightness = value < 0 ? -1f : Math.max(5, Math.min(value, 100)) / 100f;
        window.setAttributes(attr);
    }

    private final AudioManager audio;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private boolean active,watching,returnToDisplay,dragging;
    private AlertDialog display;
    private SeekBar slider;
    private static final int MUSIC=AudioManager.STREAM_MUSIC;
    String volumeLabel="";
    boolean muted;
    private final Runnable readBack=()->{
        if(!active)return;
        readAudio();
        if(display!=null&&display.isShowing()&&!dragging&&syncDisplay())updateSlider();
    };
    private final ContentObserver changes=new ContentObserver(handler){
        @Override public void onChange(boolean selfChange){queueRefresh();}
    };

    void queueRefresh(){
        if(!active)return;
        handler.removeCallbacks(readBack);
        handler.postDelayed(readBack,150);
    }

    private static final int LOCAL=3,AUTO=4,WINDOW_KEYS=5;
    private int mode(){return prefs.getInt("volume_path",AUTO);}
    private int before,requested;
    private boolean beforeMuted;
    String notice="";
    private final Runnable clearNotice=this::hideNotice;
    private void hideNotice(){notice="";redraw.run();}
    private void show(String value){
        notice=value;redraw.run();
        handler.removeCallbacks(clearNotice);
        handler.postDelayed(clearNotice,1700);
    }
    static float playerGain(SharedPreferences p){
        return Math.max(0,Math.min(100,p.getInt("player_gain",100)))/100f;
    }
    private void changeGain(int direction){
        int old=prefs.getInt("player_gain",100);
        int next=direction==AudioManager.ADJUST_TOGGLE_MUTE ?
            (old==0?prefs.getInt("last_gain",50):0) : Math.min(100,Math.max(0,old+direction*5));
        SharedPreferences.Editor e=prefs.edit().putInt("player_gain",next);
        if(old>0 && next==0)e.putInt("last_gain",old);
        e.apply();
        DriveMusicService service=DriveMusicService.current();
        if(service!=null)service.applyGain();
        ((MainActivity)host).refreshGreetingGain();
        readAudio();
        show("USB & welcome  ·  "+next+"%");
    }
    private void readAudio(){
        boolean silent=false;
        String label="Android audio unavailable";
        try{
            if(mode()==LOCAL || (mode()==AUTO&&audio!=null&&audio.isVolumeFixed()&&playerGain(prefs)<1f)){
                int level=prefs.getInt("player_gain",100);
                silent=level==0;label="Player  "+level+"%";
            }else if(audio!=null){
                int current=audio.getStreamVolume(MUSIC);
                int max=audio.getStreamMaxVolume(MUSIC);
                silent=audio.isStreamMute(MUSIC)||current==0;
                label=audio.isVolumeFixed()?"Hardware volume":
                        "Media  "+current+" / "+max+(silent?"  ·  Muted":"");
            }
        }catch(RuntimeException ignored){}
        if(!label.equals(volumeLabel)||muted!=silent){
            muted=silent;volumeLabel=label;redraw.run();
        }
    }
    private final Runnable checkVolume=new Runnable(){
        @Override public void run(){
            if(!active)return;
            try{
                readAudio();
                int now=audio.getStreamVolume(MUSIC);
                if(now!=before||beforeMuted!=audio.isStreamMute(MUSIC)){
                    show(volumeLabel);return;
                }
                if(requested==AudioManager.ADJUST_RAISE && now>=audio.getStreamMaxVolume(MUSIC)){
                    show("Android media at maximum");return;
                }
                if(requested==AudioManager.ADJUST_LOWER && now<=0){
                    show("Android media at minimum");return;
                }
                show("No Android change · Hold Apps for volume options");
            }catch(RuntimeException ex){show("Use the stereo volume keys");}
        }
    };

    void volume(int direction){
        handler.removeCallbacks(checkVolume);
        int mode=mode();
        if(mode==LOCAL){changeGain(direction);return;}
        if(audio==null){show("Android volume unavailable");return;}
        try{
            if(audio.isVolumeFixed()&&mode!=WINDOW_KEYS){
                if(mode==AUTO&&(DriveMusicService.current()!=null||((MainActivity)host).greetingPlaying()||playerGain(prefs)<1f)){
                    changeGain(direction);return;
                }
                show("Fixed output · Use stereo keys");return;
            }
            before=audio.getStreamVolume(MUSIC);beforeMuted=audio.isStreamMute(MUSIC);requested=direction;
            int flags=AudioManager.FLAG_SHOW_UI;
            if(mode==WINDOW_KEYS){
                // Dispatch only through our own foreground window. No global input injection.
                int key=direction==AudioManager.ADJUST_TOGGLE_MUTE?KeyEvent.KEYCODE_VOLUME_MUTE:
                        direction>0?KeyEvent.KEYCODE_VOLUME_UP:KeyEvent.KEYCODE_VOLUME_DOWN;
                host.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,key));
                host.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key));
            }else if(mode==0){
                audio.adjustVolume(direction,flags);
            }else if(mode==2 && direction!=AudioManager.ADJUST_TOGGLE_MUTE){
                int min=Build.VERSION.SDK_INT>=28?audio.getStreamMinVolume(MUSIC):0;
                int next=Math.max(min,Math.min(audio.getStreamMaxVolume(MUSIC),before+direction));
                audio.setStreamVolume(MUSIC,next,flags);
            }else if(mode!=AUTO || !((MainActivity)host).adjustRemote(direction)){
                audio.adjustStreamVolume(MUSIC,direction,flags);
            }else{
                show("Sent to active player");return;
            }
            readAudio();show(volumeLabel);
            handler.postDelayed(checkVolume,380);
        }catch(RuntimeException ignored){show("Volume blocked · Hold Apps for options");}
    }

    void volumeOptions(){
        readAudio();
        String[] modes={"Android active output","Media stream · relative","Media stream · direct steps",
            "Player only · USB & welcome","Auto · media or remote session","Android window volume keys"};
        int saved=prefs.getInt("player_gain",100);
        new AlertDialog.Builder(host).setTitle("Volume controls · USB & welcome "+saved+"%")
            .setSingleChoiceItems(modes,mode(),(d,i)->{
                prefs.edit().putInt("volume_path",i).apply();
                handler.removeCallbacks(checkVolume);
                d.dismiss();readAudio();
                if(i!=LOCAL && saved<100){
                    new AlertDialog.Builder(host).setTitle("USB & welcome audio")
                        .setMessage("These will stay at "+saved+"% of media volume. Restore full player volume?")
                        .setNegativeButton("Keep "+saved+"%",null)
                        .setPositiveButton("Restore 100%",(dialog,which)->{
                            prefs.edit().putInt("player_gain",100).apply();
                            DriveMusicService service=DriveMusicService.current();
                            if(service!=null)service.applyGain();
                            ((MainActivity)host).refreshGreetingGain();
                            readAudio();
                        }).show();
                    return;
                }
                tell(i==LOCAL?"Changes USB and welcome audio only.":"Test Volume + or − and compare with the stereo.");
            }).setNegativeButton("Close",null)
            .setNeutralButton("Check device",(d,i)->new AlertDialog.Builder(host)
                .setTitle(Build.MANUFACTURER+" "+Build.MODEL)
                .setMessage("Android "+Build.VERSION.RELEASE+" · API "+Build.VERSION.SDK_INT+"\n"+volumeLabel+
                        "\nBrightness permission: "+(canSync()?"granted":"off")+
                        "\nIf Android changes but the speakers do not, try Player only for USB and welcome audio. Use stereo keys for the amplifier.")
                .setPositiveButton("OK",null).show()).show();
    }

    private boolean canSync(){
        try{return Settings.System.canWrite(host);}catch(RuntimeException e){return false;}
    }

    private int getSetting(String key,int defaultValue){
        try{return Settings.System.getInt(host.getContentResolver(),key,defaultValue);}
        catch(RuntimeException e){return defaultValue;}
    }

    private boolean autoBrightness(){
        return getSetting(Settings.System.SCREEN_BRIGHTNESS_MODE,0)==Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC;
    }

    private boolean syncDisplay(){return canSync()&&!prefs.getBoolean("dashboard_only",false);}
    int shadeAlpha;
    private void shade(int value){
        shadeAlpha=Math.round((100-Math.max(5,Math.min(100,value)))*2.12f);
        host.getWindow().getDecorView().invalidate();
        redraw.run();
    }
    private void updateSlider(){
        boolean sync=syncDisplay();
        int percent=sync ? Math.round(100f*getSetting(Settings.System.SCREEN_BRIGHTNESS,160)/255f)
                :prefs.getInt("local_level",100);
        percent=Math.max(5,Math.min(100,percent));
        slider.setProgress(percent-5);
        display.setTitle((sync?"System":"Launcher")+" brightness · "+percent+"%");
    }

    private void permission(){
        returnToDisplay=true;
        try{
            host.startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,Uri.parse("package:"+host.getPackageName())));
        }catch(RuntimeException e){
            returnToDisplay=false;
            tell("Modify system settings is unavailable. Launcher brightness still works.");
        }
    }

    private void commitLevel(int percent){
        if(display==null)return;
        if(!syncDisplay()){
            prefs.edit().putInt("local_level",percent).apply();
            shade(percent);updateSlider();return;
        }
        ContentResolver resolver=host.getContentResolver();
        try{
            int raw=Math.round(percent*255f/100);
            if(autoBrightness()){
                updateSlider();
                new AlertDialog.Builder(host).setTitle("Use manual brightness?")
                    .setMessage("Changing the system level will switch off adaptive brightness.")
                    .setPositiveButton("Use manual",(d,i)->{
                        try{
                            if(!Settings.System.putInt(resolver,Settings.System.SCREEN_BRIGHTNESS_MODE,0)||autoBrightness())
                                throw new IllegalStateException();
                            if(display!=null)commitLevel(percent);
                        }catch(RuntimeException e){tell("This display is managed by the stereo.");}
                    }).setNegativeButton("Cancel",null).show();
                return;
            }
            if(!Settings.System.putInt(resolver,Settings.System.SCREEN_BRIGHTNESS,raw))
                throw new IllegalStateException();
            display.setTitle("System brightness · "+percent+"%");
            slider.setProgress(percent-5);
            queueRefresh();
        }catch(RuntimeException e){
            prefs.edit().putBoolean("dashboard_only",true).apply();
            commitLevel(percent);tell("Using the dashboard dimmer.");
        }
    }
    private void step(int delta){
        if(slider!=null)commitLevel(Math.max(5,Math.min(100,slider.getProgress()+5+delta)));
    }
    void brightness(){
        if(display!=null&&display.isShowing())return;
        boolean sync=syncDisplay();
        LinearLayout row=new LinearLayout(host);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        Button minus=new Button(host),plus=new Button(host);
        minus.setText("−");plus.setText("+");minus.setTextSize(26);plus.setTextSize(26);
        minus.setContentDescription("Brightness down");plus.setContentDescription("Brightness up");
        minus.setOnClickListener(v->step(-10));plus.setOnClickListener(v->step(10));
        slider=new SeekBar(host);
        slider.setMax(95);
        slider.setContentDescription("Launcher brightness");
        int pad=Math.round(16*host.getResources().getDisplayMetrics().density);
        slider.setPadding(pad,pad,pad,pad);
        row.setPadding(pad,0,pad,0);
        row.addView(minus,new LinearLayout.LayoutParams(pad*4,-2));
        row.addView(slider,new LinearLayout.LayoutParams(0,pad*4,1));
        row.addView(plus,new LinearLayout.LayoutParams(pad*4,-2));
        AlertDialog.Builder b=new AlertDialog.Builder(host).setTitle("Brightness")
            .setView(row).setPositiveButton("Done",null);
        if(!sync)b.setNegativeButton("Reset",(d,i)->{
            prefs.edit().remove("local_level").apply();shade(100);
        });
        b.setNeutralButton(sync?"Dashboard dimmer":"Enable sync",(d,i)->{
            if(!sync&&!canSync()){permission();return;}
            prefs.edit().putBoolean("dashboard_only",sync).apply();
            shade(sync?prefs.getInt("local_level",100):100);
            handler.post(()->{if(active&&!host.isFinishing())brightness();});
        });
        display=b.create();
        final AlertDialog own=display;
        updateSlider();
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar bar){dragging=true;}
            public void onProgressChanged(SeekBar bar,int progress,boolean fromUser){
                if(!fromUser||display!=own)return;
                int level=progress+5;
                if(!dragging){commitLevel(level);return;}
                display.setTitle((syncDisplay()?"System":"Launcher")+" brightness · "+level+"%");
                if(syncDisplay())setLevel(display.getWindow(),level);else shade(level);
            }
            public void onStopTrackingTouch(SeekBar bar){
                dragging=false;
                if(display!=own)return;
                setLevel(display.getWindow(),-1);
                commitLevel(bar.getProgress()+5);
            }
        });
        display.setOnDismissListener(d->{if(display==own){dragging=false;display=null;slider=null;}});
        display.show();
        if(display.getWindow()!=null)display.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
    }
}
