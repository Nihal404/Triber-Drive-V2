package com.nihal.triberdrive;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.*;
import android.graphics.Color;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Two complementary lists of launchable components. Does not change package visibility in Android. */
final class AppShelf extends BaseAdapter {
    interface Listener {
        void open(ComponentName app);
        void preferences();
    }
    private final Activity host;
    private final SharedPreferences prefs;
    private final ArrayList<ResolveInfo> entries = new ArrayList<>();
    private final Map<ComponentName, String> names = new HashMap<>();
    private final GridView grid;
    private final Button switchPage;
    private final TextView hint;
    private final boolean picking;
    private boolean hidden;

    private static ComponentName id(ResolveInfo app) {
        return new ComponentName(app.activityInfo.packageName, app.activityInfo.name);
    }

    AppShelf(Activity host, SharedPreferences prefs, boolean picking, Listener listener) {
        this.host = host;
        this.prefs = prefs;
        this.picking = picking;
        PackageManager pm = host.getPackageManager();
        Intent query = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> installed = pm.queryIntentActivities(query, 0);
        for (ResolveInfo app : installed) {
            if (!host.getPackageName().equals(app.activityInfo.packageName))
                names.put(id(app), app.loadLabel(pm).toString());
        }
        Collections.sort(installed, (a,b) -> label(a).compareToIgnoreCase(label(b)));
        LinearLayout body = new LinearLayout(host);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(12), dp(4), dp(12), dp(4));
        LinearLayout tabs = new LinearLayout(host);
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        hint = new TextView(host);
        hint.setTextSize(14);
        tabs.addView(hint, new LinearLayout.LayoutParams(0,-2,1));
        switchPage = new Button(host);
        switchPage.setAllCaps(false);
        if (!picking) tabs.addView(switchPage);
        body.addView(tabs);
        grid = new GridView(host);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(dp(104));
        grid.setAdapter(this);
        body.addView(grid, new LinearLayout.LayoutParams(-1,0,1));
        AlertDialog dialog = new AlertDialog.Builder(host).setView(body)
            .setNegativeButton("Close", null).create();
        switchPage.setOnClickListener(v -> { hidden = !hidden; fill(dialog, installed); });
        grid.setOnItemClickListener((parent,v,i,itemId) -> {
            ResolveInfo app = getItem(i);
            dialog.dismiss();
            if (app == null) listener.preferences();
            else listener.open(id(app));
        });
        if (!picking) grid.setOnItemLongClickListener((parent,v,i,itemId) -> {
            ResolveInfo app = getItem(i);
            if (app == null) return false;
            prefs.edit().putBoolean(key(app), hidden).apply();
            Toast.makeText(host, hidden ? "Added to Essentials" : "Moved to Hidden apps", Toast.LENGTH_SHORT).show();
            fill(dialog, installed);
            return true;
        });
        fill(dialog, installed);
        dialog.show();
        if (dialog.getWindow() != null) {
            android.util.DisplayMetrics dm = host.getResources().getDisplayMetrics();
            dialog.getWindow().setLayout(Math.min(dm.widthPixels - dp(24), dp(800)),
                Math.min(dm.heightPixels - dp(12), dp(520)));
        }
    }

    private String key(ResolveInfo app) { return "essential:" + id(app).flattenToString(); }
    private String label(ResolveInfo app) {
        String s = names.get(id(app));
        return s == null ? "" : s;
    }
    private void fill(AlertDialog dialog, List<ResolveInfo> installed) {
        entries.clear();
        if (!hidden && !picking) entries.add(null);
        for (ResolveInfo app : installed) {
            if (!names.containsKey(id(app))) continue;
            boolean essential = prefs.getBoolean(key(app), DashboardPolicy.essential(app.activityInfo.packageName));
            if (picking || essential != hidden) entries.add(app);
        }
        dialog.setTitle(picking ? "Choose a player" : hidden ? "Hidden apps" : "Essentials");
        switchPage.setText(hidden ? "Essentials" : "Hidden apps");
        hint.setText(picking ? "Choose any installed app that plays audio." :
            entries.isEmpty() ? "No hidden apps" : hidden ? "Hold to add to Essentials" : "Hold an app to hide it");
        notifyDataSetChanged();
        grid.setSelection(0);
    }

    private int dp(int n) { return Math.round(n * host.getResources().getDisplayMetrics().density); }
    public int getCount() { return entries.size(); }
    public ResolveInfo getItem(int pos) { return entries.get(pos); }
    public long getItemId(int pos) { return pos; }
    public View getView(int pos, View old, ViewGroup parent) {
        LinearLayout tile = (LinearLayout) old;
        if (tile == null) {
            tile = new LinearLayout(host);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER);
            tile.setPadding(dp(3),dp(6),dp(3),dp(4));
            tile.addView(new ImageView(host),new LinearLayout.LayoutParams(dp(40),dp(40)));
            TextView text = new TextView(host);
            text.setGravity(Gravity.CENTER);
            text.setMaxLines(2);
            text.setTextColor(Color.WHITE);
            text.setTextSize(14);
            tile.addView(text,new LinearLayout.LayoutParams(-1,dp(44)));
        }
        ImageView icon = (ImageView)tile.getChildAt(0);
        TextView text = (TextView)tile.getChildAt(1);
        ResolveInfo app = getItem(pos);
        if (app == null) {
            icon.setImageResource(android.R.drawable.ic_menu_preferences);
            text.setText("Launcher settings");
        } else {
            icon.setImageDrawable(app.loadIcon(host.getPackageManager()));
            text.setText(label(app));
        }
        return tile;
    }
}
