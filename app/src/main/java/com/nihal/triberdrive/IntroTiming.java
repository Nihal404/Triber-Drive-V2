package com.nihal.triberdrive;

public final class IntroTiming {
    public static final long DURATION=6000, ARRIVE=2150, LEAVE=DURATION-ARRIVE;
    // Leave the entry and exit curves unchanged. Only the static logo can wait for the amp.
    public static final int DEFAULT_WAIT=3500;
    public static long extraHold(long wait){
        return Math.max(0,wait+550-(LEAVE-ARRIVE));
    }
    public static long timeline(long actual,long wait){
        return actual<=ARRIVE ? actual : Math.max(ARRIVE,actual-extraHold(wait));
    }
    private IntroTiming(){}
    private static float smooth(float fraction){
        float x=Math.max(0f,Math.min(1f,fraction));
        return x*x*(3-2*x);
    }
    public static float progress(long elapsed){
        float fraction=Math.min(elapsed,DURATION-elapsed)/(float)ARRIVE;
        return smooth(fraction);
    }
    public static float tail(float progress){
        return smooth((progress-.49f)/.51f);
    }
}
