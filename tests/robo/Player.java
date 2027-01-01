import android.app.*;
import android.content.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import android.os.*;
import android.media.AudioManager;
import java.io.*;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import org.robolectric.android.controller.*;
import com.nihal.triberdrive.*;
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=30,qualifiers="w960dp-h540dp-land-mdpi")
public class Player {
 static void waitMs(int ms){Smoke.waitMs(ms);}
 static Object get(Object a,String name)throws Exception{
    java.lang.reflect.Field f=a.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(a);
 }
 static Bitmap vinyl(View v){
    Bitmap b=Bitmap.createBitmap(v.getWidth(),v.getHeight(),Bitmap.Config.ARGB_8888);
    v.draw(new Canvas(b));
    return Bitmap.createBitmap(b,590,185,154,159);
 }
 @Test public void animation()throws Exception{
    ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup();
    MainActivity a=c.get();View v=a.getWindow().getDecorView();
    waitMs(60);if(Smoke.find(v,"Startup animation. Tap to skip.")!=null)Smoke.find(v,"Startup animation. Tap to skip.").performClick();
    waitMs(60);
    Smoke.find(v,"Drive Music Lite").performClick();waitMs(100);
    AlertDialog dlg=ShadowAlertDialog.getLatestAlertDialog();
    assertTrue(dlg.isShowing());assertTrue(dlg.getListView().getCount()>=4);
    Smoke.shot(dlg.getWindow().getDecorView(),"player-menu");dlg.cancel();waitMs(100);
    AudioManager audio=a.getSystemService(AudioManager.class);
    Shadows.shadowOf(audio).setIsMusicActive(true);waitMs(1200);
    assertTrue((boolean)get(a,"playing"));
    Bitmap first=vinyl(v);waitMs(140);Bitmap second=vinyl(v);
    assertFalse(first.sameAs(second));
    Smoke.shot(v,"spinning");
    Shadows.shadowOf(audio).setIsMusicActive(false);waitMs(1200);
    assertFalse((boolean)get(a,"playing"));
    first=vinyl(v);waitMs(140);second=vinyl(v);assertTrue(first.sameAs(second));
    System.out.println("PASS music picker + external audio vinyl pixel movement + pause");
    c.pause().stop().destroy();
 }
 @Test public void background()throws Exception{
    ShadowMediaPlayer.setMediaInfoProvider(x->new ShadowMediaPlayer.MediaInfo(120000,10));
    ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup();
    MainActivity a=c.get();View v=a.getWindow().getDecorView();
    waitMs(50);if(Smoke.find(v,"Startup animation. Tap to skip.")!=null)Smoke.find(v,"Startup animation. Tap to skip.").performClick();waitMs(100);
    Intent start=new Intent(a,DriveMusicService.class).setAction("queue").putStringArrayListExtra("tracks",new ArrayList<>(Arrays.asList("content://songs/one.mp3","content://songs/two.mp3")));
    ServiceController<DriveMusicService> service=Robolectric.buildService(DriveMusicService.class,start).create();
    DriveMusicService s=service.get();
    s.onStartCommand(start,0,1);
    waitMs(200);
    android.media.MediaPlayer p=(android.media.MediaPlayer)get(s,"player");
    assertNotNull(p);assertTrue(p.isPlaying());
    System.out.println("Local media state "+get(s,"state")+" dashboard "+get(a,"playing"));
    assertTrue((boolean)get(a,"playing"));
    assertEquals("one.mp3",get(a,"title"));Bitmap first=vinyl(v);waitMs(130);
    assertFalse(first.sameAs(vinyl(v)));
    Smoke.shot(v,"local-playing");
    a.getSharedPreferences("drive_v2",0).edit().putInt("volume_path",3).apply();
    Smoke.tap(a,Smoke.find(v,"Volume down"));
    assertEquals(.95f,Shadows.shadowOf(p).getLeftVolume(),.001f);
    assertEquals(.95f,Shadows.shadowOf(p).getRightVolume(),.001f);
    Smoke.find(v,"Play or pause").performClick();waitMs(100);
    assertFalse(p.isPlaying());assertFalse((boolean)get(a,"playing"));
    Smoke.find(v,"Play or pause").performClick();waitMs(100);assertTrue(p.isPlaying());
    assertTrue((boolean)get(a,"playing"));
    a.onBackPressed();waitMs(100);assertTrue(p.isPlaying());
    c.pause().stop().destroy();s.onTaskRemoved(start);waitMs(1000);assertTrue(p.isPlaying());
    s.onStartCommand(new Intent("toggle"),0,2);assertFalse(p.isPlaying());
    s.onStartCommand(new Intent("toggle"),0,3);assertTrue(p.isPlaying());
    s.onStartCommand(new Intent("next"),0,4);waitMs(200);
    assertEquals(1,((DriveQueue)get(s,"queue")).index());
    android.media.MediaPlayer p2=(android.media.MediaPlayer)get(s,"player");assertTrue(p2.isPlaying());
    assertEquals(.95f,Shadows.shadowOf(p2).getLeftVolume(),.001f);
    System.out.println("PASS USB gain on active player and next song");
    s.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);assertFalse(p2.isPlaying());
    s.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN);assertTrue(p2.isPlaying());
    s.onStartCommand(new Intent("stop"),0,5);
    assertNull(get(s,"player"));service.destroy();
    System.out.println("PASS Back + activity destroyed + task removed + pause resume + next + focus loss/gain + stop");
 }
 @Test public void metrolist()throws Exception{
    ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup();
    MainActivity a=c.get();View v=a.getWindow().getDecorView();
    waitMs(80);
    View intro=Smoke.find(v,"Startup animation. Tap to skip.");
    if(intro!=null)intro.performClick();waitMs(80);
    ShadowPackageManager pm=Shadows.shadowOf(a.getPackageManager());
    String pkg="com.metrolist.music";
    ComponentName id=new ComponentName(pkg,"com.metrolist.android.MainActivity");
    android.content.pm.ActivityInfo activity=pm.addActivityIfNotPresent(id);
    activity.exported=true;activity.enabled=true;
    android.content.pm.ResolveInfo result=new android.content.pm.ResolveInfo();result.activityInfo=activity;
    pm.addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg),result);
    assertNotNull(a.getPackageManager().getLaunchIntentForPackage(pkg));
    Smoke.find(v,"Drive Music Lite").performClick();waitMs(150);
    AlertDialog picker=ShadowAlertDialog.getLatestAlertDialog();
    Shadows.shadowOf(picker).clickOnItem(1);waitMs(150);
    AlertDialog form=ShadowAlertDialog.getLatestAlertDialog();
    EditText box=input(form.getWindow().getDecorView());assertNotNull(box);box.setText("test query");
    form.getButton(AlertDialog.BUTTON_POSITIVE).performClick();waitMs(150);
    Intent sent=Shadows.shadowOf(a).getNextStartedActivity();
    assertNotNull(sent);
    assertEquals(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH,sent.getAction());
    assertEquals(pkg,sent.getPackage());assertEquals("test query",sent.getStringExtra(SearchManager.QUERY));
    System.out.println("PASS Metrolist play-from-search intent, package and query");
    c.pause().stop().destroy();
 }
 static EditText input(View v){
    if(v instanceof EditText)return (EditText)v;
    if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){
        EditText e=input(((ViewGroup)v).getChildAt(i));if(e!=null)return e;
    }
    return null;
 }
}
