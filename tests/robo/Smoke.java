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
@Config(sdk=30,shadows={Smoke.WriteAccess.class},qualifiers="w960dp-h540dp-land-mdpi")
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
 @Test public void test()throws Exception {
   ActivityController<MainActivity> c=Robolectric.buildActivity(MainActivity.class).setup();
   MainActivity a=c.get();View v=a.getWindow().getDecorView();
   String intro="Startup animation. Tap to skip.";
   waitMs(50);
   assertNotNull(find(v,intro));
   shot(v,"first");waitMs(1120);shot(v,"enter");waitMs(1600);shot(v,"logo");
   waitMs(3400);assertNull(find(v,intro));shot(v,"after");waitMs(60);
   assertNull(find(v,intro));assertTrue(find(v,"Apps").isShown());System.out.println("PASS cold intro + restore");
   c.pause().resume();waitMs(60);assertNull(find(v,intro));
   a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));waitMs(50);
   c.pause();a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));waitMs(50);c.resume();waitMs(50);
   assertNotNull(find(v,intro));find(v,intro).performClick();waitMs(50);
   assertNull(find(v,intro));System.out.println("PASS sleep + wake, tap skip, ordinary resume");
   AudioManager audio=a.getSystemService(AudioManager.class);
   audio.setStreamVolume(3,4,0);
   find(v,"Volume up").performClick();waitMs(200);shot(v,"volume");
   assertEquals(5,audio.getStreamVolume(3));
   find(v,"Volume down").performClick();waitMs(200);assertEquals(4,audio.getStreamVolume(3));
   System.out.println("PASS default media volume + and -");
   SharedPreferences prefs=a.getSharedPreferences("drive_v2",0);
   for(int mode=1;mode<=2;mode++){
    prefs.edit().putInt("volume_path",mode).apply();
    audio.setStreamVolume(3,4,0);
    find(v,"Volume up").performClick();waitMs(200);
    assertEquals(5,audio.getStreamVolume(3));System.out.println("Mode "+mode+" readback "+audio.getStreamVolume(3));
    find(v,"Volume down").performClick();waitMs(200);
   }
   Settings.System.putInt(a.getContentResolver(),"screen_brightness_mode",0);
   Settings.System.putInt(a.getContentResolver(),"screen_brightness",130);
   find(v,"Brightness; long-press for screen curtain").performClick();waitMs(100);
   AlertDialog popup=ShadowAlertDialog.getLatestAlertDialog();
   SeekBar bar=(SeekBar)find(popup.getWindow().getDecorView(),"Launcher brightness");
   assertNotNull(bar);
   bar.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT,new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT));
   waitMs(200);assertTrue(Settings.System.getInt(a.getContentResolver(),"screen_brightness")>130);
   Settings.System.putInt(a.getContentResolver(),"screen_brightness",200);
   waitMs(300);assertEquals(73,bar.getProgress());
   popup.dismiss();System.out.println("PASS read/write brightness");waitMs(50);
   prefs.edit().putBoolean("startup_video",false).apply();
   a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));waitMs(50);
   a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON));waitMs(50);
   assertNull(find(v,intro));System.out.println("PASS explicit animation off");
   c.pause().stop().destroy();
 }
}
