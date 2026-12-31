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
        setLevel(host.getWindow(), canSync() ? -1 : prefs.getInt("local_level",-1));
        readAudio();
        if(!watching){
            try{
                host.getContentResolver().registerContentObserver(Settings.System.CONTENT_URI,true,changes);
                watching=true;
            }catch(RuntimeException ignored){}
        }
        if(returnToDisplay){
            returnToDisplay=false;
            if(canSync()) prefs.edit().remove("local_level").apply();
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
        active=false;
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
        if(display!=null&&display.isShowing()&&!dragging&&canSync())updateSlider();
    };
    private final ContentObserver changes=new ContentObserver(handler){
        @Override public void onChange(boolean selfChange){queueRefresh();}
    };

    void queueRefresh(){
        if(!active)return;
        handler.removeCallbacks(readBack);
        handler.postDelayed(readBack,150);
    }

    private void readAudio(){
        boolean silent=false;
        String label="Android audio unavailable";
        try{
            if(audio!=null){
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

    void volume(int direction){
        if(audio==null){tell("Android volume unavailable.");return;}
        try{
            if(audio.isVolumeFixed()){tell("Android reports fixed volume. Use the stereo controls.");return;}
            int mode=prefs.getInt("volume_path",2);
            int flags=AudioManager.FLAG_SHOW_UI;
            if(mode==0){
                // Let Android choose the current output, as it does for hardware keys.
                audio.adjustVolume(direction,flags);
            }else if(mode==2 && direction!=AudioManager.ADJUST_TOGGLE_MUTE){
                int min=Build.VERSION.SDK_INT>=28?audio.getStreamMinVolume(MUSIC):0;
                int next=Math.max(min,Math.min(audio.getStreamMaxVolume(MUSIC),audio.getStreamVolume(MUSIC)+direction));
                audio.setStreamVolume(MUSIC,next,flags);
            }else{
                audio.adjustStreamVolume(MUSIC,direction,flags);
            }
            readAudio();
            queueRefresh();
        }catch(RuntimeException ignored){tell("Try a different volume mode in launcher settings.");}
    }

    void volumeOptions(){
        readAudio();
        String[] modes={"Active output · Android volume keys","Media stream · relative","Media stream · direct steps"};
        new AlertDialog.Builder(host).setTitle("Volume controls")
            .setSingleChoiceItems(modes,prefs.getInt("volume_path",2),(d,i)->{
                prefs.edit().putInt("volume_path",i).apply();
                d.dismiss();
                tell("Test Volume + or − and compare with the stereo.");
            }).setNegativeButton("Close",null)
            .setNeutralButton("Check device",(d,i)->new AlertDialog.Builder(host)
                .setTitle(Build.MANUFACTURER+" "+Build.MODEL)
                .setMessage("Android "+Build.VERSION.RELEASE+" · API "+Build.VERSION.SDK_INT+"\n"+volumeLabel+
                        "\nBrightness permission: "+(canSync()?"granted":"off")+
                        "\nIf the Android value changes but the speakers do not, this stereo may have a separate amplifier controller.")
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

    private void updateSlider(){
        int percent=Math.round(100f*getSetting(Settings.System.SCREEN_BRIGHTNESS,160)/255f);
        boolean sync=canSync();
        if(!sync)percent=prefs.getInt("local_level",percent);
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

    private void local(int value){
        prefs.edit().putInt("local_level",value).apply();
        setLevel(host.getWindow(),value);
        setLevel(display.getWindow(),value);
        display.setTitle("Launcher brightness · "+value+"%");
    }

    private void commitLevel(int percent){
        if(!canSync()){local(percent);return;}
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
            prefs.edit().remove("local_level").apply();
            setLevel(host.getWindow(),-1);
            setLevel(display.getWindow(),-1);
            queueRefresh();
        }catch(RuntimeException e){
            local(percent);
            tell("System brightness rejected. Adjusting the launcher only.");
        }
    }

    void brightness(){
        if(display!=null&&display.isShowing())return;
        boolean sync=canSync();
        slider=new SeekBar(host);
        slider.setMax(95);
        slider.setContentDescription("Launcher brightness");
        int pad=Math.round(20*host.getResources().getDisplayMetrics().density);
        slider.setPadding(pad,pad,pad,pad);
        AlertDialog.Builder b=new AlertDialog.Builder(host).setTitle("Brightness")
            .setView(slider).setPositiveButton("Done",null);
        if(!sync)b.setNeutralButton("Enable sync",(d,i)->permission())
            .setNegativeButton("Reset",(d,i)->{
                prefs.edit().remove("local_level").apply();
                setLevel(host.getWindow(),-1);
            });
        display=b.create();
        updateSlider();
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar bar){dragging=true;}
            public void onProgressChanged(SeekBar bar,int progress,boolean fromUser){
                if(!fromUser)return;
                int level=progress+5;
                if(!dragging){commitLevel(level);return;}
                if(!canSync()){local(level);return;}
                display.setTitle("System brightness · "+level+"%");
                setLevel(display.getWindow(),level);
            }
            public void onStopTrackingTouch(SeekBar bar){
                dragging=false;
                if(display==null)return;
                setLevel(display.getWindow(),-1);
                commitLevel(bar.getProgress()+5);
            }
        });
        display.setOnDismissListener(d->{dragging=false;display=null;slider=null;});
        display.show();
        if(display.getWindow()!=null)display.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        setLevel(display.getWindow(),sync?-1:prefs.getInt("local_level",-1));
    }
}
