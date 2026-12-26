package com.nihal.triberdrive;

/** Persistent welcome rate limit: monotonic time on the same boot, wall clock across boots. */
public final class WelcomeCooldown {
    private WelcomeCooldown() {}
    public static long remaining(long wall, long elapsed, int boot, long previousWall,
                                 long previousElapsed, int previousBoot, int minutes) {
        long limit = Math.max(0, Math.min(60, minutes)) * 60000L;
        if (limit == 0 || previousWall <= 0) return 0;
        long age;
        if (boot >= 0 && previousBoot == boot && previousElapsed >= 0 && elapsed >= previousElapsed)
            age = elapsed - previousElapsed;
        else
            age = Math.max(0, wall - previousWall);
        return Math.max(0, limit - age);
    }
}
