import com.nihal.triberdrive.DriveQueue;
import java.util.*;
public class DriveQueueTest {
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        DriveQueue q=new DriveQueue();
        q.setQueue(0,0);check(q.advance(false,true,false)==-1);
        q.setQueue(3,0);check(q.index()==0);
        check(q.advance(true,false,false)==2);check(q.advance(false,true,false)==-1);
        check(q.nextRepeat()==DriveQueue.ALL);
        check(q.advance(false,true,false)==0);
        check(q.nextRepeat()==DriveQueue.ONE);
        check(q.advance(false,true,false)==0);
        check(q.advance(false,true,true)==1);
        check(q.advance(false,false,false)==2);
        check(q.nextRepeat()==DriveQueue.OFF);
        q.setQueue(3,0);q.nextRepeat();
        for(int i=1;i<3;i++)check(q.advance(false,true,true)==i);
        check(q.advance(false,true,true)==-1);
        for(int i=0;i<100;i++){
            q.setQueue(200,4);
            q.toggleShuffle();check(q.index()==4);
            Set<Integer> seen=new HashSet<>();
            for(int k=5;k<35;k++)check(seen.add(q.advance(false,false,false)));
            q.toggleShuffle();
            for(int k=35;k<200;k++)check(seen.add(q.advance(false,false,false)));
            check(Collections.min(seen)==5 && Collections.max(seen)==199 && seen.size()==195);
        }
        System.out.println("PASS queue end, repeat, skip missing tracks, all unavailable, shuffle history");
    }
}
