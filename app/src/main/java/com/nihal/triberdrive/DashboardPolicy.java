package com.nihal.triberdrive;

/** Allocation-free decisions for the app drawer, player and record animation. */
public final class DashboardPolicy {
    private DashboardPolicy() {}
    public static boolean essential(String pkg) {
        switch (pkg) {
            case "com.google.android.apps.maps":
            case "com.google.android.youtube":
            case "com.google.android.apps.youtube.music":
            case "com.metrolist.music":
            case "com.metrolist.music.debug":
            case "com.android.settings":
            case "mark.via.gp":
            case "mark.via":
                return true;
            default: return false;
        }
    }

    public static int rank(boolean playing, boolean preferred) {
        return (playing ? 2 : 0) + (preferred ? 1 : 0);
    }

    public static final class Rotation {
        private long last = -1;
        private float angle;
        public float frame(long ms, boolean spinning) {
            // Ignore stalls and time spent off screen. Seeking never changes the angle.
            if (spinning && last >= 0 && ms > last) {
                angle = (angle + Math.min(150L, ms - last) * .045f) % 360f;
            }
            last = spinning ? ms : -1;
            return angle;
        }
    }
}
