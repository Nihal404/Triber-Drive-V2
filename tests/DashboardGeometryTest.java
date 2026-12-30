import com.nihal.triberdrive.DashboardGeometry;

public final class DashboardGeometryTest {
    private static void assertEq(int expected,int actual,String message) {
        if(expected!=actual)throw new AssertionError(message+": expected "+expected+", got "+actual);
    }
    private static void box(DashboardGeometry g,int x,int y,int w,int h,int l,int t,int r,int b) {
        DashboardGeometry.Bounds p=g.bounds(x,y,w,h);
        assertEq(l,p.left,"left"); assertEq(t,p.top,"top");
        assertEq(r,p.right,"right"); assertEq(b,p.bottom,"bottom");
        if(p.width()<=1||p.height()<=1)throw new AssertionError("Collapsed touch target");
    }
    public static void main(String[] args) {
        DashboardGeometry exact=new DashboardGeometry(1920,1080);
        box(exact,1226,928,190,106,1226,928,1416,1034);
        box(exact,398,672,161,48,398,672,559,720);
        box(exact,396,516,352,122,396,516,748,638);
        DashboardGeometry small=new DashboardGeometry(1280,720);
        box(small,1226,928,190,106,817,619,944,689);
        DashboardGeometry wide=new DashboardGeometry(2400,1080);
        box(wide,1226,928,190,106,1466,928,1656,1034);
        DashboardGeometry tall=new DashboardGeometry(1080,720);
        box(tall,396,516,352,122,223,347,421,415);
        for(int[] screen:new int[][]{{1920,1080},{1280,720},{1024,600},{2400,1080},{1080,720},{800,480}}) {
            DashboardGeometry g=new DashboardGeometry(screen[0],screen[1]);
            DashboardGeometry.Bounds vinyl=g.recordBounds();
            if(vinyl.top<=g.bounds(800,318,1040,44).bottom ||
                    vinyl.bottom>=g.bounds(1273,710,114,80).top ||
                    vinyl.left<=g.bounds(950,460,110,110).right ||
                    vinyl.right>=g.bounds(1600,460,110,110).left)
                throw new AssertionError("Vinyl overlaps text or transport controls");
            for(int[] tile:new int[][]{{1712,50,160,80},{24,516,352,122},{396,516,352,122},{398,672,161,48},{573,672,151,48},{800,198,278,62},{1226,928,190,106},{54,945,116,92},{1273,710,114,80}}) {
                DashboardGeometry.Bounds p=g.bounds(tile[0],tile[1],tile[2],tile[3]);
                if(p.left<0||p.top<0||p.right>g.width||p.bottom>g.height||p.width()<=1||p.height()<=1)throw new AssertionError("Invalid control bounds");
            }
        }
        System.out.println("DashboardGeometryTest passed");
    }
}
