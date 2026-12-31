package com.nihal.triberdrive;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.media.browse.MediaBrowser;
import android.media.session.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.Toast;
import android.widget.TextView;
import android.widget.ArrayAdapter;
import android.graphics.drawable.GradientDrawable;
import android.widget.EditText;
import org.json.JSONArray;
import java.io.*;
import java.util.*;

/** Lightweight parked music picker. No network clients or account credentials here. */
final class DriveMusic {
    static final int PICK=528;
    private static final String METRO="com.metrolist.music";
    private final MainActivity host;
    private final SharedPreferences pref;
    private final Handler main=new Handler(Looper.getMainLooper());
    private MediaBrowser browser;
    private MediaController metro;
    private AlertDialog loading;
    private String subscribed;
    private Runnable pending;
    private final Runnable timeout=()->{if(loading!=null)fallback();};
    private final BroadcastReceiver local=new BroadcastReceiver(){
        public void onReceive(Context context,Intent i){host.refreshSessions();}
    };
    DriveMusic(MainActivity host,SharedPreferences pref){this.host=host;this.pref=pref;}
    void resume(){
        IntentFilter filter=new IntentFilter(DriveMusicService.CHANNEL);
        if(Build.VERSION.SDK_INT>=33)host.registerReceiver(local,filter,Context.RECEIVER_NOT_EXPORTED);
        else host.registerReceiver(local,filter);
        if(pref.getBoolean("metro_link",false))connect(null);
    }
    void pause(){
        host.unregisterReceiver(local);
        closeBrowser();
    }
    private void closeBrowser(){
        finishLoading();pending=null;
        if(browser!=null)try{browser.disconnect();}catch(RuntimeException ignored){}
        browser=null;metro=null;
    }
    MediaController remote(){return metro;}
    private void info(String text){Toast.makeText(host,text,Toast.LENGTH_LONG).show();}
    private boolean ready(){return !host.isDestroyed()&&!host.isFinishing()&&!host.knownMoving();}
    private int dp(int n){return Math.round(n*host.getResources().getDisplayMetrics().density);}
    void menu(){
        if(!ready()){info("Choose music while parked.");return;}
        ArrayList<String> options=new ArrayList<>();
        ArrayList<Runnable> actions=new ArrayList<>();
        options.add("Play files from USB or device");actions.add(this::pick);
        ArrayList<String> songs=queue();
        if(!songs.isEmpty()){
            options.add("Saved queue  ·  "+songs.size()+" tracks");actions.add(()->list(songs));
        }
        options.add("Metrolist  ·  search & play");actions.add(this::search);
        options.add("Metrolist  ·  browse library");actions.add(()->connect(()->browse(browser.getRoot(),"Metrolist",null)));
        DriveMusicService service=DriveMusicService.current();
        if(DriveMusicService.current()!=null){
            options.add("Shuffle upcoming  ·  "+(service.queue.shuffled?"On":"Off"));
            actions.add(()->{service.queue.toggleShuffle();menu();});
            options.add("Repeat  ·  "+new String[]{"Off","All","One"}[service.queue.repeat]);
            actions.add(()->{service.queue.nextRepeat();menu();});
            options.add("Stop local playback");actions.add(service::finishPlayback);
        }
        if(pref.getBoolean("metro_link",false)){
            options.add("Disconnect Metrolist browser");actions.add(()->{
                pref.edit().remove("metro_link").apply();closeBrowser();host.refreshSessions();
            });
        }
        options.add("About Drive Music & licence");actions.add(this::about);
        ArrayAdapter<String> rows=new ArrayAdapter<String>(host,android.R.layout.simple_list_item_1,options){
            public View getView(int i,View v,ViewGroup parent){
                TextView row=(TextView)super.getView(i,v,parent);
                row.setTextSize(17);
                row.setTextColor(0xfff5f7f8);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(22),0,dp(20),0);
                row.setCompoundDrawablePadding(dp(15));
                String label=options.get(i);
                int icon=label.startsWith("Stop")?android.R.drawable.ic_menu_close_clear_cancel:
                    label.contains("search")?android.R.drawable.ic_menu_search:
                    label.contains("library")||label.startsWith("Saved")?android.R.drawable.ic_menu_sort_by_size:
                    label.startsWith("About")?android.R.drawable.ic_menu_info_details:
                    label.startsWith("Play")?android.R.drawable.ic_media_play:android.R.drawable.ic_menu_preferences;
                android.graphics.drawable.Drawable glyph=host.getDrawable(icon).mutate();
                glyph.setTint(0xffffc46a);glyph.setBounds(0,0,dp(23),dp(23));
                row.setCompoundDrawables(glyph,null,null,null);
                return row;
            }
        };
        AlertDialog panel=new AlertDialog.Builder(host).setTitle("Drive Music  ·  Lite")
            .setAdapter(rows,(d,i)->{if(ready())actions.get(i).run();})
            .setNegativeButton("Dashboard",null).create();
        panel.show();
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(0xff1b2126);bg.setStroke(dp(1),0xff525b62);bg.setCornerRadius(dp(20));
        Window w=panel.getWindow();
        if(w!=null){
            w.setBackgroundDrawable(bg);
            w.setLayout(Math.min(dp(550),(int)(host.getWindow().getDecorView().getWidth()*.92f)),WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }
    private void about(){
        new AlertDialog.Builder(host).setTitle("Drive Music")
            .setMessage("Independent adaptation of queue and playback policies by Metrolist contributors (GPL v3). Online playback uses the installed Metrolist app. In Metrolist playback settings, turn off “Stop music on task clear” to keep playing when the task is removed.\n\ngithub.com/MetrolistGroup/Metrolist")
            .setNegativeButton("Close",null).setPositiveButton("GPL v3",(d,i)->{
                try(BufferedReader reader=new BufferedReader(new InputStreamReader(host.getResources().openRawResource(R.raw.gpl_v3)))){
                    StringBuilder text=new StringBuilder();String line;
                    while((line=reader.readLine())!=null)text.append(line).append('\n');
                    new AlertDialog.Builder(host).setMessage(text).setPositiveButton("Close",null).show();
                }catch(IOException ignored){}
            }).show();
    }
    private void pick(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
             .setType("audio/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true)
             .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try{host.startActivityForResult(i,PICK);}
        catch(ActivityNotFoundException e){
            try{host.startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("audio/*")
                  .putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true),PICK);}
            catch(RuntimeException err){info("An audio file picker is required.");}
        }
    }
    static String label(Uri uri){
        String s=uri.getLastPathSegment();
        if(s==null||s.isEmpty())return "Audio";
        int start=Math.max(s.lastIndexOf('/'),s.lastIndexOf(':'))+1;
        return s.substring(start,Math.min(start+140,s.length()));
    }
    private ArrayList<String> queue(){
        ArrayList<String> out=new ArrayList<>();
        try{
            JSONArray a=new JSONArray(pref.getString("drive_tracks","[]"));
            for(int i=0;i<a.length()&&i<200;i++)out.add(a.getString(i));
        }catch(Exception ignored){}
        return out;
    }
    void picked(Intent intent){
        if(!ready())return;
        ArrayList<String> songs=new ArrayList<>();
        ClipData clip=intent.getClipData();
        int count=clip==null?1:clip.getItemCount();
        int bytes=0;
        boolean temporary=false;
        for(int i=0;i<Math.min(count,200);i++){
            Uri u=clip==null?intent.getData():clip.getItemAt(i).getUri();
            if(u==null||!"content".equals(u.getScheme()))continue;
            bytes+=u.toString().length()*2;
            if(bytes>120000)break;
            try{host.getContentResolver().takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION);}
            catch(SecurityException e){temporary=true;}
            songs.add(u.toString());
        }
        if(songs.isEmpty()){info("Select a local audio file.");return;}
        if(songs.size()<count)info("Using the first "+songs.size()+" compatible files.");
        if(temporary)info("This picker grants temporary access. You may need to select the files again after reboot.");
        for(String old:queue())if(!songs.contains(old)){
            try{host.getContentResolver().releasePersistableUriPermission(Uri.parse(old),Intent.FLAG_GRANT_READ_URI_PERMISSION);}
            catch(RuntimeException ignored){}
        }
        pref.edit().putString("drive_tracks",new JSONArray(songs).toString()).putInt("music_index",0).apply();
        play(songs,0);
    }
    private void play(ArrayList<String> songs,int index){
        if(!ready())return;
        pref.edit().remove("metro_link").apply();
        closeBrowser();
        Intent i=new Intent(host,DriveMusicService.class).setAction("queue")
            .putStringArrayListExtra("tracks",songs).putExtra("index",index);
        try{if(Build.VERSION.SDK_INT>=26)host.startForegroundService(i);else host.startService(i);}
        catch(RuntimeException e){info("The stereo did not allow music playback.");}
    }
    private void list(ArrayList<String> songs){
        String[] items=new String[songs.size()];
        for(int i=0;i<items.length;i++)items[i]=(i+1)+"  ·  "+label(Uri.parse(songs.get(i)));
        new AlertDialog.Builder(host).setTitle("Saved queue")
             .setSingleChoiceItems(items,pref.getInt("music_index",0),(d,i)->{d.dismiss();play(songs,i);})
             .setNegativeButton("Close",null).show();
    }
    private String installed(){
        for(String pkg:new String[]{METRO,METRO+".debug"}){
            if(host.getPackageManager().getLaunchIntentForPackage(pkg)!=null)return pkg;
        }
        return null;
    }
    private void launch(String action,String query){
        if(!ready())return;
        String pkg=installed();
        if(pkg==null){info("Online playback needs Metrolist installed. USB works on its own.");return;}
        pref.edit().putBoolean("metro_link",true).apply();
        Intent i=new Intent(action).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if(query!=null)i.putExtra(SearchManager.QUERY,query);
        try{host.startActivity(i);}
        catch(RuntimeException e){
            try{host.startActivity(host.getPackageManager().getLaunchIntentForPackage(pkg));}
            catch(RuntimeException unavailable){info("Cannot open Metrolist.");}
        }
    }
    private void search(){
        if(installed()==null){info("Install Metrolist for online music. Local playback is built in.");return;}
        EditText box=new EditText(host);box.setHint("Song or artist");box.setSingleLine(true);
        new AlertDialog.Builder(host).setTitle("Play with Metrolist").setView(box)
            .setNegativeButton("Cancel",null).setNeutralButton("Open search",(d,i)->launch(METRO+".action.SEARCH",null))
            .setPositiveButton("Play",(d,i)->{
                String q=box.getText().toString().trim();
                if(q.isEmpty()){info("Enter a song or artist.");return;}
                if(metro!=null && ready())try{
                    PlaybackState s=metro.getPlaybackState();
                    if(s!=null&&(s.getActions()&PlaybackState.ACTION_PLAY_FROM_SEARCH)!=0){
                        metro.getTransportControls().playFromSearch(q,null);return;
                    }
                }catch(RuntimeException ignored){}
                launch(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH,q);
            }).show();
    }
    private void finishLoading(){
        main.removeCallbacks(timeout);
        if(loading!=null){loading.dismiss();loading=null;}
        if(subscribed!=null&&browser!=null)try{browser.unsubscribe(subscribed);}catch(RuntimeException ignored){}
        subscribed=null;
    }
    private void waitForLibrary(){
        finishLoading();
        loading=new AlertDialog.Builder(host).setMessage("Connecting to Metrolist…")
                .setNegativeButton("Cancel",(d,i)->{pending=null;finishLoading();})
                .setOnCancelListener(d->{pending=null;finishLoading();}).show();
        main.postDelayed(timeout,10000);
    }
    private void fallback(){
        if(loading==null)return;
        pending=null;finishLoading();
        if(!ready())return;
        new AlertDialog.Builder(host).setTitle("Metrolist library")
            .setMessage("This player did not share its library. Open Metrolist directly or grant media access from Media source, then retry.")
            .setNegativeButton("Close",null).setPositiveButton("Open library",(d,i)->launch(METRO+".action.LIBRARY",null)).show();
    }
    private void connect(Runnable onConnect){
        String pkg=installed();
        if(pkg==null){if(onConnect!=null)info("Metrolist must be installed to browse its library.");return;}
        if(browser!=null&&browser.isConnected()){if(onConnect!=null)onConnect.run();return;}
        closeBrowser();
        if(onConnect!=null)waitForLibrary();
        pending=onConnect;
        try{
            Intent query=new Intent("android.media.browse.MediaBrowserService").setPackage(pkg);
            ResolveInfo ri=host.getPackageManager().resolveService(query,0);
            if(ri==null||ri.serviceInfo==null||!ri.serviceInfo.exported){fallback();return;}
            ComponentName id=new ComponentName(pkg,ri.serviceInfo.name);
            class Listener extends MediaBrowser.ConnectionCallback{
                MediaBrowser own;
                public void onConnected(){
                    if(browser!=own)return;
                    try{
                        metro=new MediaController(host,browser.getSessionToken());
                        pref.edit().putBoolean("metro_link",true).apply();
                        host.refreshSessions();
                        Runnable r=pending;pending=null;
                        if(r!=null&&ready())r.run();else finishLoading();
                    }catch(RuntimeException e){fallback();}
                }
                public void onConnectionFailed(){if(browser==own){fallback();closeBrowser();host.refreshSessions();}}
                public void onConnectionSuspended(){onConnectionFailed();}
            }
            Listener listener=new Listener();
            browser=listener.own=new MediaBrowser(host,id,listener,null);
            browser.connect();
        }catch(RuntimeException e){fallback();closeBrowser();}
    }
    private void browse(String parent,String title,Runnable up){
        if(!ready()||browser==null||!browser.isConnected())return;
        waitForLibrary();subscribed=parent;
        try{
            browser.subscribe(parent,new MediaBrowser.SubscriptionCallback(){
                public void onError(String id){if(id.equals(subscribed))fallback();}
                public void onChildrenLoaded(String id,List<MediaBrowser.MediaItem> items){
                    if(!id.equals(subscribed)||!ready())return;
                    finishLoading();
                    if(items.isEmpty()){info("Nothing in this section yet.");return;}
                    String[] labels=new String[items.size()];
                    for(int j=0;j<labels.length;j++){
                        android.media.MediaDescription desc=items.get(j).getDescription();
                        labels[j]=(items.get(j).isBrowsable()?"›  ":"")+desc.getTitle()+
                                (desc.getSubtitle()!=null?"  ·  "+desc.getSubtitle():"");
                    }
                    AlertDialog.Builder page=new AlertDialog.Builder(host).setTitle(title)
                        .setItems(labels,(d,i)->{
                            if(!ready())return;
                            MediaBrowser.MediaItem song=items.get(i);
                            if(song.isBrowsable())browse(song.getMediaId(),labels[i],()->browse(parent,title,up));
                            else if(song.isPlayable()&&metro!=null){
                                try{metro.getTransportControls().playFromMediaId(song.getMediaId(),null);}
                                catch(RuntimeException e){info("Open the track in Metrolist.");}
                            }
                        }).setNegativeButton("Dashboard",null);
                    if(up!=null)page.setNeutralButton("Up",(d,i)->up.run());
                    page.show();
                }
            });
        }catch(RuntimeException e){fallback();}
    }
}
