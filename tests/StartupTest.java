import com.nihal.triberdrive.WakeGate;
import com.nihal.triberdrive.IntroTiming;
public class StartupTest {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        WakeGate g=new WakeGate();
        g.launch();check(g.consume(0));check(!g.consume(1));
        g.pause(200,200);g.resume(30000,30000);g.interactive(30000);check(!g.consume(30000));
        g.sleep();check(!g.consume(31000));g.interactive(35000);check(g.consume(35500));check(!g.consume(35501));
        g.sleep();g.interactive(38000);check(!g.consume(60000));
        g.pause(60100,60000);g.resume(72000,60200);g.interactive(72000);check(g.consume(72000));
        for(int wait:new int[]{0,1000,2000,3500,5000,7000}){
            long hold=IntroTiming.extraHold(wait);
            long cue=IntroTiming.ARRIVE+wait;
            check(IntroTiming.progress(IntroTiming.timeline(cue,wait))==1);
            check(IntroTiming.progress(IntroTiming.timeline(cue+549,wait))==1);
            for(int ms=0;ms<=IntroTiming.ARRIVE;ms++){
                check(IntroTiming.timeline(ms,wait)==ms);
                check(IntroTiming.timeline(IntroTiming.DURATION+hold-ms,wait)==IntroTiming.DURATION-ms);
            }
        }
        for(int t=0;t<=6000;t++){
            float progress=IntroTiming.progress(t);
            check(progress==IntroTiming.progress(6000-t));
            check(progress>=0 && progress<=1 && IntroTiming.tail(progress)<=1);
            if(t>=2150&&t<=3850)check(progress==1);
            if(t>0&&t<2150)check(progress>=IntroTiming.progress(t-1));
        }
        System.out.println("PASS launch, duplicate, resume, wake, delayed home, suspend, animation timing");
    }
}
