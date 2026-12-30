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
        setLevel(host.getWindow(), prefs.getInt("display_level", -1));
    }

    void resume() {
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

    void brightness() {
        int value = prefs.getInt("display_level", -1);
        int estimate = Settings.System.getInt(host.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 160);
        SeekBar slider = new SeekBar(host);
        slider.setContentDescription("Launcher brightness");
        slider.setMax(95);
        slider.setProgress(Math.max(0, (value < 0 ? Math.round(100 * estimate / 255f) : value) - 5));
        int pad = Math.round(18 * host.getResources().getDisplayMetrics().density);
        slider.setPadding(pad, pad, pad, pad);
        AlertDialog popup = new AlertDialog.Builder(host)
            .setTitle(value < 0 ? "Brightness · System" : "Brightness · " + value + "%")
            .setView(slider).setPositiveButton("Done", null)
            .setNeutralButton("Use system", (d, i) -> {
                prefs.edit().remove("display_level").apply();
                setLevel(host.getWindow(), -1);
            }).create();
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                int percent = progress + 5;
                popup.setTitle("Brightness · " + percent + "%");
                setLevel(host.getWindow(), percent);
                setLevel(popup.getWindow(), percent);
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        popup.setOnDismissListener(d -> {
            float current = host.getWindow().getAttributes().screenBrightness;
            if (current >= 0) prefs.edit().putInt("display_level", Math.round(100 * current)).apply();
        });
        popup.show();
        if (popup.getWindow() != null) popup.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        setLevel(popup.getWindow(), value);
    }
}
