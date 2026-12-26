import com.nihal.triberdrive.WelcomeCooldown;
public class WelcomeCooldownTest {
    static void eq(long expected,long actual){if(expected!=actual)throw new AssertionError(expected+" != "+actual);}
    public static void main(String[] args){
        long t=1700000000000L;
        eq(0,WelcomeCooldown.remaining(t,100,1,0,-1,-1,10));
        eq(600000,WelcomeCooldown.remaining(t,100,1,t,100,1,10));
        eq(540000,WelcomeCooldown.remaining(t+60000,60100,1,t,100,1,10));
        eq(0,WelcomeCooldown.remaining(t+600000,600100,1,t,100,1,10));
        eq(480000,WelcomeCooldown.remaining(t+120000,500,2,t,100,1,10));
        eq(540000,WelcomeCooldown.remaining(t-100000,60100,1,t,100,1,10));
        eq(600000,WelcomeCooldown.remaining(t-100000,500,2,t,100,1,10));
        eq(0,WelcomeCooldown.remaining(t,100,1,t,100,1,0));
        eq(300000,WelcomeCooldown.remaining(t,100,1,t,100,1,5));
        System.out.println("PASS: first launch, persistent cooldown, same boot and reboot, clock rollback, custom duration, cooldown disabled");
    }
}
