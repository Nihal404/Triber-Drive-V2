import android.app.*;
import android.content.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import android.os.*;
import android.provider.Settings;
import android.media.AudioManager;
import java.io.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import org.robolectric.android.controller.ActivityController;
import com.nihal.triberdrive.MainActivity;
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk={30,35},shadows={Smoke.WriteAccess.class},qualifiers="w960dp-h540dp-land-mdpi")
public class Smoke{
 @Implements(Settings.System.class) public static class WriteAccess extends ShadowSettings.ShadowSystem { @Implementation public static boolean canWrite(Context ctx){return true;} }
 static View find(View v,String name) {
   if(name.contentEquals(v.getContentDescription()==null?"":v.getContentDescription()))return v;
   if(v instanceof TextView && name.contentEquals(((TextView)v).getText()))return v;
   if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){
    View sub=find(((ViewGroup)v).getChildAt(i),name); if(sub!=null)return sub;
   }
   return null;
 }
 static void waitMs(int ms){Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms));}
 static void shot(View v,String name)throws Exception {
  Bitmap bmp=Bitmap.createBitmap(v.getWidth(),v.getHeight(),Bitmap.Config.ARGB_8888);
  v.draw(new Canvas(bmp));
  try(OutputStream out=new FileOutputStream(name+".png")){bmp.compress(Bitmap.CompressFormat.PNG,100,out);}
 }
 static Object field(Object o,String name)throws Exception{
   java.lang.reflect.Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);
 }
 static void tap(Activity a,View target){
   int[] pos=new int[2];target.getLocationInWindow(pos);
   long t=SystemClock.uptimeMillis();
   for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
     MotionEvent ev=MotionEvent.obtain(t,t+40*action,action,pos[0]+target.getWidth()/2f,pos[1]+target.getHeight()/2f,0);
     assertTrue(a.dispatchTouchEvent(ev));ev.recycle();
   }
   waitMs(80);
 }
 @Before public void freshProcess()throws Exception{
   java.lang.reflect.Field first=MainActivity.class.getDeclaredField("firstLaunchShown");
   first.setAccessible(true);first.setBoolean(null,false);
 }
 @Test public void mutedAtLogo()throws Exception {
   ShadowMediaPlayer.setMediaInfoProvider(x->new ShadowMediaPlayer.MediaInfo(5900,10));
   ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup();
   MainActivity a=c.get();View v=a.getWindow().getDecorView();
   SharedPreferences prefs=a.getSharedPreferences("drive_v2",0);
   AudioManager audio=a.getSystemService(AudioManager.class);
   audio.setStreamVolume(3,0,0);
   Object welcome=field(a,"welcome");
   waitMs(50);shot(v,"start-muted");waitMs(2500);shot(v,"logo-muted");waitMs(3500);
   android.media.MediaPlayer p=(android.media.MediaPlayer)field(welcome,"player");
   assertNotNull(ShadowToast.getTextOfLatestToast(),p);assertFalse(p.isPlaying());assertEquals(0,p.getCurrentPosition());
   audio.setStreamVolume(3,4,0);waitMs(300);
   assertTrue(p.isPlaying());assertTrue(p.getCurrentPosition()<=300);
   a.onBackPressed();waitMs(80);
   assertNull(field(welcome,"player"));assertFalse(prefs.contains("welcome_last_wall"));
   System.out.println("PASS muted at cue, retry from zero and skip without consuming cooldown");
   c.pause().stop().destroy();
 }
 @Test public void test()throws Exception {
   ShadowMediaPlayer.setMediaInfoProvider(x->new ShadowMediaPlayer.MediaInfo(5900,10));
   ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup();
   MainActivity a=c.get();View v=a.getWindow().getDecorView();
   AudioManager audio=a.getSystemService(AudioManager.class);
   audio.setStreamVolume(3,4,0);
   SharedPreferences prefs=a.getSharedPreferences("drive_v2",0);
   Object welcome=field(a,"welcome");
   String intro="Startup animation. Tap to skip.";
   waitMs(50);
   assertNotNull(find(v,intro));
   shot(v,"first");waitMs(1120);shot(v,"enter");waitMs(1600);shot(v,"logo");
   assertNull(field(welcome,"player"));
   waitMs(2700);assertNull(field(welcome,"player"));waitMs(350);
   android.media.MediaPlayer voice=(android.media.MediaPlayer)field(welcome,"player");
   assertNotNull(ShadowToast.getTextOfLatestToast(),voice);
   assertTrue(voice.isPlaying());assertTrue(voice.getCurrentPosition()<400);
   assertNotNull(find(v,intro));assertFalse(prefs.contains("welcome_last_wall"));
   System.out.println("PASS logo cue, playback position "+voice.getCurrentPosition()+"ms at 5820ms");
   waitMs(2900);assertNull(find(v,intro));shot(v,"after");waitMs(60);
   assertTrue(voice.isPlaying());assertFalse(prefs.contains("welcome_last_wall"));
   waitMs(3600);assertNull(field(welcome,"player"));assertTrue(prefs.contains("welcome_last_wall"));
   System.out.println("PASS greeting continues on dashboard, cooldown only after completion");
   assertNull(find(v,intro));assertTrue(find(v,"Apps").isShown());System.out.println("PASS cold intro + restore");
   c.pause().resume();waitMs(60);assertNull(find(v,intro));
   a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));waitMs(50);
   c.pause();a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));waitMs(50);c.resume();waitMs(50);
   assertNotNull(find(v,intro));find(v,intro).performClick();waitMs(50);
   assertNull(find(v,intro));System.out.println("PASS sleep + wake, tap skip, ordinary resume");

   audio.setStreamVolume(3,4,0);
   tap(a,find(v,"Volume up"));waitMs(200);shot(v,"volume");
   assertEquals(5,audio.getStreamVolume(3));
   tap(a,find(v,"Volume down"));waitMs(200);assertEquals(4,audio.getStreamVolume(3));
   System.out.println("PASS default media volume + and -");

   for(int mode=1;mode<=2;mode++){
    prefs.edit().putInt("volume_path",mode).apply();
    audio.setStreamVolume(3,4,0);
    tap(a,find(v,"Volume up"));waitMs(200);
    assertEquals(5,audio.getStreamVolume(3));System.out.println("Mode "+mode+" readback "+audio.getStreamVolume(3));
    tap(a,find(v,"Volume down"));waitMs(200);
   }
   Settings.System.putInt(a.getContentResolver(),"screen_brightness_mode",0);
   Settings.System.putInt(a.getContentResolver(),"screen_brightness",130);
   tap(a,find(v,"Brightness; long-press for screen curtain"));waitMs(100);
   AlertDialog popup=ShadowAlertDialog.getLatestAlertDialog();
   SeekBar bar=(SeekBar)find(popup.getWindow().getDecorView(),"Launcher brightness");
   assertNotNull(bar);
   bar.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT,new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT));
   waitMs(200);assertTrue(Settings.System.getInt(a.getContentResolver(),"screen_brightness")>130);
   Settings.System.putInt(a.getContentResolver(),"screen_brightness",200);
   waitMs(300);assertEquals(73,bar.getProgress());
   popup.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();waitMs(160);
   popup=ShadowAlertDialog.getLatestAlertDialog();
   assertTrue(popup.isShowing());
   View dialog=popup.getWindow().getDecorView();
   find(dialog,"Brightness down").performClick();waitMs(80);
   assertEquals(90,prefs.getInt("local_level",0));assertEquals(200,Settings.System.getInt(a.getContentResolver(),"screen_brightness"));
   assertTrue((Integer)field(field(a,"controls"),"shadeAlpha")>0);
   shot(v,"dimmed");shot(dialog,"slider");
   find(dialog,"Brightness up").performClick();waitMs(80);
   assertEquals(0,field(field(a,"controls"),"shadeAlpha"));
   popup.dismiss();System.out.println("PASS read/write brightness + dashboard dimmer");waitMs(50);
   prefs.edit().putInt("volume_path",3).apply();
   tap(a,find(v,"Volume down"));assertEquals(95,prefs.getInt("player_gain",0));
   tap(a,find(v,"Volume up"));assertEquals(100,prefs.getInt("player_gain",0));
   System.out.println("PASS local volume + and -");
   prefs.edit().putBoolean("startup_video",false).apply();
   a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));waitMs(50);
   a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));waitMs(50);
   assertNull(find(v,intro));System.out.println("PASS explicit animation off");
   c.pause().stop().destroy();
 }
}
