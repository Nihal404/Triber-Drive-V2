import com.nihal.triberdrive.DashboardPolicy;

public class DashboardPolicyTest {
    public static void main(String[] args) {
        if (!DashboardPolicy.essential("mark.via.gp") || DashboardPolicy.essential("com.android.chrome")
                || DashboardPolicy.essential("com.unknown.player") || !DashboardPolicy.essential("com.google.android.apps.maps"))
            throw new AssertionError("Essentials defaults");
        if (DashboardPolicy.rank(true,false) <= DashboardPolicy.rank(false,true)
                || DashboardPolicy.rank(true,true) <= DashboardPolicy.rank(true,false))
            throw new AssertionError("Playing session must win");
        DashboardPolicy.Rotation r = new DashboardPolicy.Rotation();
        if (r.frame(123,true)!=0 || r.frame(223,true)!=4.5f || r.frame(5000,false)!=4.5f ||
            r.frame(20000,true)!=4.5f || r.frame(24000,true)!=11.25f)
            throw new AssertionError("Rotation pause or time jump");
        for (int i=0;i<10000;i++) {
            float a=r.frame(24000L+i*83L,true);
            if (a<0 || a>=360) throw new AssertionError("Angle out of range");
        }
        System.out.println("DashboardPolicyTest passed");
    }
}
