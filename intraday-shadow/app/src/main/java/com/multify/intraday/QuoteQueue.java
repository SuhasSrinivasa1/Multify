package com.multify.intraday;
import java.util.*;

/** One scheduler, driven by monotonic request-start time. New exits jump ahead of background reads. */
final class QuoteQueue {
    static final long FAST=350, NORMAL=5000, SPACING=300;
    private static final class Slot {
        long due;int priority;
    }
    private final Map<String,Slot> slots=new LinkedHashMap<>();
    private long earliest;
    void alert(String symbol,boolean sell){
        Slot slot=slots.computeIfAbsent(symbol,k->new Slot());
        slot.priority=sell?2:1;slot.due=0;
    }
    void forget(String symbol){slots.remove(symbol);}
    void clear(){slots.clear();}
    void wake(){for(Slot s:slots.values())s.due=0;}
    int size(){return slots.size();}
    long waitMs(long now){
        if(slots.isEmpty())return Long.MAX_VALUE;
        long next=Long.MAX_VALUE;
        for(Slot x:slots.values())next=Math.min(next,x.due);
        return Math.max(0,Math.max(earliest,next)-now);
    }
    String next(long now){
        if(waitMs(now)>0)return null;
        String best=null;int priority=-1;long due=Long.MAX_VALUE;
        for(var pair:slots.entrySet()){
            Slot s=pair.getValue();
            if(s.due<=now&&(s.priority>priority||s.priority==priority&&s.due<due)){
                best=pair.getKey();priority=s.priority;due=s.due;
            }
        }
        if(best!=null){
            Slot s=slots.remove(best);s.priority=0;s.due=now+NORMAL;slots.put(best,s);
            earliest=now+SPACING;
        }
        return best;
    }
    void complete(String symbol,long start,boolean fast){
        Slot s=slots.get(symbol);
        if(s!=null&&s.priority==0)s.due=start+(fast?FAST:NORMAL);
    }
}
