import com.nihal.triberdrive.FuelMath;
import java.util.*;
public class FuelMathTest {
    static FuelMath.Fill f(double o,double l,double c,boolean full){return new FuelMath.Fill(o,l,c,full);}
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    static void eq(double a,double b){check(Math.abs(a-b)<1e-8,a+" != "+b);}
    public static void main(String[] a){
        check(FuelMath.latest(Arrays.asList(f(1000,30,3000,true)))==null,"one full fill");
        check(FuelMath.latest(Arrays.asList(f(1000,30,3000,false),f(1500,30,3000,true)))==null,"missing initial full");
        FuelMath.Result m=FuelMath.latest(Arrays.asList(f(1000,35,3500,true),f(1200,10,1050,false),f(1450,20,2100,true)));
        eq(m.distanceKm,450);eq(m.litresConsumed,30);eq(m.kmPerLitre,15);eq(m.rupeesSpent,3150);eq(m.rupeesPerKm,7);
        m=FuelMath.latest(Arrays.asList(f(1000,35,3500,true),f(1300,20,2100,true),f(1570,18,1900,true),f(1700,6,620,false)));
        eq(m.kmPerLitre,15);eq(m.distanceKm,270);eq(m.litresConsumed,18);
        check(FuelMath.latest(Arrays.asList(f(1000,5,500,true),f(1000,2,200,true)))==null,"zero distance");
        check(FuelMath.latest(Arrays.asList(f(1000,5,500,true),f(900,2,200,false),f(1200,9,900,true)))==null,"decreasing odometer");
        check(!FuelMath.valid(2000,Double.NaN,200),"NaN rejected");
        check(!FuelMath.valid(2000,-1,200),"negative fuel rejected");
        check(!FuelMath.valid(2000,20,-200),"negative payment rejected");
        System.out.println("PASS: full-to-full, partial fills, latest interval, missing anchors, invalid odometer, invalid input");
    }
}
