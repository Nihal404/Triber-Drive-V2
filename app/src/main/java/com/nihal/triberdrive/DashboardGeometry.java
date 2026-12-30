package com.nihal.triberdrive;

/** Shared, pixel-accurate fit-center geometry for the dashboard's 1920 x 1080 canvas. */
public final class DashboardGeometry {
    public static final float W = 1920f, H = 1080f;
    public final int width, height;
    public final float scale, dx, dy;
    public DashboardGeometry(int width, int height) {
        this.width = Math.max(0, width);
        this.height = Math.max(0, height);
        scale = Math.min(this.width / W, this.height / H);
        dx = (this.width - W * scale) / 2f;
        dy = (this.height - H * scale) / 2f;
    }
    // Keep the entire disc and arm below the artist and above the playback controls.
    public Bounds recordBounds() { return bounds(1179, 370, 374, 320); }
    public Bounds bounds(float x, float y, float w, float h) {
        int left = Math.round(dx + x * scale);
        int top = Math.round(dy + y * scale);
        return new Bounds(left, top, Math.max(left + 1, Math.round(dx + (x + w) * scale)),
                Math.max(top + 1, Math.round(dy + (y + h) * scale)));
    }
    public static final class Bounds {
        public final int left, top, right, bottom;
        Bounds(int left, int top, int right, int bottom) {
            this.left = left; this.top = top; this.right = right; this.bottom = bottom;
        }
        public int width() { return right-left; }
        public int height() { return bottom-top; }
    }
}
