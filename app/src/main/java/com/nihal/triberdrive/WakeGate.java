package com.nihal.triberdrive;

/** One intro per cold process start or observed sleep event, never for a plain Home tap. */
public final class WakeGate {
    private boolean fresh, sleeping;
    private long wakeAt=-1, pausedOffset=-1;
    public void launch(){ fresh=true; }
    public void sleep(){ sleeping=true; wakeAt=-1; }
    public void interactive(long now){
        if(sleeping){sleeping=false;wakeAt=now;}
    }
    public void pause(long elapsed,long uptime){ pausedOffset=elapsed-uptime; }
    public void resume(long elapsed,long uptime){
        // Some stereos suspend Android but never dispatch the screen broadcasts.
        if(pausedOffset>=0 && elapsed-uptime-pausedOffset>=2000 && wakeAt<0) sleep();
        pausedOffset=-1;
    }
    public boolean consume(long now){
        if(sleeping)return false;
        boolean play=fresh||(wakeAt>=0 && now>=wakeAt && now-wakeAt<=12000);
        fresh=false;wakeAt=-1;
        return play;
    }
}
