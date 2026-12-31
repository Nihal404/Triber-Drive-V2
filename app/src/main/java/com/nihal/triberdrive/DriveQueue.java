package com.nihal.triberdrive;

import java.util.*;

/**
 * Java adaptation of Metrolist's MusicQueue.kt, OfflineQueue.kt and
 * AutomotiveQueuePolicy.kt, 2026-12-31. GPL-3.0, see NOTICE and LICENSE.
 * Only user-selected files. Keep occurrence identity and playback history
 * when shuffling, and skip broken entries without deleting them.
 */
public final class DriveQueue {
    public static final int OFF=0, ALL=1, ONE=2;
    private final ArrayList<Integer> order=new ArrayList<>();
    private final BitSet broken=new BitSet();
    public int current=-1, repeat=OFF;
    public boolean shuffled;
    public void setQueue(int size,int start){
        order.clear();
        for(int i=0;i<size;i++)order.add(i);
        current=Math.max(-1,Math.min(size-1,start));
        broken.clear();shuffled=false;
    }
    public int index(){return current<0?-1:order.get(current);}
    public void toggleShuffle(){
        List<Integer> upcoming=order.subList(current+1,order.size());
        if(shuffled) Collections.sort(upcoming);
        else Collections.shuffle(upcoming);
        shuffled=!shuffled;
    }
    public int nextRepeat(){return repeat=(repeat+1)%3;}
    public int advance(boolean backward,boolean automatic,boolean failed){
        if(failed && current>=0)broken.set(index());
        if(automatic && !failed && repeat==ONE)return index();
        int size=order.size();
        for(int step=1;step<=size;step++){
            int i=current+(backward?-step:step);
            if(i<0||i>=size){
                if(automatic && repeat!=ALL)return -1;
                i=(i+size)%size;
            }
            if(!broken.get(order.get(i))){current=i;return index();}
        }
        return -1;
    }
}
